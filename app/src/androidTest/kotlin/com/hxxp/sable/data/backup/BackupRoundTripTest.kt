package com.hxxp.sable.data.backup

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.hxxp.sable.data.db.SableDatabase
import com.hxxp.sable.data.db.entity.FlowLogEntity
import com.hxxp.sable.data.db.entity.PeriodEntity
import com.hxxp.sable.data.db.entity.ProfileAvatarEntity
import com.hxxp.sable.data.db.entity.BbtLogEntity
import com.hxxp.sable.data.db.entity.ContraceptionUseEntity
import com.hxxp.sable.data.db.entity.SleepSessionEntity
import com.hxxp.sable.data.db.entity.SymptomDefinitionEntity
import com.hxxp.sable.data.db.entity.SymptomLogEntity
import com.hxxp.sable.data.db.entity.TrackerLogEntity
import com.hxxp.sable.data.db.entity.UserProfileEntity
import com.hxxp.sable.data.db.entity.WeightLogEntity
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The Part F.6 release-gate test for backup: **export → wipe → import must restore 100% of the data,
 * byte-identical, with cross-table references intact.** Uses a real Room DB (FK constraints + unique
 * indexes actually enforced) driven through the real [BackupRepository] (real AES-GCM envelope).
 *
 * Also proves the fail-SAFE half of the promise: a failed import (wrong passphrase) must leave the
 * user's CURRENT data exactly as it was — never fail-lossy.
 */
@RunWith(AndroidJUnit4::class)
class BackupRoundTripTest {

    private lateinit var db: SableDatabase
    private lateinit var repo: BackupRepository

