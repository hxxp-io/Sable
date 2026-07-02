package com.hxxp.sable.ui.settings

import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.hxxp.sable.SableApplication
import com.hxxp.sable.data.db.entity.ContraceptionType
import com.hxxp.sable.data.db.entity.DarkModePref
import com.hxxp.sable.ui.theme.SableThemeCatalog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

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

/** What's stored on this device (Storage page). */
data class StorageUiState(
    val loading: Boolean = true,
    val dbSizeBytes: Long = 0L,
    val periodCount: Int = 0,
    val flowCount: Int = 0,
    val avatarBytes: Int = 0,
)

/**
 * Backs all four Settings sub-pages. Reads the encrypted profile/appearance/avatar + record counts,
 * and applies changes through [SettingsRepository]. Avatar picking is processed off-main
 * ([AvatarImageProcessor]) and stored as compressed bytes.
 */
class SettingsViewModel(private val app: SableApplication) : AndroidViewModel(app) {

    private val settings = app.settingsRepository
    private val cycles = app.cycleRepository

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
    fun setContraception(type: ContraceptionType?) = viewModelScope.launch { settings.setContraceptionCode(type?.code) }
    fun setThemeId(id: String) = viewModelScope.launch { settings.setThemeId(id) }
    fun setDarkMode(pref: DarkModePref) = viewModelScope.launch { settings.setDarkMode(pref) }
    fun setDynamicColor(enabled: Boolean) = viewModelScope.launch { settings.setDynamicColor(enabled) }
    fun clearAvatar() = viewModelScope.launch { settings.clearAvatar() }

    fun onAvatarPicked(uri: Uri) = viewModelScope.launch {
        AvatarImageProcessor.process(app, uri)?.let { settings.setAvatar(it) }
    }

    companion object {
        private const val STOP_MS = 5_000L

        val Factory = viewModelFactory {
            initializer { SettingsViewModel(this[APPLICATION_KEY] as SableApplication) }
        }
    }
}
