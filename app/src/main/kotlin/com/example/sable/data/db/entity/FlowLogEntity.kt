package com.example.sable.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Per-day flow / volume signal (CLAUDE.md §B.2 flow). Deliberately DECOUPLED from [PeriodEntity]:
 * flow (including spotting) can occur outside a recorded period, and modeling it per calendar day
 * keeps the VOLUME vital-sign axis independently computable.
 *
 * [intensityCode]/[clotSizeCode]/[productTypeCode] persist the STABLE integer codes of
 * [FlowIntensity]/[ClotSize]/[ProductType] (see Enums.kt) — never ordinals/names.
 *
 * PBAC-style volume estimation (SCIENCE-FRAMEWORK.md §5) is a later tier; [productCount] and
 * [floodingCount] are captured now so that feature needs no schema change (additive-preferred, Part F).
 */
@Entity(
    tableName = "flow_logs",
    indices = [Index(value = ["log_date"], unique = true)],
)
data class FlowLogEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0L,

    /** The calendar day this flow was logged (epoch-day). One flow log per date. */
    @ColumnInfo(name = "log_date")
    val date: Long,

    /** Stable code of [FlowIntensity]. */
    @ColumnInfo(name = "intensity_code")
    val intensityCode: Int,

    /** Stable code of [ClotSize], or null if not recorded. */
    @ColumnInfo(name = "clot_size_code")
    val clotSizeCode: Int? = null,

    /** Stable code of [ProductType], or null if not recorded. */
    @ColumnInfo(name = "product_type_code")
    val productTypeCode: Int? = null,

    /** Number of products used that day (optional; for future PBAC estimation). */
    @ColumnInfo(name = "product_count")
    val productCount: Int? = null,

    /** Count of flooding / "accident" events that day (optional; PBAC signal). */
    @ColumnInfo(name = "flooding_count")
    val floodingCount: Int? = null,

    @ColumnInfo(name = "created_at")
    val createdAt: Long,

    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
)