    @Before
    fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        // In-memory Room DB: real Room engine (FK + indexes enforced) without touching the installed
        // app's encrypted DB/key. The FILE encryption path is covered by BackupCryptoTest.
        db = Room.inMemoryDatabaseBuilder(ctx, SableDatabase::class.java).build()
        repo = BackupRepository(databaseProvider = { db })
    }

    @After
    fun tearDown() = db.close()

    private suspend fun seed() {
        db.periodDao().insertAll(
            listOf(
                PeriodEntity(id = 1, startDate = 20_000L, endDate = 20_005L, createdAt = 1, updatedAt = 1),
                PeriodEntity(id = 2, startDate = 20_030L, endDate = null, createdAt = 2, updatedAt = 2),
            ),
        )
        db.flowLogDao().insertAll(
            listOf(
                FlowLogEntity(id = 1, date = 20_000L, intensityCode = 3, clotSizeCode = 2, productTypeCode = 1, productCount = 3, floodingCount = 0, createdAt = 1, updatedAt = 1),
                FlowLogEntity(id = 2, date = 20_001L, intensityCode = 2, createdAt = 2, updatedAt = 2),
            ),
        )
        db.symptomDao().insertAllDefinitions(
            listOf(
                SymptomDefinitionEntity(id = 100, name = "Cramps", categoryCode = 1, isDefault = true, isHidden = false, sortOrder = 0, createdAt = 1, updatedAt = 1),
                SymptomDefinitionEntity(id = 101, name = "Anxious", categoryCode = 2, isDefault = true, isHidden = false, sortOrder = 1, createdAt = 1, updatedAt = 1),
            ),
        )
        db.symptomDao().insertAllLogs(
            listOf(
                SymptomLogEntity(id = 1000, date = 20_000L, symptomDefinitionId = 100, severity = 2, createdAt = 1, updatedAt = 1),
                SymptomLogEntity(id = 1001, date = 20_000L, symptomDefinitionId = 101, severity = 4, createdAt = 1, updatedAt = 1),
            ),
        )
        db.trackerDao().insertAll(
            listOf(
                // multi-select: two moods on one day; single-select stool on another; date 0 edge case.
                TrackerLogEntity(id = 1, date = 0L, categoryCode = 1, optionCode = 1, createdAt = 1, updatedAt = 1),
                TrackerLogEntity(id = 2, date = 0L, categoryCode = 1, optionCode = 7, createdAt = 1, updatedAt = 1),
                TrackerLogEntity(id = 3, date = 20_000L, categoryCode = 6, optionCode = 4, createdAt = 1, updatedAt = 1),
            ),
        )
        db.weightDao().insertAll(
            listOf(
                WeightLogEntity(id = 1, date = 0L, weightGrams = 65_000, createdAt = 1, updatedAt = 1),
                WeightLogEntity(id = 2, date = 20_000L, weightGrams = 66_400, createdAt = 1, updatedAt = 1),
            ),
        )
        db.bbtDao().insertAll(
            listOf(
                // MANUAL (null hc_record_id) + HEALTH_CONNECT (with dedup id + location) — both must survive.
                BbtLogEntity(id = 1, date = 20_000L, tempMilliC = 36_500, sourceCode = 1, createdAt = 1, updatedAt = 1),
                BbtLogEntity(
                    id = 2, date = 20_001L, tempMilliC = 36_780, sourceCode = 2, hcRecordId = "hc-bbt-a",
                    measuredAt = 1_700_000_000_000L, measurementLocationCode = 4, createdAt = 1, updatedAt = 1,
                ),
            ),
        )
        db.sleepDao().insertAll(
            listOf(
                SleepSessionEntity(
                    id = 1, startAt = 1_700_000_000L, endAt = 1_700_028_800L, durationSeconds = 28_800,
                    sourceCode = 2, hcRecordId = "hc-sleep-a", awakeSeconds = 900, lightSeconds = 12_600,
                    deepSeconds = 9_000, remSeconds = 6_300, createdAt = 1, updatedAt = 1,
                ),
                // provider with no stages → all stage buckets null (must stay null, not 0).
                SleepSessionEntity(
                    id = 2, startAt = 1_700_100_000L, endAt = 1_700_120_000L, durationSeconds = 20_000,
                    sourceCode = 2, hcRecordId = "hc-sleep-b", createdAt = 1, updatedAt = 1,
                ),
                // MANUAL session → null hc_record_id must round-trip as null (symmetry with the manual BBT row).
                SleepSessionEntity(
                    id = 3, startAt = 1_700_200_000L, endAt = 1_700_225_000L, durationSeconds = 25_000,
                    sourceCode = 1, hcRecordId = null, createdAt = 1, updatedAt = 1,
                ),
            ),
        )
        db.contraceptionDao().insertAll(
            listOf(
                ContraceptionUseEntity(id = 1, methodCode = 5, endDate = 19_000L, createdAt = 1, updatedAt = 1),
                ContraceptionUseEntity(id = 2, methodCode = 2, scheduleCode = 2, startDate = 19_500L, createdAt = 1, updatedAt = 1),
            ),
        )
        db.userProfileDao().insert(
            UserProfileEntity(birthYear = 1990, displayName = "Sam", themeId = "forest", darkModeCode = 3, dynamicColorEnabled = 0, weightUnitCode = 1, tempUnitCode = 2, healthConnectEnabled = 1, createdAt = 1, updatedAt = 1),
        )
        db.profileAvatarDao().upsert(
            ProfileAvatarEntity(image = byteArrayOf(9, 8, 7, 0, -1, -128, 127), updatedAt = 1),
        )
    }

    private suspend fun snapshot(): BackupData = BackupData(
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

    private suspend fun wipe() {
        db.symptomDao().deleteAllLogs()
        db.symptomDao().deleteAllDefinitions()
        db.flowLogDao().deleteAll()
        db.periodDao().deleteAll()
        db.trackerDao().deleteAll()
        db.weightDao().deleteAll()
        db.bbtDao().deleteAll()
        db.sleepDao().deleteAll()
        db.userProfileDao().deleteAll()
        db.profileAvatarDao().deleteAll()
    }

    private fun assertSameData(before: BackupData, after: BackupData) {
        assertEquals(before.periods, after.periods)
        assertEquals(before.flowLogs, after.flowLogs)
        assertEquals(before.symptomDefinitions, after.symptomDefinitions)
        assertEquals(before.symptomLogs, after.symptomLogs) // ids preserved → FK still resolves
        assertEquals(before.trackerLogs, after.trackerLogs)
        assertEquals(before.weightLogs, after.weightLogs)
        assertEquals(before.bbtLogs, after.bbtLogs) // manual (null id) + HC rows survive
        assertEquals(before.sleepSessions, after.sleepSessions) // null vs set stage buckets preserved
        assertEquals(before.userProfile, after.userProfile) // incl. temp_unit_code / health_connect_enabled
        assertEquals(before.profileAvatar, after.profileAvatar)
    }

    @Test
    fun exportWipeImport_restoresDataIdentically() = runBlocking {
        seed()
        val before = snapshot()
        val envelope = repo.exportToBytes("round-trip-pw".toCharArray())

        wipe()
        assertEquals(0, db.periodDao().count())
        assertEquals(0, db.symptomDao().countDefinitions())

        val imported = repo.importAndReplace(envelope, "round-trip-pw".toCharArray())

        assertSameData(before, snapshot())
        assertEquals(before.recordCount, imported.recordCount)
    }

    @Test
    fun failedImport_wrongPassphrase_leavesCurrentDataUnchanged() = runBlocking {
        seed()
        val before = snapshot()
        val envelope = repo.exportToBytes("real-passphrase".toCharArray())

        var threw = false
        try {
            repo.importAndReplace(envelope, "WRONG-passphrase".toCharArray())
        } catch (e: WrongPassphraseOrCorruptException) {
            threw = true
        }
        assertTrue("wrong passphrase must be rejected", threw)

        // Current data must be exactly as before — the failure happened before any DB write.
        assertSameData(before, snapshot())
    }

    @Test
    fun failedImport_midRestoreConstraintViolation_rollsBackToOriginalData() = runBlocking {
        seed()
        val before = snapshot()

        // A DECRYPTABLE but data-invalid backup: two periods share a start_date, which violates the
        // unique index during insertAll (OnConflictStrategy.ABORT) — a failure that happens AFTER the
        // wipe has run inside the transaction. The transaction must roll the wipe back (fail-safe).
        val corrupt = BackupData(
            periods = listOf(
                PeriodEntity(id = 500, startDate = 55_000L, endDate = null, createdAt = 1, updatedAt = 1),
                PeriodEntity(id = 501, startDate = 55_000L, endDate = null, createdAt = 1, updatedAt = 1),
            ),
            flowLogs = emptyList(),
            symptomDefinitions = emptyList(),
            symptomLogs = emptyList(),
            trackerLogs = emptyList(),
            weightLogs = emptyList(),
            bbtLogs = emptyList(),
            sleepSessions = emptyList(),
            userProfile = null,
            contraceptionUses = emptyList(),
            profileAvatar = null,
        )
        val envelope = BackupCrypto.encrypt(
            BackupSerializer.serialize(corrupt).toByteArray(Charsets.UTF_8),
            "pw12345678".toCharArray(),
        )

        var threw = false
        try {
            repo.importAndReplace(envelope, "pw12345678".toCharArray())
        } catch (e: Exception) {
            threw = true // SQLiteConstraintException from the ABORT propagates out of withTransaction
        }
        assertTrue("a mid-restore constraint violation must abort the import", threw)

        // The transaction rolled back the wipe → 100% of the original data is intact.
        assertSameData(before, snapshot())
    }
}
