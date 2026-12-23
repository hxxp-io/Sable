package com.hxxp.sable.data.db

import android.content.Context
import com.hxxp.sable.SableApplication
import com.hxxp.sable.data.crypto.DatabaseKeyManager
import java.io.File

/**
 * TRUE DELETE (CLAUDE.md §B.4, Tier-1 feature #7).
 *
 * The airtight wipe the privacy thesis rests on: *"the only airtight defense against subpoena/misuse
 * is not holding the data"*. This is the one code path that makes the About screen's promise —
 * "Export or delete everything anytime" — true.
 *
 * ORDER MATTERS, and it is chosen so that an interruption at ANY point leaves a safe state:
 *
 *  1. Close the DB if open (never open one just to close it — see [SableApplication.closeDatabaseIfOpen]).
 *  2. Delete the database files FIRST. If the process dies here, the next launch sees no DB file, so
 *     [DatabaseKeyManager.getOrCreatePassphrase] takes its `!databaseFileExists` branch and cleanly
 *     re-initialises — a genuine first run, not an orphan.
 *  3. Destroy the key material. This is the step that makes any surviving ciphertext permanently
 *     unrecoverable, so it is what actually delivers the guarantee.
 *  4. Sweep the database directory again, because closing/rolling back SQLCipher can recreate a
 *     `-wal`/`-shm` sidecar between steps 2 and 3.
 *  5. Clear both preference files (the wrapped-key blob and the schema-version marker).
 *
 * Doing 3 before 2 would invert the risk: an interruption would leave an undecryptable `sable.db` on
 * disk, which is exactly the Part F.2 "key loss" state.
 *
 * THREADING: performs file I/O — call from a background dispatcher.
 */
object DataWipe {

    /** Preference files owned by the storage layer; both are recreated empty on next launch. */
    private val PREF_FILES = listOf("sable_key_wrap", "sable_db_meta")

    /**
     * Irreversibly destroys every byte of Sable's local data.
     *
     * @return true if no database artifact remained on disk afterwards. False means a file could not
     *   be removed — the data is still cryptographically unrecoverable (step 3 ran regardless), but
     *   the caller should surface that the wipe was not clean.
     */
    fun wipeEverything(app: SableApplication): Boolean {
        app.closeDatabaseIfOpen()

        deleteDatabaseArtifacts(app)

        // Destroy the Keystore key + the wrapped blob. After this, any ciphertext that somehow
        // survived above can never be read again — by us, by a forensic tool, or under compulsion.
        runCatching { DatabaseKeyManager(app).deleteKeyMaterial() }

        val remaining = deleteDatabaseArtifacts(app)

        PREF_FILES.forEach { name ->
            // commit(), not apply(): this must be durable before the process is killed.
            runCatching { app.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit() }
            // Remove the backing XML too, so nothing recognisable is left in shared_prefs/.
            runCatching { File(File(app.applicationInfo.dataDir, "shared_prefs"), "$name.xml").delete() }
        }

        return remaining.isEmpty()
    }

    /**
     * Deletes `sable.db`, its `-wal`/`-shm` sidecars, and any `.premigration.bak` safety copies left
     * behind by a failed migration ([SableDatabaseFactory]). Returns the artifacts still present.
     */
    private fun deleteDatabaseArtifacts(app: SableApplication): List<File> {
        val base = app.getDatabasePath(SableDatabase.DB_FILE_NAME)
        val dir = base.parentFile ?: return emptyList()
        // Match by prefix so nothing is missed: sable.db, sable.db-wal, sable.db-shm,
        // sable.db.premigration.bak, sable.db-wal.premigration.bak, sable.db-journal, …
        val artifacts = dir.listFiles { f -> f.name.startsWith(SableDatabase.DB_FILE_NAME) }
            ?.toList()
            ?: listOf(base)
        artifacts.forEach { runCatching { it.delete() } }
        return artifacts.filter { it.exists() }
    }
}
