package com.hxxp.sable.domain.cycle

import com.hxxp.sable.data.clinical.ClinicalConstants
import com.hxxp.sable.data.db.entity.PeriodEntity
import com.hxxp.sable.domain.contraception.ContraceptionTimeline
import kotlin.math.roundToInt

/** One completed cycle: a period start whose NEXT start is known, so its length is defined (FREQUENCY). */
data class CycleLengthPoint(
    val index: Int, // 1-based chronological index (for chart labels / the data-table alternative)
    val startEpochDay: Long,
    val lengthDays: Int, // start-to-next-start
    /** False when it was shaped by birth control in a way today's cycle isn't: charted, but in no statistic. */
    val counts: Boolean = true,
)

/** One period whose bleeding duration is known (its end date was logged) — the DURATION axis. */
data class PeriodDurationPoint(
    val index: Int,
    val startEpochDay: Long,
    val durationDays: Int, // inclusive: end − start + 1
    val counts: Boolean = true, // see [CycleLengthPoint.counts]
)

/**
 * The user's own cycle history + rolling stats, derived PURELY from logged periods — three of the four
 * FIGO "menstrual vital signs": FREQUENCY (cycle length), REGULARITY (variation), DURATION. The fourth,
 * VOLUME/flow, is layered on by the flow-trend feature (it needs the flow log, not just period dates).
 *
 * No clock, no DB, no Android — every input is explicit, so this is fully unit-testable, offline, and
 * timezone-safe (epoch-day arithmetic). It is the SINGLE SOURCE the Insights charts, data tables, spoken
 * a11y summaries, and (later) the non-diagnostic flags all draw from, so the drawn and spoken versions
 * can never drift (INSIGHTS-PLAN.md Phase 0.1 / §1 accessible-chart stack).
 *
 * Null summary fields mean "not enough data yet" and drive the honest data-sufficiency gating (R2 /
 * "still learning" empty states). Central values are the MEDIAN — robust to a single odd cycle
 * (honest-over-impressive, §B.3) — with the min–max range shown for spread. Regularity uses the
 * age-banded FIGO threshold. This is a RETROSPECTIVE summary over all logged history; forward prediction
 * (recency-windowed) is the prediction engine's job, deliberately kept separate.
 */
data class CycleHistory(
    // Chronological series for the trend charts + their data-table alternatives:
    val cycleLengths: List<CycleLengthPoint>,
    val periodDurations: List<PeriodDurationPoint>,
    // The current, still-open cycle (most recent start; its length isn't known until the next period):
    val ongoingCycleStartEpochDay: Long?,
    val ongoingCycleDay: Int?, // today − ongoingStart + 1 (≥1); null if no started period
    // FREQUENCY summary (needs ≥1 completed cycle):
    val typicalCycleLengthDays: Int?, // median, rounded
    val cycleLengthMinDays: Int?,
    val cycleLengthMaxDays: Int?,
    // REGULARITY (needs ≥2 completed cycles):
    // Judged over the FIGO reference window with probable un-logged skips excluded, so it agrees
    // with CycleFlagEngine. The CHARTS above intentionally keep every logged cycle.
    val cycleLengthVariationDays: Int?, // max − min over the regularity window
    val isRegular: Boolean?, // vs the age-banded threshold; null until enough data
    val regularityThresholdDays: Int, // the threshold used, exposed so the UI can explain the "why"
    // DURATION summary (needs ≥1 period with an end date):
    val typicalBleedingDurationDays: Int?, // median
    val bleedingDurationMinDays: Int?,
    val bleedingDurationMaxDays: Int?,
    // Counts for data-sufficiency gating:
    val periodCount: Int,
    val completedCycleCount: Int, // only cycles that count (see [CycleLengthPoint.counts])
    val durationSampleCount: Int,
) {
    /** False on first run (no periods) → Insights shows the first-run privacy welcome / empty state. */
    val hasAnyData: Boolean get() = periodCount > 0

    /** True when birth control keeps some charted cycles out of the summary, which the screen then says. */
    val someLeftOut: Boolean get() = cycleLengths.any { !it.counts } || periodDurations.any { !it.counts }
}

/**
 * Pure, deterministic cycle-history aggregation. Reuses the tested clinical helpers in
 * [CycleCalculations] (variation, regularity, bleeding duration) so the FIGO thresholds live in exactly
 * one place (guardrail #8 — no magic numbers).
 */
object CycleHistoryCalculator {

