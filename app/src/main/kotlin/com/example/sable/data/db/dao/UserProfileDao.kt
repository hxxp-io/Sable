package com.example.sable.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.sable.data.db.entity.UserProfileEntity
import kotlinx.coroutines.flow.Flow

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

    @Query("DELETE FROM user_profile")
    suspend fun deleteAll()
}
