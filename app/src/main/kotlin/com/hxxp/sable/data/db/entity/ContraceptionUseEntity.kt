package com.hxxp.sable.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * One stretch of time on one birth control method. The method in use today is the row with no
 * [endDate]; earlier rows let Sable read earlier cycles for what they were. Rows never overlap
 * (ContraceptionDateRules), so any day has at most one method.
 *
 * Lives in the SQLCipher-encrypted DB like all other data (Part E). Brand and dose are deliberately not
 * asked for: nothing Sable calculates depends on them.
 */
@Entity(
    tableName = "contraception_uses",
    indices = [Index(value = ["start_date"])],
)
data class ContraceptionUseEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0L,

    /** Stable code of [ContraceptionType]; never NONE. */
    @ColumnInfo(name = "method_code")
    val methodCode: Int,

    /** Stable code of [PackSchedule] for the pill, patch or ring; null = not sure, or not relevant. */
    @ColumnInfo(name = "schedule_code")
    val scheduleCode: Int? = null,

    /** First day (epoch-day), or null when the user doesn't remember: "since before anything logged". */
    @ColumnInfo(name = "start_date")
    val startDate: Long? = null,

    /** Last day, inclusive (for the injection: the day of the last one). Null = still using it. */
    @ColumnInfo(name = "end_date")
    val endDate: Long? = null,

    @ColumnInfo(name = "created_at")
    val createdAt: Long,

    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
)
