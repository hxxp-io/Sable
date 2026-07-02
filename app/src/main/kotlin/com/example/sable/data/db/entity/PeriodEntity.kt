package com.example.sable.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * A single menstrual bleeding episode — the cycle ANCHOR (CLAUDE.md §B.2).
 *
 * Dates are stored as EPOCH-DAY (java.time.LocalDate.toEpochDay(): days since 1970-01-01),
 * which is timezone- and DST-independent. Cycle math is calendar-date arithmetic, so we must
 * NOT store instants/millis for period dates — that reintroduces the timezone-boundary bugs the
 * project explicitly guards against. Audit timestamps ([createdAt]/[updatedAt]) ARE instants
 * (epoch millis) because they order events, not calendar days.
 *
 * INVARIANTS (enforced in the domain/DAO layer; SQLite can't express them cleanly):
 *   • [endDate] is null while the period is ongoing; once set, endDate >= startDate.
 *   • Two periods cannot start on the same day → unique index on [startDate].
 *
 * Derived values are NOT stored (avoid redundancy / drift):
 *   • bleeding_duration = endDate - startDate + 1 (normal ≤ 8 d, ClinicalConstants).
 *   • cycle_length = next.startDate - this.startDate (start-to-start; normal 24–38 d).
 */
@Entity(
    tableName = "periods",
    indices = [Index(value = ["start_date"], unique = true)],
)
data class PeriodEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0L,

    /** First day of bleeding (epoch-day). The cycle anchor. */
    @ColumnInfo(name = "start_date")
    val startDate: Long,

    /** Last day of bleeding (epoch-day), or null while the period is ongoing. */
    @ColumnInfo(name = "end_date")
    val endDate: Long? = null,

    /** Audit: when this row was first created (epoch millis, UTC instant). */
    @ColumnInfo(name = "created_at")
    val createdAt: Long,

    /** Audit: when this row was last modified (epoch millis, UTC instant). */
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
)