    /**
     * @param regularityWindowStartEpochDay first day of the FIGO reference window used for the
     *   REGULARITY verdict only. Null keeps the legacy all-history behaviour (used by tests and by
     *   callers that have no calendar context); production passes the ~6-month AUB window start.
     * @param timeline which cycles match the user's birth control now; the rest are only charted.
     */
    fun compute(
        periods: List<PeriodEntity>,
        todayEpochDay: Long,
        ageYears: Int?,
        regularityWindowStartEpochDay: Long? = null,
        timeline: ContraceptionTimeline = ContraceptionTimeline.EMPTY,
    ): CycleHistory {
        val sorted = periods.sortedBy { it.startDate }
        val threshold = ClinicalConstants.regularityVariationMaxDays(ageYears)

        // Completed cycles: each consecutive pair of starts (the earlier start owns the cycle length).
        val cyclePoints = buildList {
            for (i in 0 until sorted.size - 1) {
                add(
                    CycleLengthPoint(
                        index = i + 1,
                        startEpochDay = sorted[i].startDate,
                        lengthDays = (sorted[i + 1].startDate - sorted[i].startDate).toInt(),
                        counts = timeline.cycleCounts(sorted[i].startDate, sorted[i + 1].startDate),
                    ),
                )
            }
        }
        val counted = cyclePoints.filter { it.counts }
        val lengths = counted.map { it.lengthDays }

        // Durations: every period whose end date was logged (independent of cycle completion).
        val durationPoints = buildList {
            var idx = 0
            for (p in sorted) {
                val d = CycleCalculations.bleedingDurationDays(p.startDate, p.endDate)
                if (d != null) {
                    add(PeriodDurationPoint(++idx, p.startDate, d, counts = timeline.periodCounts(p.startDate)))
                }
            }
        }
        val durations = durationPoints.filter { it.counts }.map { it.durationDays }

        // Ongoing cycle = the most recent start (no next start yet). Cycle day only if it has begun.
        val ongoingStart = sorted.lastOrNull()?.startDate
        val ongoingDay = ongoingStart?.takeIf { it <= todayEpochDay }?.let { (todayEpochDay - it + 1).toInt() }

        // REGULARITY is judged on a DIFFERENT set from the charts, and deliberately so.
        //
        // It used to be max-min over ALL logged history with no skip guard, which made it wrong in two
        // compounding ways. max-min is monotone non-decreasing, so the verdict could only ever get
        // worse as a user logged more - one unusual cycle years ago marked her irregular forever. And a
        // single un-logged period (two 28-day cycles recorded as one 56-day one) is absence of data,
        // not evidence of variability, yet it moved the spread by 28 days.
        //
        // The flag engine on the SAME screen already windows and skip-guards, so the summary line and
        // the clinician flag could state opposite things about the same cycles. Both now apply the FIGO
        // reference window and CycleCalculations.isLikelyUnloggedSkip.
        //
        // The CHARTS keep every point: they are a descriptive record of what she logged, and silently
        // hiding cycles from a chart would be its own dishonesty. Only the VERDICT is windowed.
        val regularityLengths = counted
            .filter { regularityWindowStartEpochDay == null || it.startEpochDay >= regularityWindowStartEpochDay }
            .map { it.lengthDays }
            .let { inWindow ->
                val windowMedian = inWindow.medianOrNull()?.toDouble()
                if (windowMedian == null) {
                    inWindow
                } else {
                    inWindow.filterNot { CycleCalculations.isLikelyUnloggedSkip(it, windowMedian) }
                }
            }
        val variation = CycleCalculations.cycleLengthVariationDays(regularityLengths) // null if < 2

        return CycleHistory(
            cycleLengths = cyclePoints,
            periodDurations = durationPoints,
            ongoingCycleStartEpochDay = ongoingStart,
            ongoingCycleDay = ongoingDay,
            typicalCycleLengthDays = lengths.medianOrNull(),
            cycleLengthMinDays = lengths.minOrNull(),
            cycleLengthMaxDays = lengths.maxOrNull(),
            cycleLengthVariationDays = variation,
            isRegular = variation?.let { CycleCalculations.isRegular(it, ageYears) },
            regularityThresholdDays = threshold,
            typicalBleedingDurationDays = durations.medianOrNull(),
            bleedingDurationMinDays = durations.minOrNull(),
            bleedingDurationMaxDays = durations.maxOrNull(),
            periodCount = sorted.size,
            completedCycleCount = counted.size,
            durationSampleCount = durations.size,
        )
    }

    /** Median rounded to the nearest whole day, or null for an empty list. */
    internal fun List<Int>.medianOrNull(): Int? {
        if (isEmpty()) return null
        val s = sorted()
        val mid = s.size / 2
        return if (s.size % 2 == 1) s[mid] else ((s[mid - 1] + s[mid]) / 2.0).roundToInt()
    }
}
