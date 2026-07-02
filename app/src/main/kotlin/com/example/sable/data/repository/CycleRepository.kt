package com.example.sable.data.repository

import com.example.sable.data.db.entity.FlowLogEntity
import com.example.sable.data.db.entity.PeriodEntity
import kotlinx.coroutines.flow.Flow

/**
 * The single gateway the UI/ViewModel layer uses to read and mutate cycle data. It wraps the Room
 * DAOs, moves all DB work onto an IO dispatcher, and centralises the small amount of RECONCILE logic
 * (e.g. what "log a period start" means when one already exists that day) so the UI never touches raw
 * DAO conflict semantics.
 *
 * PRIVACY/SECURITY: this only ever talks to the SQLCipher-encrypted [com.example.sable.data.db.SableDatabase];
 * nothing is written to logs, files, or the network (Part D #1/#3, Part E).
 */
interface CycleRepository {

    // ── Reactive reads (observed by the UI) ─────────────────────────────────
    fun observePeriods(): Flow<List<PeriodEntity>>
    fun observeMostRecentPeriod(): Flow<PeriodEntity?>
    fun observeFlowLogs(): Flow<List<FlowLogEntity>>
    fun observeFlowForDate(epochDay: Long): Flow<FlowLogEntity?>

    // ── One-shot reads ──────────────────────────────────────────────────────
    suspend fun flowForDate(epochDay: Long): FlowLogEntity?
    suspend fun periodStartingOn(epochDay: Long): PeriodEntity?

    // ── Mutations ───────────────────────────────────────────────────────────

    /**
     * Record a period whose first bleeding day is [startEpochDay]. Idempotent w.r.t. the day: if a
     * period already starts that day it is NOT duplicated (the unique index on start_date would abort
     * an insert anyway — we detect it first and report it cleanly).
     */
    suspend fun logPeriodStart(startEpochDay: Long): LogPeriodResult

    /** Set the last bleeding day of the given period. Rejected if [endEpochDay] < the period's start. */
    suspend fun setPeriodEnd(periodId: Long, endEpochDay: Long): SetEndResult

    /** Re-open a period (clear its end date) — e.g. the user tapped "ended today" by mistake. */
    suspend fun clearPeriodEnd(periodId: Long)

    /** Remove the period whose start is [epochDay] (undo a mistaken start). No-op if none. */
    suspend fun removePeriodStartingOn(epochDay: Long)

    /**
     * Upsert the flow log for a single day: updates the existing row (preserving its id/createdAt) or
     * inserts a new one. Optional clot/product detail is progressive (UX §3) — pass null to omit.
     */
    suspend fun setFlow(
        epochDay: Long,
        intensityCode: Int,
        clotSizeCode: Int? = null,
        productTypeCode: Int? = null,
    )

    /** Remove the flow log for a day (undo). No-op if none. */
    suspend fun clearFlow(epochDay: Long)
}

/** Outcome of [CycleRepository.logPeriodStart]. */
sealed interface LogPeriodResult {
    /** A new period row was created with this id. */
    data class Inserted(val id: Long) : LogPeriodResult

    /** A period already started on that day (id given); nothing was changed. */
    data class AlreadyExists(val id: Long) : LogPeriodResult
}

/** Outcome of [CycleRepository.setPeriodEnd]. */
sealed interface SetEndResult {
    data object Updated : SetEndResult

    /** The period id was not found. */
    data object NotFound : SetEndResult

    /** [endEpochDay] was before the period's start — refused (would be a negative duration). */
    data object EndBeforeStart : SetEndResult
}
