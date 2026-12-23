package com.hxxp.sable.data.db.entity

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
 *
 * The profile PICTURE is deliberately NOT here — it lives in [ProfileAvatarEntity] (a separate table)
 * so this row (which the reactive theming + settings paths observe) never carries a heavy BLOB, and
 * so this data class keeps clean value semantics (no ByteArray in equals/hashCode).
 *
 * Appearance settings ([displayName], [themeId], [darkModeCode], [dynamicColorEnabled]) live here per
 * UX-UI-GUIDE.md §4 ("persisted in the encrypted store"). They are NOT health data but are protected
 * at rest like everything else. All columns are nullable (added additively in the v1→v2 migration,
 * Part F); null decodes to the sensible default in the domain layer.
 */
@Entity(tableName = "user_profile")
data class UserProfileEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: Long = SINGLETON_ID,

    /** Optional birth year, used only to select the age-banded regularity threshold. */
    @ColumnInfo(name = "birth_year")
    val birthYear: Int? = null,

    /**
     * Stable code of today's [ContraceptionType], or null if never answered. A copy kept in step by
     * ContraceptionRepository: `contraception_uses` holds the dates and is what calculations read. Kept so
     * "None" can be told apart from "not set", and never dropped (additive-only schema, Part F).
     */
    @ColumnInfo(name = "contraception_type_code")
    val contraceptionTypeCode: Int? = null,

    /** Optional display name / nickname shown in the profile & greeting. */
    @ColumnInfo(name = "display_name")
    val displayName: String? = null,

    /** Selected theme palette id (a stable string; see ThemeCatalog). null = the default theme. */
    @ColumnInfo(name = "theme_id")
    val themeId: String? = null,

    /** Stable code of [DarkModePref]; null decodes to SYSTEM. */
    @ColumnInfo(name = "dark_mode_code")
    val darkModeCode: Int? = null,

    /** Material You dynamic color (Android 12+): 1 = on, 0/null = off (brand default off). */
    @ColumnInfo(name = "dynamic_color_enabled")
    val dynamicColorEnabled: Int? = null,

    /** Stable code of [WeightUnit] for weight display (Task 5); null decodes to KILOGRAMS. */
    @ColumnInfo(name = "weight_unit_code")
    val weightUnitCode: Int? = null,

    /** Stable code of [TemperatureUnit] for BBT display (Task 6); null decodes to CELSIUS. */
    @ColumnInfo(name = "temp_unit_code")
    val tempUnitCode: Int? = null,

    /** Health Connect opt-in (Tasks 6/7): 1 = user enabled ingest, 0/null = off (default off). */
    @ColumnInfo(name = "health_connect_enabled")
    val healthConnectEnabled: Int? = null,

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
