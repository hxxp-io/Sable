package com.hxxp.sable.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.hxxp.sable.data.db.entity.WeightLogEntity
import kotlinx.coroutines.flow.Flow

/** Data access for per-day weight logs. Dates are epoch-days; one measurement per date (upserted). */
@Dao
interface WeightDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(log: WeightLogEntity): Long

    /** Bulk insert preserving row ids (backup restore, inside a wiped transaction). */
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAll(logs: List<WeightLogEntity>)

    @Update
    suspend fun update(log: WeightLogEntity)

    @Query("SELECT * FROM weight_logs WHERE log_date = :epochDay LIMIT 1")
    suspend fun getForDate(epochDay: Long): WeightLogEntity?

    @Query("DELETE FROM weight_logs WHERE log_date = :epochDay")
    suspend fun deleteForDate(epochDay: Long)

    /** The most recent measurement, if any. */
    @Query("SELECT * FROM weight_logs ORDER BY log_date DESC LIMIT 1")
    suspend fun getLatest(): WeightLogEntity?

    @Query("SELECT * FROM weight_logs ORDER BY log_date ASC")
    fun observeAll(): Flow<List<WeightLogEntity>>

    @Query(
        "SELECT * FROM weight_logs WHERE log_date BETWEEN :fromEpochDay AND :toEpochDay " +
            "ORDER BY log_date ASC",
    )
    suspend fun getBetween(fromEpochDay: Long, toEpochDay: Long): List<WeightLogEntity>

    /** One-shot read of every weight log (backup export). */
    @Query("SELECT * FROM weight_logs ORDER BY log_date ASC")
    suspend fun getAll(): List<WeightLogEntity>

    @Query("DELETE FROM weight_logs")
    suspend fun deleteAll()
}
