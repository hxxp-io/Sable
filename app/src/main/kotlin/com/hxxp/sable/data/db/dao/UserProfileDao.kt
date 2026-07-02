package com.hxxp.sable.data.db.dao

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.hxxp.sable.data.db.entity.UserProfileEntity
import kotlinx.coroutines.flow.Flow

/**
 * Lean projection of just the appearance columns, so the reactive theming path can observe theme
 * changes WITHOUT loading the whole profile row (and never touches the avatar, which is a separate table).
 */
data class AppearanceSettings(
    @ColumnInfo(name = "theme_id") val themeId: String?,
    @ColumnInfo(name = "dark_mode_code") val darkModeCode: Int?,
    @ColumnInfo(name = "dynamic_color_enabled") val dynamicColorEnabled: Int?,
)

/** Data access for the optional single-row user profile. */
@Dao
interface UserProfileDao {

    /**
     * Insert the singleton profile on first creation. ABORT (not REPLACE): REPLACE performs
     * delete-then-insert and would silently clobber [UserProfileEntity.createdAt]. The repository
     * composes an "upsert" as get-or-create + [update] so the original created_at is preserved.
     */
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(profile: UserProfileEntity)

    @Update
    suspend fun update(profile: UserProfileEntity)

    // Callers pass UserProfileEntity.SINGLETON_ID (default parameter values are intentionally not
    // used on DAO query methods to avoid Room code-gen edge cases).
    @Query("SELECT * FROM user_profile WHERE id = :id LIMIT 1")
    suspend fun get(id: Long): UserProfileEntity?

    @Query("SELECT * FROM user_profile WHERE id = :id LIMIT 1")
    fun observe(id: Long): Flow<UserProfileEntity?>

    /** Lean appearance projection for the theming path (no avatar/PII loaded). */
    @Query("SELECT theme_id, dark_mode_code, dynamic_color_enabled FROM user_profile WHERE id = :id LIMIT 1")
    fun observeAppearance(id: Long): Flow<AppearanceSettings?>

    @Query("DELETE FROM user_profile")
    suspend fun deleteAll()
}
