package com.hxxp.sable.data.backup

import com.hxxp.sable.data.db.entity.BbtLogEntity
import com.hxxp.sable.data.db.entity.ContraceptionUseEntity
import com.hxxp.sable.data.db.entity.FlowLogEntity
import com.hxxp.sable.data.db.entity.PeriodEntity
import com.hxxp.sable.data.db.entity.ProfileAvatarEntity
import com.hxxp.sable.data.db.entity.SleepSessionEntity
import com.hxxp.sable.data.db.entity.SymptomDefinitionEntity
import com.hxxp.sable.data.db.entity.SymptomLogEntity
import com.hxxp.sable.data.db.entity.TrackerLogEntity
import com.hxxp.sable.data.db.entity.UserProfileEntity
import com.hxxp.sable.data.db.entity.WeightLogEntity

/**
 * A complete, in-memory snapshot of every table in the Sable database — the unit that backup
 * export writes and restore reads. It carries the ENTITIES verbatim (ids included) so a restore is
 * byte-for-byte faithful and cross-table references survive (symptom logs → definitions).
 *
 * This object exists only transiently in memory during an export/import; it is NEVER written to disk
 * in plaintext (Part E / guardrail #11). It is serialised straight into the encrypted envelope.
 */
data class BackupData(
    val periods: List<PeriodEntity>,
    val flowLogs: List<FlowLogEntity>,
    val symptomDefinitions: List<SymptomDefinitionEntity>,
    val symptomLogs: List<SymptomLogEntity>,
    val trackerLogs: List<TrackerLogEntity>,
    val weightLogs: List<WeightLogEntity>,
    val bbtLogs: List<BbtLogEntity>,
    val sleepSessions: List<SleepSessionEntity>,
    val contraceptionUses: List<ContraceptionUseEntity>,
    val userProfile: UserProfileEntity?,
    val profileAvatar: ProfileAvatarEntity?,
) {
    /** Total logged rows (excludes the singleton profile/avatar) — for the "restored N entries" summary. */
    val recordCount: Int
        get() = periods.size + flowLogs.size + symptomDefinitions.size + symptomLogs.size +
            trackerLogs.size + weightLogs.size + bbtLogs.size + sleepSessions.size + contraceptionUses.size
}

/**
 * Failures surfaced to the UI as distinct, human-readable cases. Import must fail LOUDLY and
 * SPECIFICALLY (never silently drop data or half-apply) — Part F honesty.
 *
 * SECURITY: messages here are deliberately generic (no health data, no passphrase, no file paths) —
 * they may be shown on screen. Nothing is logged (guardrail #3).
 */
sealed class BackupException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * The file is a well-formed Sable envelope but could not be decrypted — the passphrase is wrong OR
 * the ciphertext was tampered with/corrupted. AES-GCM cannot distinguish these two (both fail the
 * authentication tag), so we honestly report both possibilities.
 */
class WrongPassphraseOrCorruptException :
    BackupException("That passphrase didn't work, or the backup file is damaged.")

/** The file is not a recognisable Sable backup (not our envelope / not valid JSON / missing fields). */
class MalformedBackupException(message: String, cause: Throwable? = null) :
    BackupException(message, cause)

/**
 * The backup was written by a Sable build whose database schema differs from this one. We refuse
 * rather than guess how to reshape the data (that would risk silent corruption — Part F).
 */
class IncompatibleVersionException(val backupSchemaVersion: Int, val appSchemaVersion: Int) :
    BackupException(
        "This backup was made with a different version of Sable " +
            "(data format v$backupSchemaVersion; this app uses v$appSchemaVersion).",
    )
