package com.hxxp.sable.data.backup

import com.hxxp.sable.data.db.SableDatabase
import com.hxxp.sable.data.db.entity.BbtLogEntity
import com.hxxp.sable.data.db.entity.ContraceptionType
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
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.util.Base64

/**
 * Turns a [BackupData] snapshot into the JSON PLAINTEXT that [BackupCrypto] then encrypts, and back
 * again. It never touches disk or the network — it works entirely on in-memory strings, which the
 * repository hands straight to/from the encrypted envelope (no plaintext ever persisted, Part E).
 *
 * FORMAT (stable, additive-preferred like the DB itself, Part F):
 *   • Every entity is written field-by-field with its EXPLICIT db column semantics — enums are the
 *     stable Int `*_code`s already, dates are epoch-days/millis Longs, so this is a faithful mirror
 *     of the rows and needs no enum/date interpretation here.
 *   • Nullable columns are written as JSON null (never dropped) and read back via [isNull] so a
 *     genuine 0 (e.g. epoch-day 1970-01-01) is never confused with "absent".
 *   • The avatar BLOB is Base64 (RFC 4648) — [java.util.Base64], available on minSdk 26 and the JVM.
 *   • [KEY_SCHEMA_VERSION] pins the DB schema the payload was written for. Import accepts any
 *     payload written for THIS schema or an OLDER one, and refuses only a NEWER one.
 *
 * BACKWARD COMPATIBILITY (Part F.5 — this is the sanctioned new-phone path, so it must not rot):
 * an equality check here would mean every backup ever exported becomes unrestorable the moment a
 * schema bump ships — a user exports at v5, Sable ships v6, she replaces her phone, and her only
 * off-device copy is refused. That is total data loss caused directly by an app update, which is the
 * exact outcome Part F exists to prevent.
 *
 * Tolerating an older payload is safe precisely BECAUSE the schema is additive-only (Part F.3): every
 * column added since v1 is nullable, and every table added since v1 is a new table. So a missing
 * later-version table reads as "no rows" and a missing later-version column reads as null — which is
 * exactly the state a user of that older version was in. Nothing is guessed or reshaped.
 *
 * A NEWER payload is still refused: it may contain columns and tables this build has never heard of,
 * and silently dropping them would lose data without telling anyone.
 */
object BackupSerializer {

    fun serialize(data: BackupData): String {
        val root = JSONObject()
        root.put(KEY_SCHEMA_VERSION, SableDatabase.VERSION)

        root.put(KEY_PERIODS, JSONArray().apply { data.periods.forEach { put(it.toJson()) } })
        root.put(KEY_FLOW_LOGS, JSONArray().apply { data.flowLogs.forEach { put(it.toJson()) } })
        root.put(KEY_SYMPTOM_DEFS, JSONArray().apply { data.symptomDefinitions.forEach { put(it.toJson()) } })
        root.put(KEY_SYMPTOM_LOGS, JSONArray().apply { data.symptomLogs.forEach { put(it.toJson()) } })
        root.put(KEY_TRACKER_LOGS, JSONArray().apply { data.trackerLogs.forEach { put(it.toJson()) } })
        root.put(KEY_WEIGHT_LOGS, JSONArray().apply { data.weightLogs.forEach { put(it.toJson()) } })
        root.put(KEY_BBT_LOGS, JSONArray().apply { data.bbtLogs.forEach { put(it.toJson()) } })
        root.put(KEY_SLEEP_SESSIONS, JSONArray().apply { data.sleepSessions.forEach { put(it.toJson()) } })
        root.put(KEY_CONTRACEPTION_USES, JSONArray().apply { data.contraceptionUses.forEach { put(it.toJson()) } })
        root.put(KEY_USER_PROFILE, data.userProfile?.toJson() ?: JSONObject.NULL)
        root.put(KEY_PROFILE_AVATAR, data.profileAvatar?.toJson() ?: JSONObject.NULL)
        return root.toString()
    }

