package com.hxxp.sable.domain.cycle

import com.hxxp.sable.data.db.entity.PeriodEntity

/**
 * Where TODAY sits relative to the covering period.
 *
 * This is a THREE-state fact, not two booleans, because a logged period carries two different truths
 * about today that coincide on every day but one:
 *   • the RECORD  — "today was a logged bleeding day" (start ≤ today ≤ end). This is what the calendar
 *     paints and what `bleeding_duration = end − start + 1` counts, and it is why [PeriodEntity.endDate]
 *     is INCLUSIVE (CLAUDE.md §B.7 DURATION / guardrail #6).
 *   • the LIVE STATE — "bleeding is still in progress". This is the only fact present-tense copy
 *     ("you are on your period") is allowed to assert.
 *
 * They diverge on exactly one day: the logged last day. [ENDED_TODAY] is that day. Modelling it as an
 * enum rather than a pair of booleans is deliberate — a consumer that branched on the record while
 * meaning the live state is precisely how the Cycle graphic came to keep announcing an ended period as
 * ongoing. Naming the third state forces each consumer to say which of the two facts it means, and any
 * consumer written as an exhaustive `when (bleedingToday)` (as `PeriodAction` is) additionally stops
 * compiling if a state is ever added. Consumers that compare the enum inside an `if` get the naming
 * benefit but not the exhaustiveness check.
 */
enum class BleedingToday {
    /** Today is not inside any logged period. */
    NONE,

    /** Today is a bleeding day and bleeding has NOT been closed out (no end yet, or the end is later). */
    IN_PROGRESS,

    /** Today is the logged LAST day of bleeding — a bleeding day, but the period is closed. */
    ENDED_TODAY,
}

/**
 * The glanceable "what's happening now" state for the Home screen (UX-UI-GUIDE.md §5), derived
 * purely from logged periods + a reference "today". No prediction is involved here — prediction is
 * Phase 3 and is deliberately NOT surfaced yet (honesty rule §B.3: we do not fabricate a range
 * before the real engine exists).
 *
 * @property hasAnyData              false on first run (no periods logged) → Home shows the empty state.
 * @property cycleDay                1-based day of the CURRENT cycle = today − currentAnchorStart + 1,
 *                                   where currentAnchorStart is the latest period start on-or-before
 *                                   today. null if there is no period starting on-or-before today.
 * @property bleedingToday           the single source of truth for today's bleeding state (see above).
 * @property currentPeriodId         the id of the covering period when today is a bleeding day, else null.
 * @property currentAnchorStartEpochDay the start of the current cycle (for display), or null.
 */
data class CurrentStatus(
    val hasAnyData: Boolean,
    val cycleDay: Int?,
    val bleedingToday: BleedingToday,
    val currentPeriodId: Long?,
    val currentAnchorStartEpochDay: Long?,
) {
    /**
     * RECORD: today is a logged bleeding day. Drives the calendar tint and the MENSTRUAL phase — both
     * of which are about the day itself, not about whether bleeding has finished. Deliberately TRUE on
     * [BleedingToday.ENDED_TODAY]: she did bleed today.
     */
    val todayIsBleedingDay: Boolean get() = bleedingToday != BleedingToday.NONE

    /**
     * LIVE: bleeding is still in progress — the ONLY fact present-tense copy may assert.
     *
     * DELIBERATELY RETAINED WITH NO PRODUCTION CALLER. Consumers branch on [bleedingToday] directly so
     * every state must be considered; this accessor exists to give the live-state half of the
     * record/live distinction a name, so the contrast with [todayIsBleedingDay] is legible at the point
     * the two are documented — that conflation is what caused the defect. `CycleStatusTest` asserts both
     * on the closing day to pin that they can never coincide there.
     */
    val bleedingInProgress: Boolean get() = bleedingToday == BleedingToday.IN_PROGRESS
}

/**
 * Pure, deterministic Home-status derivation. Kept out of the ViewModel so it is fully unit-testable
 * (no Android, no clock). All inputs are explicit epoch-days.
 */
object CycleStatus {

    fun compute(periods: List<PeriodEntity>, todayEpochDay: Long): CurrentStatus {
        if (periods.isEmpty()) {
            return CurrentStatus(
                hasAnyData = false,
                cycleDay = null,
                bleedingToday = BleedingToday.NONE,
                currentPeriodId = null,
                currentAnchorStartEpochDay = null,
            )
        }

        // Current-cycle anchor = the most recent period that has already started (start ≤ today).
        // Future-dated starts (start > today) do not anchor the *current* cycle day.
        val anchor = periods
            .filter { it.startDate <= todayEpochDay }
            .maxByOrNull { it.startDate }

        val cycleDay = anchor?.let { (todayEpochDay - it.startDate + 1).toInt() }

        // Today is a bleeding day if it falls inside some period's EFFECTIVE coverage. That is not
        // simply [start, end]: an un-ended period is bounded by the next period's start and by a
        // staleness cap, because nothing in the app reminds the user to close one and an open row
        // would otherwise assert "still bleeding" indefinitely
        // (see CycleCalculations.coverageEndEpochDay).
        //
        // Pick the LATEST-starting covering period, so that when several cover today the one Home acts
        // on ("ended today"/"reopen") is the most recent — the same rule the cycle-day `anchor` uses.
        val sortedStarts = periods.map { it.startDate }.sorted()
        fun nextStartAfter(start: Long): Long? = sortedStarts.firstOrNull { it > start }

        val covering = periods
            .filter { p ->
                val end = CycleCalculations.coverageEndEpochDay(
                    startEpochDay = p.startDate,
                    endEpochDay = p.endDate,
                    nextPeriodStartEpochDay = nextStartAfter(p.startDate),
                    todayEpochDay = todayEpochDay,
                )
                p.startDate <= todayEpochDay && end != null && todayEpochDay <= end
            }
            .maxByOrNull { it.startDate }

        // ENDED_TODAY is keyed on `end == today`, NOT on "has an end date". A stored end can sit in the
        // FUTURE relative to today — reachable without any import, because "today" is the device's local
        // calendar day (TimeProvider) and travelling west across the date line, or correcting a fast
        // clock, moves it BACKWARDS past an end already written. Keying on `endDate != null` would then
        // announce "ended today" every day until the end date came round, so it is keyed on equality and
        // a still-future end correctly reads as bleeding still in progress.
        val bleedingToday = when {
            covering == null -> BleedingToday.NONE
            covering.endDate == todayEpochDay -> BleedingToday.ENDED_TODAY
            else -> BleedingToday.IN_PROGRESS
        }

        return CurrentStatus(
            hasAnyData = true,
            cycleDay = cycleDay,
            bleedingToday = bleedingToday,
            currentPeriodId = covering?.id,
            currentAnchorStartEpochDay = anchor?.startDate,
        )
    }
}
