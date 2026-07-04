package com.hxxp.sable.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.hxxp.sable.data.db.entity.SleepSessionEntity
import kotlinx.coroutines.flow.Flow

/** Data access for sleep sessions (read-only ingest from Health Connect). Deduped by hc_record_id. */
@Dao
interface SleepDao {

    /** Ingest insert: IGNORE so re-importing a session with the same hc_record_id is a harmless no-op. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(session: SleepSessionEntity): Long

    /** Bulk insert preserving row ids (backup restore, inside a wiped transaction; ABORT is fail-safe). */
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAll(sessions: List<SleepSessionEntity>)

    @Query("SELECT * FROM sleep_sessions WHERE hc_record_id = :hcRecordId LIMIT 1")
    suspend fun getByHcRecordId(hcRecordId: String): SleepSessionEntity?

    @Query("SELECT * FROM sleep_sessions ORDER BY start_at ASC")
    fun observeAll(): Flow<List<SleepSessionEntity>>

    @Query(
        "SELECT * FROM sleep_sessions WHERE start_at BETWEEN :fromEpochSecond AND :toEpochSecond " +
            "ORDER BY start_at ASC",
    )
    suspend fun getBetween(fromEpochSecond: Long, toEpochSecond: Long): List<SleepSessionEntity>

    /** One-shot read of every sleep session (backup export). */
    @Query("SELECT * FROM sleep_sessions ORDER BY start_at ASC")
    suspend fun getAll(): List<SleepSessionEntity>

    /** Opt-out purge: remove only rows from a given [DataSource]. */
    @Query("DELETE FROM sleep_sessions WHERE source_code = :sourceCode")
    suspend fun deleteBySource(sourceCode: Int)

    @Query("DELETE FROM sleep_sessions")
    suspend fun deleteAll()
}