    /**
     * @throws IncompatibleVersionException if the payload was written by a NEWER schema than this
     *   build understands. Older payloads are accepted (see the class KDoc).
     * @throws MalformedBackupException if the payload is structurally invalid.
     */
    fun deserialize(json: String): BackupData {
        val root = try {
            JSONObject(json)
        } catch (e: JSONException) {
            throw MalformedBackupException("This backup file is incomplete or damaged.", e)
        }

        val version = try {
            root.getInt(KEY_SCHEMA_VERSION)
        } catch (e: JSONException) {
            throw MalformedBackupException("This backup file is incomplete or damaged.", e)
        }
        // Only a payload from the FUTURE is refused. See the class KDoc: accepting older payloads is
        // what keeps every previously-exported backup restorable across schema bumps.
        if (version > SableDatabase.VERSION) {
            throw IncompatibleVersionException(version, SableDatabase.VERSION)
        }
        if (version < 1) {
            throw MalformedBackupException("This backup file is incomplete or damaged.")
        }

        return try {
            val profile =
                if (root.isNull(KEY_USER_PROFILE)) null else root.getJSONObject(KEY_USER_PROFILE).toUserProfile()
            BackupData(
                // Present in EVERY backup ever written (schema v1 tables). Absence here is a damaged
                // file, not an old one, so these stay strict — silently importing zero periods from a
                // truncated file would be worse than refusing it.
                periods = root.getJSONArray(KEY_PERIODS).map { it.toPeriod() },
                flowLogs = root.getJSONArray(KEY_FLOW_LOGS).map { it.toFlowLog() },
                symptomDefinitions = root.getJSONArray(KEY_SYMPTOM_DEFS).map { it.toSymptomDefinition() },
                symptomLogs = root.getJSONArray(KEY_SYMPTOM_LOGS).map { it.toSymptomLog() },
                // Introduced after v1, so legitimately absent from an older payload. A missing table
                // reads as "no rows" — which is precisely the state that older version was in.
                trackerLogs = root.optTable(KEY_TRACKER_LOGS) { it.toTrackerLog() },      // since v3
                weightLogs = root.optTable(KEY_WEIGHT_LOGS) { it.toWeightLog() },         // since v4
                bbtLogs = root.optTable(KEY_BBT_LOGS) { it.toBbtLog() },                  // since v5
                sleepSessions = root.optTable(KEY_SLEEP_SESSIONS) { it.toSleepSession() }, // since v5
                contraceptionUses = if (version < CONTRACEPTION_USES_SINCE) {
                    listOfNotNull(profile?.toUndatedContraceptionUse()) // what MIGRATION_5_6 would have done
                } else {
                    root.getJSONArray(KEY_CONTRACEPTION_USES).map { it.toContraceptionUse() } // every v6 backup has it
                },
                userProfile = profile,
                profileAvatar = if (root.isNull(KEY_PROFILE_AVATAR)) null else root.getJSONObject(KEY_PROFILE_AVATAR).toProfileAvatar(),
            )
        } catch (e: JSONException) {
            throw MalformedBackupException("This backup file is incomplete or damaged.", e)
        } catch (e: IllegalArgumentException) {
            // Base64.decode on a malformed avatar string.
            throw MalformedBackupException("This backup file is incomplete or damaged.", e)
        }
    }

    // ── Entity → JSON ─────────────────────────────────────────────────────────
    private fun PeriodEntity.toJson() = JSONObject()
        .put("id", id)
        .put("startDate", startDate)
        .putNullable("endDate", endDate)
        .put("createdAt", createdAt)
        .put("updatedAt", updatedAt)

    private fun FlowLogEntity.toJson() = JSONObject()
        .put("id", id)
        .put("date", date)
        .put("intensityCode", intensityCode)
        .putNullable("clotSizeCode", clotSizeCode)
        .putNullable("productTypeCode", productTypeCode)
        .putNullable("productCount", productCount)
        .putNullable("floodingCount", floodingCount)
        .put("createdAt", createdAt)
        .put("updatedAt", updatedAt)

    private fun SymptomDefinitionEntity.toJson() = JSONObject()
        .put("id", id)
        .put("name", name)
        .put("categoryCode", categoryCode)
        .put("isDefault", isDefault)
        .put("isHidden", isHidden)
        .put("sortOrder", sortOrder)
        .put("createdAt", createdAt)
        .put("updatedAt", updatedAt)

    private fun SymptomLogEntity.toJson() = JSONObject()
        .put("id", id)
        .put("date", date)
        .put("symptomDefinitionId", symptomDefinitionId)
        .put("severity", severity)
        .put("createdAt", createdAt)
        .put("updatedAt", updatedAt)

    private fun TrackerLogEntity.toJson() = JSONObject()
        .put("id", id)
        .put("date", date)
        .put("categoryCode", categoryCode)
        .put("optionCode", optionCode)
        .put("createdAt", createdAt)
        .put("updatedAt", updatedAt)

    private fun WeightLogEntity.toJson() = JSONObject()
        .put("id", id)
        .put("date", date)
        .put("weightGrams", weightGrams)
        .put("createdAt", createdAt)
        .put("updatedAt", updatedAt)

    private fun BbtLogEntity.toJson() = JSONObject()
        .put("id", id)
        .put("date", date)
        .put("tempMilliC", tempMilliC)
        .put("sourceCode", sourceCode)
        .putNullable("hcRecordId", hcRecordId)
        .putNullable("measuredAt", measuredAt)
        .putNullable("measurementLocationCode", measurementLocationCode)
        .put("createdAt", createdAt)
        .put("updatedAt", updatedAt)

