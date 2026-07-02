package com.example.sable.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Optional, single-row user profile (CLAUDE.md §B.2 life-stage/context).
 *
 * Everything here is OPTIONAL. We store [birthYear] (not full date of birth) as privacy
 * data-minimization: a year is enough to pick the age-banded regularity threshold
 * (ClinicalConstants.regularityVariationMaxDays) without recording an exact birthdate.
 *
 * [contraceptionTypeCode] persists the stable code of [ContraceptionType]. Withdrawal bleeds under
 * combined hormonal methods are not true menstruation (CLAUDE.md §B.2) — prediction/flag logic
 * must account for this. null = "not set"; ContraceptionType.NONE = "user says none".
 *
 * This row lives in the SQLCipher-encrypted DB like all other data (Part E). It is enforced as a
 * singleton via a fixed primary key [SINGLETON_ID].
 */
@Entity(tableName = "user_profile")
data class UserProfileEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: Long = SINGLETON_ID,

    /** Optional birth year, used only to select the age-banded regularity threshold. */
    @ColumnInfo(name = "birth_year")
    val birthYear: Int? = null,

    /** Stable code of [ContraceptionType], or null if not set. */
    @ColumnInfo(name = "contraception_type_code")
    val contraceptionTypeCode: Int? = null,

    @ColumnInfo(name = "created_at")
    val createdAt: Long,

    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
) {
    companion object {
        /** The only valid primary key — the profile is a singleton row. */
        const val SINGLETON_ID: Long = 1L
    }
}
