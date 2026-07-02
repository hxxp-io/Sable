package com.example.sable.data.db

import android.content.Context
import androidx.room.Room
import com.example.sable.data.crypto.DatabaseKeyManager
import com.example.sable.data.db.migration.Migrations
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import java.io.File

/**
 * Builds the encrypted [SableDatabase] and enforces the Part F data-integrity guarantees around
 * opening/migrating it. This is the ONLY sanctioned way to construct the database.
 *
 * Guarantees:
 *  • SQLCipher AES-256 via a Keystore-wrapped passphrase ([DatabaseKeyManager]) — Part E.
 *  • NO destructive migration fallback, ever (even in debug) — Part F.3.
 *  • PRE-MIGRATION SAFETY COPY: before a migration runs, the DB files are copied aside; if the
 *    migration throws, the originals are restored (fail-safe, not fail-lossy) — Part F.6.
 *
 * LIFECYCLE: hold the returned database open for the app's lifetime
 * ([com.example.sable.SableApplication] keeps one instance) — standard Room practice. The current
 * net.zetetic:sqlcipher-android SupportOpenHelperFactory RETAINS the passphrase (it does not
 * auto-clear it), so the helper can reopen the DB as needed — there is no clearPassphrase reopen
 * hazard with this artifact. The raw key is never persisted; only the wrapped ciphertext blob is.
 *
 * THREADING: [create] performs disk I/O and force-opens the DB (to run migrations eagerly so
 * failures can be caught and rolled back). Call it OFF the main thread.
 */
object SableDatabaseFactory {

    /**
     * @param keyManager injectable for tests; defaults to a real Keystore-backed manager.
     */
    fun create(
        context: Context,
        keyManager: DatabaseKeyManager = DatabaseKeyManager(context),
    ): SableDatabase {
        ensureNativeLibLoaded()

        val appContext = context.applicationContext
        val dbFile = appContext.getDatabasePath(SableDatabase.DB_FILE_NAME)
        val dbExists = dbFile.exists()

        // Obtain the passphrase. If a DB exists, this MUST recover the existing key or throw
        // (DatabaseKeyUnrecoverableException) — it will never silently re-key over user data.
        val passphrase = keyManager.getOrCreatePassphrase(databaseFileExists = dbExists)

        // Decide whether a migration will run, using a persisted "last opened version" marker so we
        // don't have to open the encrypted DB just to read PRAGMA user_version. Unknown marker while
        // a DB exists → assume a migration might run and make the safety copy (safe default).
        val meta = appContext.getSharedPreferences(META_PREFS, Context.MODE_PRIVATE)
        val lastVersion = if (meta.contains(KEY_LAST_VERSION)) meta.getInt(KEY_LAST_VERSION, -1) else null
        val willMigrate = dbExists && (lastVersion == null || lastVersion < SableDatabase.VERSION)

        val safetyCopies = if (willMigrate) makeSafetyCopies(dbFile) else emptyList()

        val db = Room.databaseBuilder(appContext, SableDatabase::class.java, SableDatabase.DB_FILE_NAME)
            .openHelperFactory(SupportOpenHelperFactory(passphrase))
            .addMigrations(*Migrations.ALL_MIGRATIONS)
            // Part F.3: fallbackToDestructiveMigration*() is intentionally NEVER called here.
            .build()

        return try {
            // Force the open now so any migration runs synchronously and we can roll back on failure.
            db.openHelper.writableDatabase
            meta.edit().putInt(KEY_LAST_VERSION, SableDatabase.VERSION).apply()
            deleteSafetyCopies(safetyCopies)
            db
        } catch (t: Throwable) {
            runCatching { db.close() }
            if (willMigrate) restoreSafetyCopies(dbFile, safetyCopies)
            throw t
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Safety-copy helpers (DB file + its -wal / -shm sidecars).
    // ─────────────────────────────────────────────────────────────────────────

    private data class SafetyCopy(val original: File, val backup: File)

    private fun dbSidecars(dbFile: File): List<File> = listOf(
        dbFile,
        File(dbFile.parentFile, dbFile.name + "-wal"),
        File(dbFile.parentFile, dbFile.name + "-shm"),
    )

    private fun makeSafetyCopies(dbFile: File): List<SafetyCopy> =
        dbSidecars(dbFile).filter { it.exists() }.map { original ->
            val backup = File(original.parentFile, original.name + BACKUP_SUFFIX)
            original.copyTo(backup, overwrite = true)
            SafetyCopy(original, backup)
        }

    private fun restoreSafetyCopies(dbFile: File, copies: List<SafetyCopy>) {
        // First remove any partially-migrated files so a stale sidecar can't linger.
        dbSidecars(dbFile).forEach { runCatching { if (it.exists()) it.delete() } }
        copies.forEach { c -> runCatching { c.backup.copyTo(c.original, overwrite = true) } }
        // Backups are left on disk on the failure path for forensics; they are cleaned on next success.
    }

    private fun deleteSafetyCopies(copies: List<SafetyCopy>) {
        copies.forEach { runCatching { it.backup.delete() } }
    }

    // ─────────────────────────────────────────────────────────────────────────

    @Volatile
    private var nativeLoaded = false

    /** The new net.zetetic:sqlcipher-android artifact requires loading its native lib once. */
    @Synchronized
    private fun ensureNativeLibLoaded() {
        if (!nativeLoaded) {
            System.loadLibrary("sqlcipher")
            nativeLoaded = true
        }
    }

    private const val META_PREFS = "sable_db_meta"
    private const val KEY_LAST_VERSION = "last_schema_version"
    private const val BACKUP_SUFFIX = ".premigration.bak"
}
