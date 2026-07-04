package com.hxxp.sable.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * One body-weight measurement on a given day (Task 5). At most one per calendar day (unique [date]);
 * re-logging the same day updates the value (the repository upserts). Like every other event in Sable,
 * [date] is an epoch-day Long and the row lives in the SQLCipher-encrypted DB (Part E).
 *
 * The weight is stored in [weightGrams] — a canonical, UNIT-INDEPENDENT integer number of grams — so
 * all trend/average math is exact and never entangled with the user's kg/lb display choice (that choice
 * lives on the profile as [WeightUnit]). Grams as Int comfortably covers any human weight.
 */
@Entity(
    tableName = "weight_logs",
    indices = [Index(value = ["log_date"], unique = true)],
)
data class WeightLogEntity(
    @PrimaryKey(autoGenerate = true)
    @ColumnInfo(name = "id")
    val id: Long = 0L,

    /** The calendar day (epoch-day) of the measurement. Unique — one weight per day. */
    @ColumnInfo(name = "log_date")
    val date: Long,

    /** Canonical body weight in whole grams (unit-independent; converted for display via [WeightUnit]). */
    @ColumnInfo(name = "weight_grams")
    val weightGrams: Int,

    @ColumnInfo(name = "created_at")
    val createdAt: Long,

    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
)
