package com.hxxp.sable.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * One sleep session (Task 7), ingested read-only from Health Connect (phone sensors or any third-party
 * provider). A session is keyed on an absolute instant (it can cross midnight, so an epoch-day would be
 * ambiguous). Lives in the SQLCipher-encrypted DB (Part E).
 *
 * TIME UNITS (do not mix): [startAt]/[endAt] are epoch-SECONDS (from `Instant.epochSecond`);
 * [createdAt]/[updatedAt] are epoch-MILLIS. [durationSeconds] is always `endAt - startAt` — computable
 * even when a provider emits no stages.
 *
 * STAGE SUMMARY is denormalized onto the row ([awakeSeconds]/[lightSeconds]/[deepSeconds]/[remSeconds],
 * each summed from the session's stages). NULL means the provider did not differentiate that stage (many
 * emit only a single "sleeping" span or no stages at all) — NULL is deliberately distinct from 0.
 *
 * [hcRecordId] is the HC `Metadata.id`; its UNIQUE index makes re-import idempotent. The zone offsets are
 * kept so local bedtime can be reconstructed without the device's current zone.
 */
@Entity(
    tableName = "sleep_sessions",
    indices = [
        Index(value = ["hc_record_id"], unique = true),
        Index(value = ["start_at"]),
    ],
)
data class SleepSessionEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0L,

    /** Session start (epoch-SECOND). */
    @ColumnInfo(name = "start_at")
    val startAt: Long,

    /** Session end (epoch-SECOND). */
    @ColumnInfo(name = "end_at")
    val endAt: Long,

    /** endAt − startAt, seconds (always present, even without stages). */
    @ColumnInfo(name = "duration_seconds")
    val durationSeconds: Long,

    /** Stable [DataSource] code (currently HEALTH_CONNECT; MANUAL reserved for a future manual session). */
    @ColumnInfo(name = "source_code")
    val sourceCode: Int,

    /** Health Connect `Metadata.id` for dedup; NULL for non-HC rows. */
    @ColumnInfo(name = "hc_record_id")
    val hcRecordId: String? = null,

    @ColumnInfo(name = "start_zone_offset_seconds")
    val startZoneOffsetSeconds: Int? = null,

    @ColumnInfo(name = "end_zone_offset_seconds")
    val endZoneOffsetSeconds: Int? = null,

    @ColumnInfo(name = "awake_seconds")
    val awakeSeconds: Long? = null,

    @ColumnInfo(name = "light_seconds")
    val lightSeconds: Long? = null,

    @ColumnInfo(name = "deep_seconds")
    val deepSeconds: Long? = null,

    @ColumnInfo(name = "rem_seconds")
    val remSeconds: Long? = null,

    @ColumnInfo(name = "created_at")
    val createdAt: Long,

    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
)
