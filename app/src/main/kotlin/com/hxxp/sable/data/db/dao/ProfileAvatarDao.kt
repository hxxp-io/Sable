package com.hxxp.sable.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.hxxp.sable.data.db.entity.ProfileAvatarEntity
import kotlinx.coroutines.flow.Flow

/** Data access for the singleton profile picture (kept apart so it isn't loaded on the theming path). */
@Dao
interface ProfileAvatarDao {

    /** REPLACE is fine here — there is no created_at to preserve; the row just holds the current image. */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(avatar: ProfileAvatarEntity)

    @Query("SELECT * FROM profile_avatar WHERE id = :id LIMIT 1")
    suspend fun get(id: Long): ProfileAvatarEntity?

    @Query("SELECT * FROM profile_avatar WHERE id = :id LIMIT 1")
    fun observe(id: Long): Flow<ProfileAvatarEntity?>

    @Query("DELETE FROM profile_avatar")
    suspend fun deleteAll()
}
