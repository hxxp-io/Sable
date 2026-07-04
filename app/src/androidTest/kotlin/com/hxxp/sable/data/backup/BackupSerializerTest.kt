package com.hxxp.sable.data.backup

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.hxxp.sable.data.db.entity.FlowLogEntity
import com.hxxp.sable.data.db.entity.PeriodEntity
import com.hxxp.sable.data.db.entity.ProfileAvatarEntity
import com.hxxp.sable.data.db.entity.BbtLogEntity
import com.hxxp.sable.data.db.entity.SleepSessionEntity
import com.hxxp.sable.data.db.entity.SymptomDefinitionEntity
import com.hxxp.sable.data.db.entity.SymptomLogEntity
import com.hxxp.sable.data.db.entity.TrackerLogEntity
import com.hxxp.sable.data.db.entity.UserProfileEntity
import com.hxxp.sable.data.db.entity.WeightLogEntity
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Verifies the JSON payload serializer ([BackupSerializer]) is a LOSSLESS, faithful mirror of every
 * table — the property the whole "never lose data" promise (Part F) depends on. Uses the real
 * Android org.json/Base64. Exercises: nullable columns both set and null, a genuine 0 value (which
 * must never be confused with "absent"), Unicode text, avatar bytes incl. 0x00, and the schema-
 * version + malformed-input guards.
 */
@RunWith(AndroidJUnit4::class)
class BackupSerializerTest {

    private fun fullSnapshot(): BackupData = BackupData(
        periods = listOf(
            PeriodEntity(id = 1, startDate = 0L, endDate = 5L, createdAt = 100, updatedAt = 200), // startDate 0 == epoch day!
            PeriodEntity(id = 2, startDate = 20_000L, endDate = null, createdAt = 101, updatedAt = 201),
        ),
        flowLogs = listOf(
            FlowLogEntity(
                id = 10, date = 20_000L, intensityCode = 3, clotSizeCode = 2, productTypeCode = 1,
                productCount = 4, floodingCount = 0, createdAt = 300, updatedAt = 300,
            ),
            FlowLogEntity(
                id = 11, date = 20_001L, intensityCode = 1, clotSizeCode = null, productTypeCode = null,
                productCount = null, floodingCount = null, createdAt = 301, updatedAt = 301,
            ),
        ),
        symptomDefinitions = listOf(
            SymptomDefinitionEntity(id = 100, name = "Cramps", categoryCode = 1, isDefault = true, isHidden = false, sortOrder = 0, createdAt = 1, updatedAt = 1),
            SymptomDefinitionEntity(id = 101, name = "Låg energi 🌙", categoryCode = 2, isDefault = false, isHidden = true, sortOrder = 5, createdAt = 2, updatedAt = 2),
        ),
        symptomLogs = listOf(
            SymptomLogEntity(id = 1000, date = 20_000L, symptomDefinitionId = 100, severity = 3, createdAt = 400, updatedAt = 400),
            SymptomLogEntity(id = 1001, date = 20_000L, symptomDefinitionId = 101, severity = 6, createdAt = 401, updatedAt = 401),
        ),
        trackerLogs = listOf(
            // date 0 (epoch day!) must survive; multi-select (two moods same day) + single-select categories.
            TrackerLogEntity(id = 2000, date = 0L, categoryCode = 1, optionCode = 1, createdAt = 500, updatedAt = 500),
            TrackerLogEntity(id = 2001, date = 0L, categoryCode = 1, optionCode = 6, createdAt = 501, updatedAt = 501),
            TrackerLogEntity(id = 2002, date = 20_000L, categoryCode = 6, optionCode = 4, createdAt = 502, updatedAt = 502),
        ),
        weightLogs = listOf(
            WeightLogEntity(id = 3000, date = 0L, weightGrams = 68_500, createdAt = 500, updatedAt = 500),
            WeightLogEntity(id = 3001, date = 20_000L, weightGrams = 70_250, createdAt = 501, updatedAt = 501),
        ),
        bbtLogs = listOf(
            // MANUAL (all HC fields null) + HEALTH_CONNECT (all set) — prove null!=absent and full fidelity.
            BbtLogEntity(id = 4000, date = 0L, tempMilliC = 36_500, sourceCode = 1, createdAt = 500, updatedAt = 500),
            BbtLogEntity(
                id = 4001, date = 20_000L, tempMilliC = 36_820, sourceCode = 2, hcRecordId = "hc-bbt-1",
                measuredAt = 1_700_000_000_000L, measurementLocationCode = 10, createdAt = 501, updatedAt = 501,
            ),
        ),
        sleepSessions = listOf(
            // one with stage buckets populated, one with them all null (provider gave no stages).
            SleepSessionEntity(
                id = 5000, startAt = 1_700_000_000L, endAt = 1_700_028_800L, durationSeconds = 28_800,
                sourceCode = 2, hcRecordId = "hc-sleep-1", startZoneOffsetSeconds = 3_600, endZoneOffsetSeconds = 3_600,
                awakeSeconds = 900, lightSeconds = 12_600, deepSeconds = 9_000, remSeconds = 6_300,
                createdAt = 500, updatedAt = 500,
            ),
            SleepSessionEntity(
                id = 5001, startAt = 1_700_100_000L, endAt = 1_700_120_000L, durationSeconds = 20_000,
                sourceCode = 2, hcRecordId = "hc-sleep-2", createdAt = 501, updatedAt = 501,
            ),
        ),
        userProfile = UserProfileEntity(
            id = UserProfileEntity.SINGLETON_ID, birthYear = 1995, contraceptionTypeCode = null,
            displayName = "Rae — 名前", themeId = "ocean", darkModeCode = 2, dynamicColorEnabled = 0,
            weightUnitCode = 2, tempUnitCode = 2, healthConnectEnabled = 1, createdAt = 500, updatedAt = 600,
        ),
        profileAvatar = ProfileAvatarEntity(
            id = ProfileAvatarEntity.SINGLETON_ID,
            image = byteArrayOf(0, 1, 2, 3, 127, -128, -1, 0, 42),
            updatedAt = 700,
        ),
    )

