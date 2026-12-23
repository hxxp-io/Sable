package com.hxxp.sable.data.repository

import com.hxxp.sable.data.db.entity.FlowLogEntity
import com.hxxp.sable.data.db.entity.PeriodEntity
import com.hxxp.sable.domain.cycle.PeriodDateRules
import kotlinx.coroutines.flow.Flow

/**
 * The single gateway the UI/ViewModel layer uses to read and mutate cycle data. It wraps the Room
 * DAOs, moves all DB work onto an IO dispatcher, and centralises the small amount of RECONCILE logic
 * (e.g. what "log a period start" means when one already exists that day) so the UI never touches raw
 * DAO conflict semantics.
 *
 * PRIVACY/SECURITY: this only ever talks to the SQLCipher-encrypted [com.hxxp.sable.data.db.SableDatabase];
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
     *
     * Refused if the day is already part of an existing period
     * ([PeriodDateRules.periodCovering]): starting a second period inside
     * one bleed would create a fake 2–5-day "cycle" that skews every average, prediction and flag.
     */
    suspend fun logPeriodStart(startEpochDay: Long): LogPeriodResult

    /**
     * Change a period's start and/or end date (null end = still going, allowed only for the most
     * recent period). Validated by [PeriodDateRules.validate]; nothing is
     * written unless the edit is valid.
     *
     * Everything derived from periods — cycle lengths, predictions, phase, flags, the heavy-flow
     * screen, the doctor summary — is recomputed from the observed table, so a successful edit
     * updates all of them with no further work.
     *
     * Flow logged on days the period gives up ([PeriodDateRules.vacatedDays]) is DELETED in the same
     * transaction - the user's explicit decision (2026-12-20): narrowing a period's dates says those
     * days were not bleeding days, and leaving their flow behind kept a flow dot on the calendar and
     * pushed a phantom bleed into the previous cycle's flow trend (FlowHistoryCalculator buckets
     * start-to-start). The edit dialog says how many days will be cleared before the user saves. The
     * calendar's "Move period start to this day" also calls this, with no dialog - safe because it only
     * moves a start earlier, which never gives up a day (see vacatedDays). Only
     * `flow_logs` rows are cleared: flow colour/texture notes (tracker rows) are optional appearance
     * vocabulary that feeds no calculation and may exist without any period, so they are left alone.
     * Flow logged on days that were never part of the period (e.g. spotting between periods) is never
     * touched.
     */
    suspend fun updatePeriodDates(periodId: Long, startEpochDay: Long, endEpochDay: Long?): UpdatePeriodResult

    /**
     * Set the last bleeding day of the given period.
     *
     * Rejected if [endEpochDay] precedes the period's start, or if it falls on/after the NEXT logged
     * period's start — a bleed cannot still be running when the following one has already begun.
     *
     * Like [updatePeriodDates], flow logged on days the period gives up is deleted in the same
     * transaction (the user's decision, 2026-12-20): ending an open period before the last day the
     * calendar paints for it says those days were not bleeding days. The calendar's "Period ended this
     * day" asks first whenever that would remove flow. Home's "period ended today" never removes any:
     * a period is never painted past today.
     */
    suspend fun setPeriodEnd(periodId: Long, endEpochDay: Long): SetEndResult

    /** Re-open a period (clear its end date) — e.g. the user tapped "ended today" by mistake. */
    suspend fun clearPeriodEnd(periodId: Long)

    /** Remove the period whose start is [epochDay] (undo a mistaken start). No-op if none. */
    suspend fun removePeriodStartingOn(epochDay: Long)

    /**
     * Upsert the flow INTENSITY for a single day: updates the existing row (preserving its id/createdAt
     * — and any logged detail: re-tapping an intensity chip must never wipe clots/products) or inserts
     * a new one.
     */
    suspend fun setFlow(epochDay: Long, intensityCode: Int)

    /**
     * Set the optional PBAC-style DETAIL for a day that already has a flow log (progressive disclosure,
     * UX §3; enables the Phase-2.4 HMB/anemia screen). Nulls clear the corresponding field. No-op if no
     * flow log exists for the day — detail can't exist without an intensity (the UI enforces this too).
     */
    suspend fun setFlowDetail(
        epochDay: Long,
        clotSizeCode: Int?,
        productTypeCode: Int?,
        productCount: Int?,
        floodingCount: Int?,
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

    /** The day is already part of the period [id] that started on [startEpochDay]; nothing was changed. */
    data class InsideExistingPeriod(val id: Long, val startEpochDay: Long) : LogPeriodResult
}

/** Outcome of [CycleRepository.updatePeriodDates]. */
sealed interface UpdatePeriodResult {
    data object Updated : UpdatePeriodResult

    /** The period id was not found (e.g. deleted in another screen meanwhile). */
    data object NotFound : UpdatePeriodResult

    /** The edit broke a rule; nothing was written. */
    data class Rejected(val verdict: PeriodDateRules.Verdict) : UpdatePeriodResult
}

/** Outcome of [CycleRepository.setPeriodEnd]. */
sealed interface SetEndResult {
    data object Updated : SetEndResult

    /** The period id was not found. */
    data object NotFound : SetEndResult

    /** [endEpochDay] was before the period's start — refused (would be a negative duration). */
    data object EndBeforeStart : SetEndResult

    /**
     * [endEpochDay] fell on or after the NEXT logged period's start — refused.
     *
     * Without this bound, a period the user forgot to close could be closed months later: tapping
     * "End period here" on any day resolved to the oldest open row regardless of what had been logged
     * since, producing e.g. a 39-day "bleed" that then entered the duration trend chart, the typical-
     * duration median, and the prolonged-bleeding clinician flag as if it were real.
     */
    data object EndAfterNextPeriod : SetEndResult
}
