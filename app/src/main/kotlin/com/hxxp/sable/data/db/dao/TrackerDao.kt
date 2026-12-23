package com.hxxp.sable.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.hxxp.sable.data.db.entity.TrackerLogEntity
import kotlinx.coroutines.flow.Flow

/**
 * Data access for the unified daily tracker ([TrackerLogEntity]). Selections toggle on/off; the
 * repository composes single-vs-multi-select semantics on top of these primitives. Dates are epoch-days.
 */
@Dao
interface TrackerDao {

    /** Toggle a selection ON. IGNORE (not ABORT): re-selecting an already-selected option is a harmless no-op. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(log: TrackerLogEntity): Long

    /** Toggle a specific selection OFF. */
    @Query("DELETE FROM tracker_logs WHERE log_date = :date AND category_code = :category AND option_code = :option")
    suspend fun deleteOption(date: Long, category: Int, option: Int)

    /** Clear all selections in a category for a day (used to enforce single-select). */
    @Query("DELETE FROM tracker_logs WHERE log_date = :date AND category_code = :category")
    suspend fun deleteCategoryForDate(date: Long, category: Int)

    @Query("SELECT * FROM tracker_logs WHERE log_date = :date ORDER BY category_code ASC, option_code ASC")
    fun observeForDate(date: Long): Flow<List<TrackerLogEntity>>

    @Query("SELECT * FROM tracker_logs WHERE log_date = :date")
    suspend fun getForDate(date: Long): List<TrackerLogEntity>

    @Query(
        "SELECT * FROM tracker_logs WHERE log_date BETWEEN :fromEpochDay AND :toEpochDay " +
            "ORDER BY log_date ASC",
    )
    suspend fun getBetween(fromEpochDay: Long, toEpochDay: Long): List<TrackerLogEntity>

    /** The days one option was logged on. */
    @Query("SELECT log_date FROM tracker_logs WHERE category_code = :category AND option_code = :option")
    fun observeDaysWith(category: Int, option: Int): Flow<List<Long>>

    /** Every tracker log, live: the calendar's day markers and the symptom patterns on Insights. */
    @Query("SELECT * FROM tracker_logs ORDER BY log_date ASC")
    fun observeAll(): Flow<List<TrackerLogEntity>>

    /** One-shot read of every tracker log (backup export). */
    @Query("SELECT * FROM tracker_logs ORDER BY log_date ASC")
    suspend fun getAll(): List<TrackerLogEntity>

    /** Bulk insert preserving ids (backup restore, inside a wiped transaction). */
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAll(logs: List<TrackerLogEntity>)

    /** True-delete support (CLAUDE.md §B.4). */
    @Query("DELETE FROM tracker_logs")
    suspend fun deleteAll()
}