    private fun SleepSessionEntity.toJson() = JSONObject()
        .put("id", id)
        .put("startAt", startAt)
        .put("endAt", endAt)
        .put("durationSeconds", durationSeconds)
        .put("sourceCode", sourceCode)
        .putNullable("hcRecordId", hcRecordId)
        .putNullable("startZoneOffsetSeconds", startZoneOffsetSeconds)
        .putNullable("endZoneOffsetSeconds", endZoneOffsetSeconds)
        .putNullable("awakeSeconds", awakeSeconds)
        .putNullable("lightSeconds", lightSeconds)
        .putNullable("deepSeconds", deepSeconds)
        .putNullable("remSeconds", remSeconds)
        .put("createdAt", createdAt)
        .put("updatedAt", updatedAt)

    private fun ContraceptionUseEntity.toJson() = JSONObject()
        .put("id", id)
        .put("methodCode", methodCode)
        .putNullable("scheduleCode", scheduleCode)
        .putNullable("startDate", startDate)
        .putNullable("endDate", endDate)
        .put("createdAt", createdAt)
        .put("updatedAt", updatedAt)

    private fun UserProfileEntity.toJson() = JSONObject()
        .put("id", id)
        .putNullable("birthYear", birthYear)
        .putNullable("contraceptionTypeCode", contraceptionTypeCode)
        .putNullable("displayName", displayName)
        .putNullable("themeId", themeId)
        .putNullable("darkModeCode", darkModeCode)
        .putNullable("dynamicColorEnabled", dynamicColorEnabled)
        .putNullable("weightUnitCode", weightUnitCode)
        .putNullable("tempUnitCode", tempUnitCode)
        .putNullable("healthConnectEnabled", healthConnectEnabled)
        .put("createdAt", createdAt)
        .put("updatedAt", updatedAt)

    private fun ProfileAvatarEntity.toJson() = JSONObject()
        .put("id", id)
        .putNullable("image", image?.let { Base64.getEncoder().encodeToString(it) })
        .put("updatedAt", updatedAt)

    // ── JSON → Entity ─────────────────────────────────────────────────────────
    private fun JSONObject.toPeriod() = PeriodEntity(
        id = getLong("id"),
        startDate = getLong("startDate"),
        endDate = longOrNull("endDate"),
        createdAt = getLong("createdAt"),
        updatedAt = getLong("updatedAt"),
    )

    private fun JSONObject.toFlowLog() = FlowLogEntity(
        id = getLong("id"),
        date = getLong("date"),
        intensityCode = getInt("intensityCode"),
        clotSizeCode = intOrNull("clotSizeCode"),
        productTypeCode = intOrNull("productTypeCode"),
        productCount = intOrNull("productCount"),
        floodingCount = intOrNull("floodingCount"),
        createdAt = getLong("createdAt"),
        updatedAt = getLong("updatedAt"),
    )

    private fun JSONObject.toSymptomDefinition() = SymptomDefinitionEntity(
        id = getLong("id"),
        name = getString("name"),
        categoryCode = getInt("categoryCode"),
        isDefault = getBoolean("isDefault"),
        isHidden = getBoolean("isHidden"),
        sortOrder = getInt("sortOrder"),
        createdAt = getLong("createdAt"),
        updatedAt = getLong("updatedAt"),
    )

    private fun JSONObject.toSymptomLog() = SymptomLogEntity(
        id = getLong("id"),
        date = getLong("date"),
        symptomDefinitionId = getLong("symptomDefinitionId"),
        severity = getInt("severity"),
        createdAt = getLong("createdAt"),
        updatedAt = getLong("updatedAt"),
    )

    private fun JSONObject.toTrackerLog() = TrackerLogEntity(
        id = getLong("id"),
        date = getLong("date"),
        categoryCode = getInt("categoryCode"),
        optionCode = getInt("optionCode"),
        createdAt = getLong("createdAt"),
        updatedAt = getLong("updatedAt"),
    )

    private fun JSONObject.toWeightLog() = WeightLogEntity(
        id = getLong("id"),
        date = getLong("date"),
        weightGrams = getInt("weightGrams"),
        createdAt = getLong("createdAt"),
        updatedAt = getLong("updatedAt"),
    )

    private fun JSONObject.toBbtLog() = BbtLogEntity(
        id = getLong("id"),
        date = getLong("date"),
        tempMilliC = getInt("tempMilliC"),
        sourceCode = getInt("sourceCode"),
        hcRecordId = stringOrNull("hcRecordId"),
        measuredAt = longOrNull("measuredAt"),
        measurementLocationCode = intOrNull("measurementLocationCode"),
        createdAt = getLong("createdAt"),
        updatedAt = getLong("updatedAt"),
    )

