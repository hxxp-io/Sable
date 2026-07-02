package com.hxxp.sable.data.db.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.hxxp.sable.data.db.entity.PeriodEntity
import kotlinx.coroutines.flow.Flow

/**
 * Data access for menstrual periods (the cycle anchor).
 *
 * Reads that the UI observes return [Flow] (reactive). Writes are `suspend` (called off the main
 * thread via a coroutine dispatcher in the repository layer). Dates are epoch-days.
 *
 * NOTE: [OnConflictStrategy.ABORT] on insert (Room's default) surfaces a unique-constraint
 * violation on duplicate start_date rather than silently replacing — the repository decides how to
 * reconcile (update vs reject). We deliberately do NOT use REPLACE here, which would delete-then-
 * reinsert and could cascade unexpectedly.
 */
@Dao
interface PeriodDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(period: PeriodEntity): Long

    /**
     * Bulk insert PRESERVING row ids — used only by encrypted-backup restore, inside a single
     * [androidx.room.withTransaction] that has already wiped the table (so no conflicts arise). Row
     * ids are kept so cross-table references (e.g. symptom logs → definitions) survive a restore.
     */
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAll(periods: List<PeriodEntity>)

    @Update
    suspend fun update(period: PeriodEntity)

    @Delete
    suspend fun delete(period: PeriodEntity)

    @Query("SELECT * FROM periods ORDER BY start_date ASC")
    fun observeAllOrderedByStart(): Flow<List<PeriodEntity>>

    @Query("SELECT * FROM periods ORDER BY start_date ASC")
    suspend fun getAllOrderedByStart(): List<PeriodEntity>

    @Query("SELECT * FROM periods WHERE id = :id")
    suspend fun getById(id: Long): PeriodEntity?

    /** Most recent period by start date (the current/last cycle anchor), or null if none logged. */
    @Query("SELECT * FROM periods ORDER BY start_date DESC LIMIT 1")
    suspend fun getMostRecent(): PeriodEntity?

    @Query("SELECT * FROM periods ORDER BY start_date DESC LIMIT 1")
    fun observeMostRecent(): Flow<PeriodEntity?>

    /** Periods whose start falls within [fromEpochDay]..[toEpochDay] inclusive (for calendar view). */
    @Query(
        "SELECT * FROM periods WHERE start_date BETWEEN :fromEpochDay AND :toEpochDay " +
            "ORDER BY start_date ASC",
    )
    suspend fun getStartingBetween(fromEpochDay: Long, toEpochDay: Long): List<PeriodEntity>

    @Query("SELECT COUNT(*) FROM periods")
    suspend fun count(): Int

    /** True-delete support (CLAUDE.md §B.4): wipe all period rows. */
    @Query("DELETE FROM periods")
    suspend fun deleteAll()
}
