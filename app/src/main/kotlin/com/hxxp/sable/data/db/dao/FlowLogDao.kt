package com.hxxp.sable.data.db.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.hxxp.sable.data.db.entity.FlowLogEntity
import kotlinx.coroutines.flow.Flow

/** Data access for per-day flow/volume logs. Dates are epoch-days; one log per date. */
@Dao
interface FlowLogDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(flowLog: FlowLogEntity): Long

    /** Bulk insert preserving row ids (backup restore, inside a wiped transaction). */
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAll(flowLogs: List<FlowLogEntity>)

    @Update
    suspend fun update(flowLog: FlowLogEntity)

    @Delete
    suspend fun delete(flowLog: FlowLogEntity)

    @Query("SELECT * FROM flow_logs WHERE log_date = :epochDay LIMIT 1")
    suspend fun getForDate(epochDay: Long): FlowLogEntity?

    @Query("SELECT * FROM flow_logs WHERE log_date = :epochDay LIMIT 1")
    fun observeForDate(epochDay: Long): Flow<FlowLogEntity?>

    @Query(
        "SELECT * FROM flow_logs WHERE log_date BETWEEN :fromEpochDay AND :toEpochDay " +
            "ORDER BY log_date ASC",
    )
    suspend fun getBetween(fromEpochDay: Long, toEpochDay: Long): List<FlowLogEntity>

    @Query("SELECT * FROM flow_logs ORDER BY log_date ASC")
    fun observeAll(): Flow<List<FlowLogEntity>>

    /** One-shot read of every flow log (backup export). */
    @Query("SELECT * FROM flow_logs ORDER BY log_date ASC")
    suspend fun getAll(): List<FlowLogEntity>

    /**
     * Delete every flow log dated [fromEpochDay]..[toEpochDay] inclusive. Used when a period's dates are
     * edited and it no longer covers those days (see CycleRepository.updatePeriodDates). A range, not a
     * list of dates, so it can never hit SQLite's bound-variable limit however long the range is.
     */
    @Query("DELETE FROM flow_logs WHERE log_date BETWEEN :fromEpochDay AND :toEpochDay")
    suspend fun deleteBetween(fromEpochDay: Long, toEpochDay: Long): Int

    @Query("DELETE FROM flow_logs")
    suspend fun deleteAll()
}
