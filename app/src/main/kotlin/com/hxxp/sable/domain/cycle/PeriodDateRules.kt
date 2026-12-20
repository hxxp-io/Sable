package com.hxxp.sable.domain.cycle

import com.hxxp.sable.data.db.entity.PeriodEntity

/**
 * The ONE definition of which start/end dates a period may have — shared by the repository (which
 * enforces it) and the calendar's edit dialog (which uses [boundsFor] to grey out impossible days), so
 * the screen can never offer a date the data layer would then refuse.
 *
 * Why editing needs rules at all: every derived value in Sable — cycle lengths, the prediction, the
 * cycle-day/phase, the fertile window, the FIGO flags, the heavy-flow screen, the doctor summary — is
 * recomputed from the `periods` table whenever it changes (nothing derived is stored; see
 * [PeriodEntity]). That is what makes an edit "recalculate everything after it" automatically. It also
 * means a bad edit silently corrupts all of them, so the edit itself must keep the timeline coherent:
 *
 *  • no date in the future — the future is never a logged fact;
 *  • the end is never before the start;
 *  • periods never overlap, and never swap order — the start must stay after the previous period's
 *    covered days and before the next period's start (an edit that crossed a neighbour would really be a
 *    delete-and-recreate, and almost always a mis-tap);
 *  • only the most recent period may be left without an end ("still going") — an older open period
 *    would sit there being bounded by guesswork instead of the user's own dates.
 *
 * A date the user did NOT change is always accepted as it stands. Rows logged before these rules
 * existed (or imported from an older backup) can already overlap a neighbour, or carry an end that a
 * clock change put in the future; refusing every edit to such a period until the unrelated date is
 * also fixed would leave the user unable to correct anything. Each edit is judged only on what it moves.
 *
 * Pure and clock-free: today is passed in. No clinical thresholds are applied here — a long bleed is
 * real data for the FIGO "prolonged" flag to judge, not something an edit form should forbid.
 */
object PeriodDateRules {

    /** The range of days the edit dialog should offer for one period. */
    data class Bounds(
        /** Earliest allowed start: the day after the previous period's covered days (null = no limit). */
        val earliestStartEpochDay: Long?,
        /** Latest allowed start or end: today, or the day before the next period starts. */
        val latestDayEpochDay: Long,
        /** True only for the most recent period, which may be left with no end ("still going"). */
        val mayBeOngoing: Boolean,
        /** The next period's start, if any (for the "runs into your next period" message). */
        val nextStartEpochDay: Long?,
    )

    /** Why a proposed edit was refused, or [OK]. */
    enum class Verdict { OK, IN_FUTURE, END_BEFORE_START, OVERLAPS_PREVIOUS, OVERLAPS_NEXT, MUST_HAVE_END }

    fun boundsFor(period: PeriodEntity, allPeriods: List<PeriodEntity>, todayEpochDay: Long): Bounds {
        val others = allPeriods.filter { it.id != period.id }
        // Neighbours by the period's CURRENT position: an edit may move it, but never past them.
        val prev = others.filter { it.startDate < period.startDate }.maxByOrNull { it.startDate }
        val next = others.filter { it.startDate > period.startDate }.minByOrNull { it.startDate }

        val earliestStart = prev?.let { p ->
            // The previous period covers up to its own recorded end; if it was never ended, up to the
            // same stale bound the calendar paints (CycleCalculations.coverageEndEpochDay). Its "next"
            // is OUR next, because this period's own start is the thing being moved.
            val covered = CycleCalculations.coverageEndEpochDay(
                startEpochDay = p.startDate,
                endEpochDay = p.endDate,
                nextPeriodStartEpochDay = next?.startDate,
                todayEpochDay = todayEpochDay,
            ) ?: p.startDate
            maxOf(covered, p.startDate) + 1
        }
        val latestDay = minOf(todayEpochDay, next?.startDate?.minus(1) ?: todayEpochDay)
        return Bounds(
            earliestStartEpochDay = earliestStart,
            latestDayEpochDay = latestDay,
            mayBeOngoing = next == null,
            nextStartEpochDay = next?.startDate,
        )
    }

    fun validate(
        period: PeriodEntity,
        newStartEpochDay: Long,
        newEndEpochDay: Long?,
        allPeriods: List<PeriodEntity>,
        todayEpochDay: Long,
    ): Verdict {
        val startMoved = newStartEpochDay != period.startDate
        val endMoved = newEndEpochDay != period.endDate
        if ((startMoved && newStartEpochDay > todayEpochDay) ||
            (endMoved && newEndEpochDay != null && newEndEpochDay > todayEpochDay)
        ) {
            return Verdict.IN_FUTURE
        }
        if (newEndEpochDay != null && newEndEpochDay < newStartEpochDay) return Verdict.END_BEFORE_START
        val bounds = boundsFor(period, allPeriods, todayEpochDay)
        if (startMoved && bounds.earliestStartEpochDay != null && newStartEpochDay < bounds.earliestStartEpochDay) {
            return Verdict.OVERLAPS_PREVIOUS
        }
        if ((startMoved && newStartEpochDay > bounds.latestDayEpochDay) ||
            (endMoved && newEndEpochDay != null && newEndEpochDay > bounds.latestDayEpochDay)
        ) {
            return Verdict.OVERLAPS_NEXT // today is the other bound, and IN_FUTURE already caught that
        }
        if (endMoved && newEndEpochDay == null && !bounds.mayBeOngoing) return Verdict.MUST_HAVE_END
        return Verdict.OK
    }

