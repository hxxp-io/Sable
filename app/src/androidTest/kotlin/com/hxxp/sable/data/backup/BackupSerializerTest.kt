package com.hxxp.sable.data.backup

import androidx.test.ext.junit.runners.AndroidJUnit4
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
        contraceptionUses = listOf(
            // an undated method (from before v6) and a fully described one
            ContraceptionUseEntity(id = 6000, methodCode = 5, endDate = 19_000L, createdAt = 500, updatedAt = 500),
            ContraceptionUseEntity(
                id = 6001, methodCode = 2, scheduleCode = 1, startDate = 19_001L, endDate = null, createdAt = 501, updatedAt = 501,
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
        assertEquals(original.contraceptionUses, restored.contraceptionUses) // incl. unknown dates
        assertEquals(original.userProfile, restored.userProfile) // incl. weightUnitCode/tempUnitCode/healthConnectEnabled
        assertEquals(original.profileAvatar, restored.profileAvatar) // content-based equals on the ByteArray
    }

    @Test
    fun nullSingletons_andEmptyLists_roundTrip() {
        val empty = BackupData(emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), contraceptionUses = emptyList(), userProfile = null, profileAvatar = null)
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
    fun newerSchemaVersion_throwsIncompatibleVersion() {
        val bumped = JSONObject(BackupSerializer.serialize(fullSnapshot()))
            .put("schemaVersion", 9999)
            .toString()
        assertThrows(IncompatibleVersionException::class.java) { BackupSerializer.deserialize(bumped) }
    }

    /**
     * Part F.5 regression: an OLDER backup must still restore.
     *
     * The import used to require schemaVersion == SableDatabase.VERSION, which meant every backup a
     * user had ever exported became permanently unrestorable the moment a schema bump shipped — total
     * data loss caused directly by an app update, on the one path Part F designates as the sanctioned
     * new-phone route. This simulates a v2-era payload: the schema version is 2 and the tables added
     * in v3/v4/v5 are absent entirely, exactly as that build would have written it.
     */
    @Test
    fun olderSchemaVersion_isAccepted_andLaterTablesReadAsEmpty() {
        val v2Payload = JSONObject(BackupSerializer.serialize(fullSnapshot()))
            .put("schemaVersion", 2)
            .apply {
                remove("trackerLogs")    // added in v3
                remove("weightLogs")     // added in v4
                remove("bbtLogs")        // added in v5
                remove("sleepSessions")  // added in v5
            }
            .toString()

        val restored = BackupSerializer.deserialize(v2Payload)

        // The v1 tables survive untouched — this is the data the user actually cares about.
        assertEquals(fullSnapshot().periods, restored.periods)
        assertEquals(fullSnapshot().flowLogs, restored.flowLogs)
        assertEquals(fullSnapshot().symptomDefinitions, restored.symptomDefinitions)
        assertEquals(fullSnapshot().symptomLogs, restored.symptomLogs)
        assertEquals(fullSnapshot().userProfile, restored.userProfile)

        // Tables that did not exist yet read as "no rows", which is the state that version was in.
        assertEquals(emptyList<Any>(), restored.trackerLogs)
        assertEquals(emptyList<Any>(), restored.weightLogs)
        assertEquals(emptyList<Any>(), restored.bbtLogs)
        assertEquals(emptyList<Any>(), restored.sleepSessions)
        assertEquals(emptyList<Any>(), restored.contraceptionUses)
    }

    /** Before v6 only the current method was kept, on the profile: restoring must not lose it. */
    @Test
    fun aBackupFromBeforeV6_turnsItsMethodIntoAnUndatedEntry() {
        fun restoredFrom(code: Int?) = BackupSerializer.deserialize(
            JSONObject(
                BackupSerializer.serialize(
                    fullSnapshot().let { it.copy(userProfile = it.userProfile!!.copy(contraceptionTypeCode = code)) },
                ),
            ).put("schemaVersion", 5).apply { remove("contraceptionUses") }.toString(),
        ).contraceptionUses

        val pill = restoredFrom(2).single()
        assertEquals(2, pill.methodCode)
        assertNull(pill.startDate)
        assertNull(pill.endDate)
        assertEquals(emptyList<Any>(), restoredFrom(1)) // "None"
        assertEquals(emptyList<Any>(), restoredFrom(null))
    }

    @Test(expected = MalformedBackupException::class)
    fun aCurrentBackupWithoutItsBirthControl_isRefusedAsDamaged() {
        BackupSerializer.deserialize(
            JSONObject(BackupSerializer.serialize(fullSnapshot())).apply { remove("contraceptionUses") }.toString(),
        )
    }

    /**
     * A v1-era payload predates the profile_avatar table AND the v2 appearance columns. Both must
     * degrade to null rather than throwing — the columns are all nullable, which is what makes
     * tolerating an older payload safe (schema is additive-only, Part F.3).
     */
    @Test
    fun v1SchemaVersion_missingAvatarAndAppearanceColumns_readsAsNull() {
        val v1Profile = JSONObject()
            .put("id", UserProfileEntity.SINGLETON_ID)
            .put("birthYear", 1995)
            .put("createdAt", 500)
            .put("updatedAt", 600)
        val v1Payload = JSONObject(BackupSerializer.serialize(fullSnapshot()))
            .put("schemaVersion", 1)
            .put("userProfile", v1Profile)
            .apply {
                remove("profileAvatar")  // table added in v2
                remove("trackerLogs")
                remove("weightLogs")
                remove("bbtLogs")
                remove("sleepSessions")
            }
            .toString()

        val restored = BackupSerializer.deserialize(v1Payload)

        assertNull(restored.profileAvatar)
        val profile = restored.userProfile!!
        assertEquals(1995, profile.birthYear)
        assertNull(profile.themeId)             // v2 column
        assertNull(profile.weightUnitCode)      // v4 column
        assertNull(profile.tempUnitCode)        // v5 column
        assertNull(profile.healthConnectEnabled)
    }

    /** A present-but-corrupt later table is still a malformed file, not an old one. */
    @Test
    fun corruptLaterTable_isMalformedNotTreatedAsAbsent() {
        val broken = JSONObject(BackupSerializer.serialize(fullSnapshot()))
            .put("weightLogs", org.json.JSONArray().put(JSONObject().put("id", 1)))
            .toString()
        assertThrows(MalformedBackupException::class.java) { BackupSerializer.deserialize(broken) }
    }

    @Test
    fun malformedPayload_throwsMalformed() {
        assertThrows(MalformedBackupException::class.java) { BackupSerializer.deserialize("{ not json") }
        // Valid JSON but missing the schema version:
        assertThrows(MalformedBackupException::class.java) { BackupSerializer.deserialize("{\"periods\":[]}") }
    }
}
