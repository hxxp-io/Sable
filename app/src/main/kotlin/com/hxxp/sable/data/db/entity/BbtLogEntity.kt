package com.hxxp.sable.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * One basal body-temperature reading for a calendar day (Task 6). At most one canonical BBT per day
 * (unique [date]); re-logging the same day updates it (the repository upserts). Like every event in
 * Sable it lives in the SQLCipher-encrypted DB (Part E).
 *
 * The temperature is stored in [tempMilliC] — canonical, UNIT-INDEPENDENT integer MILLI-degrees-Celsius
 * (36.50 °C = 36500) — so trend math is exact and never entangled with the user's °C/°F choice, and no
 * floating-point value from Health Connect is ever persisted (avoids drift).
 *
 * TIME UNITS (three distinct encodings across Sable — do not mix): [date] is an epoch-DAY; [measuredAt]
 * (when the HC reading was actually taken — basal timing is clinically relevant) is epoch-MILLIS;
 * [createdAt]/[updatedAt] are epoch-MILLIS.
 *
 * PROVENANCE: [sourceCode] ([DataSource]) distinguishes a typed value from a Health-Connect-ingested one.
 * [hcRecordId] is the HC `Metadata.id` (NULL for manual entries) — the idempotency key for re-import. Its
 * UNIQUE index treats NULLs as DISTINCT (SQLite), so any number of manual (null) rows coexist while a
 * given HC record can only be imported once.
 */
@Entity(
    tableName = "bbt_logs",
    indices = [
        Index(value = ["log_date"], unique = true),
        Index(value = ["hc_record_id"], unique = true),
    ],
)
data class BbtLogEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0L,

    /** Calendar day (epoch-day) the reading applies to. Unique — one BBT per day. */
    @ColumnInfo(name = "log_date")
    val date: Long,

    /** Canonical basal temperature in whole milli-degrees-Celsius (unit-independent). */
    @ColumnInfo(name = "temp_milli_c")
    val tempMilliC: Int,

    /** Stable [DataSource] code: MANUAL or HEALTH_CONNECT. */
    @ColumnInfo(name = "source_code")
    val sourceCode: Int,

    /** Health Connect `Metadata.id` for dedup; NULL for manual entries. */
    @ColumnInfo(name = "hc_record_id")
    val hcRecordId: String? = null,

    /** When the reading was actually taken (epoch-MILLIS); NULL if unknown/manual. */
    @ColumnInfo(name = "measured_at")
    val measuredAt: Long? = null,

    /** Stable [BbtMeasurementLocation] code (oral/vaginal/…); NULL if unspecified. */
    @ColumnInfo(name = "measurement_location_code")
    val measurementLocationCode: Int? = null,

    @ColumnInfo(name = "created_at")
    val createdAt: Long,

    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
)