    /**
     * Can the day picker offer [epochDay]? Inside [earliest]..[latest] (null earliest = no lower
     * limit), or exactly [current] — the date as it stands, which stays pickable even when older data
     * puts it outside today's rules (see the class note on unchanged dates).
     */
    fun isPickable(epochDay: Long, earliest: Long?, latest: Long, current: Long?): Boolean =
        epochDay == current || (epochDay <= latest && (earliest == null || epochDay >= earliest))

    /**
     * The days [period] covers now but will no longer cover once its dates become
     * [newStartEpochDay]..[newEndEpochDay] — the days an edit gives up. Flow logged on them is cleared
     * with the edit (CycleRepository.updatePeriodDates), so a day the user has just said was NOT part of
     * the period stops showing bleeding.
     *
     * At most two runs of days: the head given up by a later start, and the tail given up by an earlier
     * END THE USER CHOSE. Nothing else counts as given up:
     *  • Left "still going" (no end), the tail is never given up. An open period is painted only to a
     *    stale bound tied to its start (CycleCalculations.coverageEndEpochDay), so moving its start
     *    EARLIER pulls that painted tail in - but the user widened the period, she did not say those
     *    days stopped. This is also why "Move period start to this day" (which only ever moves a start
     *    earlier, with no dialog) can never delete anything.
     *  • Days the previous period takes over: moving a start later can extend an un-ended previous
     *    period's covered days (bounded by this one's start); those are still painted as a period.
     */
    fun vacatedDays(
        period: PeriodEntity,
        newStartEpochDay: Long,
        newEndEpochDay: Long?,
        allPeriods: List<PeriodEntity>,
        todayEpochDay: Long,
    ): List<LongRange> {
        val others = allPeriods.filter { it.id != period.id }
        val prev = others.filter { it.startDate < period.startDate }.maxByOrNull { it.startDate }
        val next = others.filter { it.startDate > period.startDate }.minByOrNull { it.startDate }
        return vacatedDays(
            oldStartEpochDay = period.startDate,
            oldEndEpochDay = period.endDate,
            newStartEpochDay = newStartEpochDay,
            newEndEpochDay = newEndEpochDay,
            previousStartEpochDay = prev?.startDate,
            previousEndEpochDay = prev?.endDate,
            nextStartEpochDay = next?.startDate,
            todayEpochDay = todayEpochDay,
        )
    }

    /**
     * [vacatedDays] from the neighbours' dates alone, for the edit dialog (which holds those, not the
     * whole period list). Only the previous period matters: every earlier period is bounded by a start
     * the edit doesn't move, and the next period's coverage doesn't depend on this one.
     */
    fun vacatedDays(
        oldStartEpochDay: Long,
        oldEndEpochDay: Long?,
        newStartEpochDay: Long,
        newEndEpochDay: Long?,
        previousStartEpochDay: Long?,
        previousEndEpochDay: Long?,
        nextStartEpochDay: Long?,
        todayEpochDay: Long,
    ): List<LongRange> {
        val oldCoverageEnd = CycleCalculations.coverageEndEpochDay(
            oldStartEpochDay, oldEndEpochDay, nextStartEpochDay, todayEpochDay,
        ) ?: return emptyList()
        val stillCovered = listOfNotNull(
            CycleCalculations.coverageEndEpochDay(newStartEpochDay, newEndEpochDay, nextStartEpochDay, todayEpochDay)
                ?.let { newStartEpochDay..it },
            // No end chosen: the user gave up no tail (see above), only a head if the start moved later.
            if (newEndEpochDay == null) newStartEpochDay..oldCoverageEnd else null,
            previousStartEpochDay?.let { prevStart ->
                // The previous period, re-bounded by THIS period's NEW start.
                CycleCalculations.coverageEndEpochDay(prevStart, previousEndEpochDay, newStartEpochDay, todayEpochDay)
                    ?.let { prevStart..it }
            },
        )
        var remaining = listOf(oldStartEpochDay..oldCoverageEnd)
        for (covered in stillCovered) remaining = remaining.flatMap { it.without(covered) }
        return remaining
    }

    /** This range with [other] taken out: zero, one or two ranges. */
    private fun LongRange.without(other: LongRange): List<LongRange> {
        if (other.isEmpty() || other.last < first || other.first > last) return listOf(this)
        return listOfNotNull(
            (first until other.first).takeUnless { it.isEmpty() },
            (other.last + 1..last).takeUnless { it.isEmpty() },
        )
    }

    /**
     * The period whose covered days include [epochDay], if any — using the same coverage the calendar
     * paints, so "this day is part of a period" means the same thing everywhere.
     *
     * Used to stop a NEW period being started inside an existing one: that would split one bleed into a
     * fake 2–5-day "cycle", which drags the averages, the prediction and the FIGO frequency flag.
     */
    fun periodCovering(epochDay: Long, periods: List<PeriodEntity>, todayEpochDay: Long): PeriodEntity? {
        val sorted = periods.sortedBy { it.startDate }
        return sorted.withIndex().firstOrNull { (i, p) ->
            val end = CycleCalculations.coverageEndEpochDay(
                startEpochDay = p.startDate,
                endEpochDay = p.endDate,
                nextPeriodStartEpochDay = sorted.getOrNull(i + 1)?.startDate,
                todayEpochDay = todayEpochDay,
            )
            end != null && epochDay in p.startDate..end
        }?.value
    }
}