    private fun JSONObject.toSleepSession() = SleepSessionEntity(
        id = getLong("id"),
        startAt = getLong("startAt"),
        endAt = getLong("endAt"),
        durationSeconds = getLong("durationSeconds"),
        sourceCode = getInt("sourceCode"),
        hcRecordId = stringOrNull("hcRecordId"),
        startZoneOffsetSeconds = intOrNull("startZoneOffsetSeconds"),
        endZoneOffsetSeconds = intOrNull("endZoneOffsetSeconds"),
        awakeSeconds = longOrNull("awakeSeconds"),
        lightSeconds = longOrNull("lightSeconds"),
        deepSeconds = longOrNull("deepSeconds"),
        remSeconds = longOrNull("remSeconds"),
        createdAt = getLong("createdAt"),
        updatedAt = getLong("updatedAt"),
    )

    private fun JSONObject.toContraceptionUse() = ContraceptionUseEntity(
        id = getLong("id"),
        methodCode = getInt("methodCode"),
        scheduleCode = intOrNull("scheduleCode"),
        startDate = longOrNull("startDate"),
        endDate = longOrNull("endDate"),
        createdAt = getLong("createdAt"),
        updatedAt = getLong("updatedAt"),
    )

    /** Before v6 only today's method was stored, on the profile. */
    private fun UserProfileEntity.toUndatedContraceptionUse(): ContraceptionUseEntity? = contraceptionTypeCode
        ?.takeIf { it != ContraceptionType.NONE.code }
        ?.let { ContraceptionUseEntity(methodCode = it, createdAt = updatedAt, updatedAt = updatedAt) }

    private fun JSONObject.toUserProfile() = UserProfileEntity(
        id = getLong("id"),
        birthYear = intOrNull("birthYear"),
        contraceptionTypeCode = intOrNull("contraceptionTypeCode"),
        displayName = stringOrNull("displayName"),
        themeId = stringOrNull("themeId"),
        darkModeCode = intOrNull("darkModeCode"),
        dynamicColorEnabled = intOrNull("dynamicColorEnabled"),
        weightUnitCode = intOrNull("weightUnitCode"),
        tempUnitCode = intOrNull("tempUnitCode"),
        healthConnectEnabled = intOrNull("healthConnectEnabled"),
        createdAt = getLong("createdAt"),
        updatedAt = getLong("updatedAt"),
    )

    private fun JSONObject.toProfileAvatar() = ProfileAvatarEntity(
        id = getLong("id"),
        image = stringOrNull("image")?.let { Base64.getDecoder().decode(it) },
        updatedAt = getLong("updatedAt"),
    )

    // ── JSON helpers ──────────────────────────────────────────────────────────
    /** Put a nullable value as JSON null (org.json's put(k, null) would DROP the key). */
    private fun JSONObject.putNullable(key: String, value: Any?): JSONObject =
        put(key, value ?: JSONObject.NULL)

    // isNull is true for BOTH an explicit null and a missing key → robust either way.
    private fun JSONObject.longOrNull(key: String): Long? = if (isNull(key)) null else getLong(key)
    private fun JSONObject.intOrNull(key: String): Int? = if (isNull(key)) null else getInt(key)
    private fun JSONObject.stringOrNull(key: String): String? = if (isNull(key)) null else getString(key)

    private inline fun <T> JSONArray.map(transform: (JSONObject) -> T): List<T> =
        (0 until length()).map { transform(getJSONObject(it)) }

    /**
     * Reads a table that may legitimately be absent because the payload predates it. Returns an empty
     * list when the key is missing or JSON-null; a present-but-malformed array still throws (via the
     * caller's JSONException handling), so corruption is never mistaken for age.
     */
    private inline fun <T> JSONObject.optTable(key: String, transform: (JSONObject) -> T): List<T> =
        if (isNull(key)) emptyList() else getJSONArray(key).map(transform)

    private const val KEY_SCHEMA_VERSION = "schemaVersion"
    private const val KEY_PERIODS = "periods"
    private const val KEY_FLOW_LOGS = "flowLogs"
    private const val KEY_SYMPTOM_DEFS = "symptomDefinitions"
    private const val KEY_SYMPTOM_LOGS = "symptomLogs"
    private const val KEY_TRACKER_LOGS = "trackerLogs"
    private const val KEY_WEIGHT_LOGS = "weightLogs"
    private const val KEY_BBT_LOGS = "bbtLogs"
    private const val KEY_SLEEP_SESSIONS = "sleepSessions"
    private const val KEY_CONTRACEPTION_USES = "contraceptionUses"
    private const val CONTRACEPTION_USES_SINCE = 6
    private const val KEY_USER_PROFILE = "userProfile"
    private const val KEY_PROFILE_AVATAR = "profileAvatar"
}
