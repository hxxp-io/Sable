package com.hxxp.sable.ui.settings

import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.hxxp.sable.SableApplication
import com.hxxp.sable.data.backup.IncompatibleVersionException
import com.hxxp.sable.data.backup.MalformedBackupException
import com.hxxp.sable.data.backup.WrongPassphraseOrCorruptException
import com.hxxp.sable.data.db.DataWipe
import com.hxxp.sable.data.db.entity.ContraceptionType
import com.hxxp.sable.data.db.entity.DarkModePref
import com.hxxp.sable.domain.contraception.ContraceptionDateRules
import com.hxxp.sable.domain.contraception.ContraceptionUse
import com.hxxp.sable.ui.theme.SableThemeCatalog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.database.sqlite.SQLiteException
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream

/** Profile fields (no avatar bytes here — those flow separately to keep equals clean). */
data class ProfileUiState(
    val displayName: String? = null,
    val birthYear: Int? = null,
    val contraception: ContraceptionType? = null,
)

/** Appearance selection; [themeId] never null (falls back to the default id). */
data class AppearanceUiState(
    val themeId: String = SableThemeCatalog.DEFAULT_ID,
    val darkMode: DarkModePref = DarkModePref.SYSTEM,
    val dynamicColor: Boolean = false,
)

/** The Birth control page. [current] is the method in use; [past] is newest first. */
data class BirthControlUiState(
    val loading: Boolean = true,
    val current: ContraceptionUse? = null,
    val past: List<ContraceptionUse> = emptyList(),
    val saysNone: Boolean = false,
    /** The day an injection already stopped wears off, while that is still ahead. */
    val injectionWearsOffEpochDay: Long? = null,
    val todayEpochDay: Long = 0L,
)

/** What's stored on this device (Storage page). */
data class StorageUiState(
    val loading: Boolean = true,
    val dbSizeBytes: Long = 0L,
    val periodCount: Int = 0,
    val flowCount: Int = 0,
    val avatarBytes: Int = 0,
)

/** Distinct, localisable failure kinds for the Backup page (mapped to strings in the composable). */
enum class BackupError { WRONG_PASSPHRASE, INCOMPATIBLE_VERSION, MALFORMED, IO, EXPORT_INTERRUPTED, EXPORT_FAILED, UNKNOWN }

/** The Backup page's transient status. Idle between operations; the UI shows progress/result/error. */
sealed interface BackupPhase {
    data object Idle : BackupPhase
    data object Working : BackupPhase
    data object ExportDone : BackupPhase
    data class ImportDone(val recordCount: Int) : BackupPhase
    data class Failed(val error: BackupError) : BackupPhase
}

/**
 * The true-delete flow's state. [Failed] means the key was destroyed (so the data is already
 * unreadable) but a file could not be removed — an honest distinction, not a generic error.
 */
sealed interface WipePhase {
    data object Idle : WipePhase
    data object Working : WipePhase
    data object Failed : WipePhase
}

/**
 * Backs all four Settings sub-pages. Reads the encrypted profile/appearance/avatar + record counts,
 * and applies changes through [SettingsRepository]. Avatar picking is processed off-main
 * ([AvatarImageProcessor]) and stored as compressed bytes.
 */
class SettingsViewModel(private val app: SableApplication) : AndroidViewModel(app) {

    private val settings = app.settingsRepository
    private val cycles = app.cycleRepository
    private val backup = app.backupRepository
    private val contraception = app.contraceptionRepository

