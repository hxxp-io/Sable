package com.hxxp.sable.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.hxxp.sable.data.db.entity.ContraceptionUseEntity
import kotlinx.coroutines.flow.Flow

/** Data access for birth control history. SQLite sorts a null start_date first, which is what it means. */
@Dao
interface ContraceptionDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(use: ContraceptionUseEntity): Long

    /** Bulk insert preserving row ids (backup restore, inside a wiped transaction). */
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAll(uses: List<ContraceptionUseEntity>)

    @Update
    suspend fun update(use: ContraceptionUseEntity)

    @Query("DELETE FROM contraception_uses WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT * FROM contraception_uses ORDER BY start_date ASC, id ASC")
    fun observeAll(): Flow<List<ContraceptionUseEntity>>

    @Query("SELECT * FROM contraception_uses ORDER BY start_date ASC, id ASC")
    suspend fun getAll(): List<ContraceptionUseEntity>

    @Query("DELETE FROM contraception_uses")
    suspend fun deleteAll()
}