    @Test
    fun serialize_thenDeserialize_isLossless() {
        val original = fullSnapshot()
        val restored = BackupSerializer.deserialize(BackupSerializer.serialize(original))

        assertEquals(original.periods, restored.periods)
        assertEquals(original.flowLogs, restored.flowLogs)
        assertEquals(original.symptomDefinitions, restored.symptomDefinitions)
        assertEquals(original.symptomLogs, restored.symptomLogs)
        assertEquals(original.trackerLogs, restored.trackerLogs)
        assertEquals(original.weightLogs, restored.weightLogs)
        assertEquals(original.bbtLogs, restored.bbtLogs) // incl. null vs set HC fields
        assertEquals(original.sleepSessions, restored.sleepSessions) // incl. null vs set stage buckets
        assertEquals(original.userProfile, restored.userProfile) // incl. weightUnitCode/tempUnitCode/healthConnectEnabled
        assertEquals(original.profileAvatar, restored.profileAvatar) // content-based equals on the ByteArray
    }

    @Test
    fun nullSingletons_andEmptyLists_roundTrip() {
        val empty = BackupData(emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), userProfile = null, profileAvatar = null)
        val restored = BackupSerializer.deserialize(BackupSerializer.serialize(empty))
        assertEquals(0, restored.recordCount)
        assertNull(restored.userProfile)
        assertNull(restored.profileAvatar)
    }

    @Test
    fun nullAvatarImage_roundTripsAsNull() {
        val data = fullSnapshot().copy(
            profileAvatar = ProfileAvatarEntity(image = null, updatedAt = 700),
        )
        val restored = BackupSerializer.deserialize(BackupSerializer.serialize(data))
        assertNull(restored.profileAvatar!!.image)
    }

    @Test
    fun differentSchemaVersion_throwsIncompatibleVersion() {
        val bumped = JSONObject(BackupSerializer.serialize(fullSnapshot()))
            .put("schemaVersion", 9999)
            .toString()
        assertThrows(IncompatibleVersionException::class.java) { BackupSerializer.deserialize(bumped) }
    }

    @Test
    fun malformedPayload_throwsMalformed() {
        assertThrows(MalformedBackupException::class.java) { BackupSerializer.deserialize("{ not json") }
        // Valid JSON but missing the schema version:
        assertThrows(MalformedBackupException::class.java) { BackupSerializer.deserialize("{\"periods\":[]}") }
    }
}
