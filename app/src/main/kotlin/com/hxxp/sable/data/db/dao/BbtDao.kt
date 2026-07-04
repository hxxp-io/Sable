package com.hxxp.sable.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.hxxp.sable.data.db.entity.BbtLogEntity
import kotlinx.coroutines.flow.Flow

/** Data access for basal body-temperature logs. One canonical row per day (upserted); dates are epoch-days. */
@Dao
interface BbtDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(log: BbtLogEntity): Long

    /** Bulk insert preserving row ids (backup restore, inside a wiped transaction). */
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAll(logs: List<BbtLogEntity>)

    @Update
    suspend fun update(log: BbtLogEntity)

    @Query("SELECT * FROM bbt_logs WHERE log_date = :epochDay LIMIT 1")
    suspend fun getForDate(epochDay: Long): BbtLogEntity?

    /** Idempotency lookup for Health Connect re-import. */
    @Query("SELECT * FROM bbt_logs WHERE hc_record_id = :hcRecordId LIMIT 1")
    suspend fun getByHcRecordId(hcRecordId: String): BbtLogEntity?

    @Query("DELETE FROM bbt_logs WHERE log_date = :epochDay")
    suspend fun deleteForDate(epochDay: Long)

    @Query("SELECT * FROM bbt_logs ORDER BY log_date ASC")
    fun observeAll(): Flow<List<BbtLogEntity>>

    @Query(
        "SELECT * FROM bbt_logs WHERE log_date BETWEEN :fromEpochDay AND :toEpochDay ORDER BY log_date ASC",
    )
    suspend fun getBetween(fromEpochDay: Long, toEpochDay: Long): List<BbtLogEntity>

    /** One-shot read of every BBT log (backup export). */
    @Query("SELECT * FROM bbt_logs ORDER BY log_date ASC")
    suspend fun getAll(): List<BbtLogEntity>

    /** Opt-out purge: remove only rows from a given [DataSource] (e.g. HEALTH_CONNECT). */
    @Query("DELETE FROM bbt_logs WHERE source_code = :sourceCode")
    suspend fun deleteBySource(sourceCode: Int)

    @Query("DELETE FROM bbt_logs")
    suspend fun deleteAll()
}
