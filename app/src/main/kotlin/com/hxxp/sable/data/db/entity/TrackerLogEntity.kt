package com.hxxp.sable.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * One selected daily-tracker option (the unified model for Tasks 2–4). Each row = "on this day the user
 * selected this option in this category" — e.g. (date, MOOD, HAPPY) or (date, STOOL, type-4). Only the
 * stable Int codes are stored ([TrackerCategory.code], [TrackerOption.code]), so adding categories/
 * options is code-only, never a schema change (Part F additive-preferred).
 *
 * A user can select several options in a multi-select category (mood, symptoms, …) → several rows for
 * that (date, category). Single-select categories (sex-drive, stool, test results) are enforced in the
 * repository (replace within the category), not by the schema. The unique index prevents duplicate
 * selections. All in the SQLCipher-encrypted DB (Part E).
 */
@Entity(
    tableName = "tracker_logs",
    indices = [
        Index(value = ["log_date", "category_code", "option_code"], unique = true),
        Index(value = ["log_date"]),
    ],
)
data class TrackerLogEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0L,

    /** The calendar day (epoch-day) this selection applies to. */
    @ColumnInfo(name = "log_date")
    val date: Long,

    /** Stable code of [TrackerCategory]. */
    @ColumnInfo(name = "category_code")
    val categoryCode: Int,

    /** Stable code of the selected [TrackerOption] (unique within its category). */
    @ColumnInfo(name = "option_code")
    val optionCode: Int,

    @ColumnInfo(name = "created_at")
    val createdAt: Long,

    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
)