    val profile: StateFlow<ProfileUiState> =
        settings.observeProfile()
            .map { p ->
                ProfileUiState(
                    displayName = p?.displayName,
                    birthYear = p?.birthYear,
                    contraception = ContraceptionType.fromCode(p?.contraceptionTypeCode),
                )
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), ProfileUiState())

    val birthControl: StateFlow<BirthControlUiState> =
        combine(contraception.observeUses(), settings.observeProfile()) { rows, p ->
            val uses = rows.mapNotNull(ContraceptionUse::from)
            val today = app.timeProvider.todayEpochDay()
            BirthControlUiState(
                loading = false,
                current = uses.firstOrNull { it.endEpochDay == null },
                past = uses.filter { it.endEpochDay != null }.sortedByDescending { it.endEpochDay },
                saysNone = p?.contraceptionTypeCode == ContraceptionType.NONE.code,
                injectionWearsOffEpochDay = uses.filter { it.method == ContraceptionType.INJECTION }
                    .mapNotNull { it.effectEndEpochDay }.maxOrNull()?.takeIf { it >= today },
                todayEpochDay = today,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), BirthControlUiState())

    /** Raw avatar bytes (null = none). Decoded to an image in the composable, keyed by the bytes. */
    val avatarBytes: StateFlow<ByteArray?> =
        settings.observeAvatar().map { it?.image }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), null)

    val appearance: StateFlow<AppearanceUiState> =
        settings.observeAppearance()
            .map { a ->
                AppearanceUiState(
                    themeId = a?.themeId ?: SableThemeCatalog.DEFAULT_ID,
                    darkMode = DarkModePref.fromCode(a?.darkModeCode),
                    dynamicColor = a?.dynamicColorEnabled == 1,
                )
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), AppearanceUiState())

    val storage: StateFlow<StorageUiState> =
        combine(
            cycles.observePeriods(),
            cycles.observeFlowLogs(),
            settings.observeAvatar(),
        ) { periods, flows, avatar ->
            StorageUiState(
                loading = false,
                dbSizeBytes = app.databaseTotalSizeBytes(),
                periodCount = periods.size,
                flowCount = flows.size,
                avatarBytes = avatar?.image?.size ?: 0,
            )
        }.flowOn(Dispatchers.IO)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_MS), StorageUiState())

    // ── Actions ─────────────────────────────────────────────────────────────
    fun setDisplayName(name: String?) = viewModelScope.launch { settings.setDisplayName(name) }
    fun setBirthYear(year: Int?) = viewModelScope.launch { settings.setBirthYear(year) }

    /** Runs in this ViewModel's scope so it finishes even if the screen is left first. Null if it failed. */
    suspend fun saveBirthControl(use: ContraceptionUse, lastInjection: Long?): ContraceptionDateRules.Verdict? = viewModelScope.async {
        try {
            contraception.save(use, lastInjection)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }.await()
    fun deleteBirthControl(id: Long) = viewModelScope.launch { contraception.delete(id) }
    fun setNoBirthControl() = viewModelScope.launch { contraception.setNone() }

    fun setThemeId(id: String) = viewModelScope.launch { settings.setThemeId(id) }
    fun setDarkMode(pref: DarkModePref) = viewModelScope.launch { settings.setDarkMode(pref) }
    fun setDynamicColor(enabled: Boolean) = viewModelScope.launch { settings.setDynamicColor(enabled) }
    fun clearAvatar() = viewModelScope.launch { settings.clearAvatar() }

    fun onAvatarPicked(uri: Uri) = viewModelScope.launch {
        AvatarImageProcessor.process(app, uri)?.let { settings.setAvatar(it) }
    }

    // ── Backup / restore (Phase 5.3) ──────────────────────────────────────────
    private val _backupPhase = MutableStateFlow<BackupPhase>(BackupPhase.Idle)
    val backupPhase: StateFlow<BackupPhase> = _backupPhase.asStateFlow()

    /** Dismiss a shown result/error and return the page to its resting state. */
    fun clearBackupStatus() { _backupPhase.value = BackupPhase.Idle }

    /**
     * The passphrase chosen for an export, held while the system "save as" picker is open. This copy is
     * memory only, on purpose: if Android kills Sable behind the picker it is gone, and
     * [onExportDestination] reports that nothing was saved.
     */
    private var pendingExportPassphrase: CharArray? = null

    /**
     * Step 1 of an export: remember [passphrase] until the user has picked where to save. Asking for it
     * BEFORE the picker is what stops a cancelled export leaving an empty file: the picker creates the
     * file, so nothing after it may be cancellable.
     */
    fun beginExport(passphrase: String) {
        clearPendingExport()
        pendingExportPassphrase = passphrase.toCharArray()
    }

    /** Step 2: the picker closed with a file to write, or null if the user backed out of it. */
    fun onExportDestination(uri: Uri?) {
        val pass = pendingExportPassphrase
        pendingExportPassphrase = null
        when {
            uri == null -> pass?.fill('\u0000')
            pass == null -> viewModelScope.launch {
                _backupPhase.value = BackupPhase.Working
                discardIfEmpty(uri)
                _backupPhase.value = BackupPhase.Failed(BackupError.EXPORT_INTERRUPTED)
            }
            else -> exportTo(uri, pass)
        }
    }

    private fun clearPendingExport() {
        pendingExportPassphrase?.fill('\u0000')
        pendingExportPassphrase = null
    }

    override fun onCleared() = clearPendingExport()

    /** Not cancellable: closing Sable mid-export is exactly when an empty file would be left behind. */
    private suspend fun discardIfEmpty(uri: Uri) =
        withContext(NonCancellable + Dispatchers.IO) { EmptyDocument.discard(app.contentResolver, uri) }

    /**
     * Encrypt the whole database under [pass] and write it to the user-picked [uri] (SAF). [pass] is
     * zeroed after use (the String it came from is immutable and cannot be cleared — an accepted
     * Compose-TextField limitation). If nothing gets written, the empty file is removed where possible.
     */
    private fun exportTo(uri: Uri, pass: CharArray) = viewModelScope.launch {
        _backupPhase.value = BackupPhase.Working
        try {
            val bytes = backup.exportToBytes(pass)
            withContext(Dispatchers.IO) {
                (app.contentResolver.openOutputStream(uri, "wt")
                    ?: throw IOException("Could not open the chosen file for writing."))
                    .use { it.write(bytes) }
            }
            _backupPhase.value = BackupPhase.ExportDone
        } catch (e: Exception) {
            discardIfEmpty(uri)
            if (e is CancellationException) throw e
            _backupPhase.value = BackupPhase.Failed(BackupError.EXPORT_FAILED)
        } finally {
            pass.fill('\u0000')
        }
    }

    /**
     * Read the encrypted backup at [uri], decrypt with [passphrase], and REPLACE all current data
     * atomically. On any failure the current data is left untouched (repository transaction).
     */
    fun importFrom(uri: Uri, passphrase: String) = viewModelScope.launch {
        _backupPhase.value = BackupPhase.Working
        val pass = passphrase.toCharArray()
        try {
            val bytes = withContext(Dispatchers.IO) {
                (app.contentResolver.openInputStream(uri)
                    ?: throw IOException("Could not open the chosen file for reading."))
                    .use { readCapped(it, MAX_IMPORT_BYTES) }
            }
            val data = backup.importAndReplace(bytes, pass)
            _backupPhase.value = BackupPhase.ImportDone(data.recordCount)
        } catch (e: Exception) {
            _backupPhase.value = BackupPhase.Failed(mapError(e))
        } finally {
            pass.fill('\u0000')
        }
    }

    // ── True delete (Tier-1 #7, §B.4) ────────────────────────────────────────
    private val _wipePhase = MutableStateFlow<WipePhase>(WipePhase.Idle)
    val wipePhase: StateFlow<WipePhase> = _wipePhase.asStateFlow()

    fun clearWipeStatus() { _wipePhase.value = WipePhase.Idle }

    /**
     * Irreversibly erases everything and restarts the app into a clean first run.
     *
     * The restart is not cosmetic. [SableApplication] holds the open database and every repository
     * singleton built over it; once the files and the key are gone those objects reference storage
     * that no longer exists. Killing the process is the only way to guarantee they are rebuilt — and
     * it also drops the decrypted SQLCipher key from heap memory, which is a security property worth
     * having at exactly this moment.
     *
     * NOTE: [DataWipe.wipeEverything] returns false only when a FILE survived; the key is destroyed
     * either way, so the data is unreadable regardless. In that case we surface the honest partial
     * result rather than restarting, so the user is never told a clean wipe happened when it did not.
     */
    fun deleteEverything() = viewModelScope.launch {
        _wipePhase.value = WipePhase.Working
        val clean = withContext(Dispatchers.IO) { DataWipe.wipeEverything(app) }
        if (clean) AppRestart.restartToFirstRun(app) else _wipePhase.value = WipePhase.Failed
    }

    private fun mapError(e: Throwable): BackupError = when (e) {
        is WrongPassphraseOrCorruptException -> BackupError.WRONG_PASSPHRASE
        is IncompatibleVersionException -> BackupError.INCOMPATIBLE_VERSION
        is MalformedBackupException -> BackupError.MALFORMED
        // A decryptable payload whose rows violate a DB constraint (bad FK / duplicate unique key) is a
        // damaged backup — the transaction already rolled back, so report it as malformed, not "unknown".
        is SQLiteException -> BackupError.MALFORMED
        is IOException -> BackupError.IO
        else -> BackupError.UNKNOWN
    }

    /**
     * Read an untrusted picked file with a hard ceiling so a mistakenly-chosen huge file (a video, a
     * corrupt blob) can't OOM-crash the import. A real Sable backup is well under [MAX_IMPORT_BYTES];
     * anything larger simply isn't one. Bounding the READ (not just checking a declared size, which a
     * provider may not report) means we never allocate the oversized content in the first place.
     */
    private fun readCapped(input: InputStream, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val chunk = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val n = input.read(chunk)
            if (n < 0) break
            total += n
            if (total > maxBytes) throw MalformedBackupException("This file is too large to be a Sable backup.")
            out.write(chunk, 0, n)
        }
        return out.toByteArray()
    }

    companion object {
        private const val STOP_MS = 5_000L

        /** Ceiling for an imported backup file (a real one is < ~1 MB; this is a generous OOM guard). */
        private const val MAX_IMPORT_BYTES = 64 * 1024 * 1024

        val Factory = viewModelFactory {
            initializer { SettingsViewModel(this[APPLICATION_KEY] as SableApplication) }
        }
    }
}
