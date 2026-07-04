package com.hxxp.sable.data.health

/**
 * The domain seam for Health Connect (Tasks 6/7). These are PLAIN app types — NOT androidx.health
 * record types — so nothing Health-Connect-specific leaks past [HealthConnectGateway] into repositories
 * or UI, and every consumer stays unit-testable with a fake (the emulator/CI has no HC provider).
 */

/** The three availability states, mapping Health Connect's `getSdkStatus` result. */
enum class HcAvailability {
    /** Provider present and usable — the only state in which reads may happen. */
    AVAILABLE,

    /** Provider missing or too old — the app may offer a deep-link to install/update it. */
    PROVIDER_UPDATE_REQUIRED,

    /** This device can never provide Health Connect (OS too old, etc.) — hide the feature. */
    UNAVAILABLE,
}

/** The Health Connect record types Sable reads. Each maps to one READ permission. */
enum class HcType { BBT, SLEEP }

/**
 * One basal body-temperature reading ingested from Health Connect.
 *
 * @property hcRecordId Health Connect `Metadata.id` — the idempotency/dedup key.
 * @property dayEpochDay the LOCAL calendar day the reading belongs to (the gateway resolves this from the
 *   record's own zone offset, the authoritative context), used as the per-day key in `bbt_logs`.
 * @property temperatureMilliC temperature in canonical whole milli-degrees-Celsius (rounded).
 * @property measuredAtEpochMillis when the reading was taken (basal timing is clinically relevant).
 * @property measurementLocationCode stable [com.hxxp.sable.data.db.entity.BbtMeasurementLocation] code.
 */
data class BbtReading(
    val hcRecordId: String,
    val dayEpochDay: Long,
    val temperatureMilliC: Int,
    val measuredAtEpochMillis: Long,
    val measurementLocationCode: Int,
)

/**
 * One sleep session ingested from Health Connect. Stage-second buckets are null when the provider did
 * not differentiate stages (many emit only a single "sleeping" span). [durationSeconds] is always
 * present (end − start).
 */
data class SleepReading(
    val hcRecordId: String,
    val startEpochSecond: Long,
    val endEpochSecond: Long,
    val durationSeconds: Long,
    val startZoneOffsetSeconds: Int?,
    val endZoneOffsetSeconds: Int?,
    val awakeSeconds: Long?,
    val lightSeconds: Long?,
    val deepSeconds: Long?,
    val remSeconds: Long?,
)
