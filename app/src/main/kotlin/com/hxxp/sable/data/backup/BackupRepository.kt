package com.hxxp.sable.data.backup

import androidx.room.withTransaction
import com.hxxp.sable.data.db.SableDatabase
import com.hxxp.sable.data.db.entity.ProfileAvatarEntity
import com.hxxp.sable.data.db.entity.UserProfileEntity
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The gateway for user-initiated encrypted backup / restore (CLAUDE.md §B.4/§B.5, Phase 5.3).
 *
 * EXPORT reads every table, serialises to JSON in memory, and seals it under the user's passphrase
 * ([BackupCrypto]); the caller streams the returned bytes to a user-chosen file (SAF). RESTORE is the
 * inverse and is ATOMIC: the whole wipe-then-reinsert runs inside one Room transaction, so if
 * anything fails (bad passphrase, malformed/corrupt data, a constraint violation) the transaction
 * rolls back and the user's CURRENT data is left exactly as it was (Part F.6 fail-safe — never
 * fail-lossy). Ids are preserved so the symptom-log → definition foreign key survives.
 *
 * THREADING: all work is forced onto [io]; the encrypted DB never opens on the main thread. Nothing
 * here logs, and no plaintext is ever written to disk/cache/temp (Part E / guardrail #3, #11).
 */
class BackupRepository(
    private val databaseProvider: () -> SableDatabase,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {

    /**
     * Read the whole database and return the UTF-8 bytes of the encrypted envelope to be written to a
     * user-chosen file. The caller owns [passphrase] and should clear it afterwards.
     */
    suspend fun exportToBytes(passphrase: CharArray): ByteArray = withContext(io) {
        val data = readAll()
        val payload = BackupSerializer.serialize(data).toByteArray(Charsets.UTF_8)
        try {
            BackupCrypto.encrypt(payload, passphrase)
        } finally {
            payload.fill(0) // best-effort: don't leave the plaintext snapshot lingering in the heap
        }
    }

    /**
     * Decrypt + validate [envelopeBytes], then REPLACE all current data with it atomically.
     * @return the imported snapshot (for a "restored N entries" confirmation).
     * @throws WrongPassphraseOrCorruptException / MalformedBackupException / IncompatibleVersionException
     */
    suspend fun importAndReplace(envelopeBytes: ByteArray, passphrase: CharArray): BackupData =
        withContext(io) {
            val plaintext = BackupCrypto.decrypt(envelopeBytes, passphrase) // throws on wrong pass / tamper
            val data = try {
                BackupSerializer.deserialize(String(plaintext, Charsets.UTF_8)) // throws on malformed / version
            } finally {
                plaintext.fill(0)
            }
            restore(data)
            data
        }

    private suspend fun readAll(): BackupData {
        val db = databaseProvider()
        // One transaction → a CONSISTENT snapshot: a write can't slip between the definitions read and
        // the logs read and produce a backup whose FK wouldn't resolve on restore.
        return db.withTransaction {
            BackupData(
                periods = db.periodDao().getAllOrderedByStart(),
                flowLogs = db.flowLogDao().getAll(),
                symptomDefinitions = db.symptomDao().getAllDefinitions(),
                symptomLogs = db.symptomDao().getAllLogs(),
                trackerLogs = db.trackerDao().getAll(),
                weightLogs = db.weightDao().getAll(),
                bbtLogs = db.bbtDao().getAll(),
                sleepSessions = db.sleepDao().getAll(),
                contraceptionUses = db.contraceptionDao().getAll(),
                userProfile = db.userProfileDao().get(UserProfileEntity.SINGLETON_ID),
                profileAvatar = db.profileAvatarDao().get(ProfileAvatarEntity.SINGLETON_ID),
            )
        }
    }

    private suspend fun restore(data: BackupData) {
        val db = databaseProvider()
        db.withTransaction {
            // Wipe CHILD → PARENT so foreign keys never block a delete.
            db.symptomDao().deleteAllLogs()
            db.symptomDao().deleteAllDefinitions()
            db.flowLogDao().deleteAll()
            db.periodDao().deleteAll()
            db.trackerDao().deleteAll() // no FK — order-independent
            db.weightDao().deleteAll()
            db.bbtDao().deleteAll()
            db.sleepDao().deleteAll()
            db.contraceptionDao().deleteAll()
            db.userProfileDao().deleteAll()
            db.profileAvatarDao().deleteAll()

            // Insert PARENT → CHILD so the symptom-log FK resolves; ids are preserved verbatim.
            db.periodDao().insertAll(data.periods)
            db.flowLogDao().insertAll(data.flowLogs)
            db.symptomDao().insertAllDefinitions(data.symptomDefinitions)
            db.symptomDao().insertAllLogs(data.symptomLogs)
            db.trackerDao().insertAll(data.trackerLogs)
            db.weightDao().insertAll(data.weightLogs)
            db.bbtDao().insertAll(data.bbtLogs)
            db.sleepDao().insertAll(data.sleepSessions)
            db.contraceptionDao().insertAll(data.contraceptionUses)
            data.userProfile?.let { db.userProfileDao().insert(it) }
            data.profileAvatar?.let { db.profileAvatarDao().upsert(it) }
        }
    }
}
