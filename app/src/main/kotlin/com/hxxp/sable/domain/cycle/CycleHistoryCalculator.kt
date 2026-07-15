package com.hxxp.sable.domain.cycle

import com.hxxp.sable.data.clinical.ClinicalConstants
import com.hxxp.sable.data.db.entity.PeriodEntity
import kotlin.math.roundToInt

/** One completed cycle: a period start whose NEXT start is known, so its length is defined (FREQUENCY). */
data class CycleLengthPoint(
    val index: Int, // 1-based chronological index (for chart labels / the data-table alternative)
    val startEpochDay: Long,
    val lengthDays: Int, // start-to-next-start
)

/** One period whose bleeding duration is known (its end date was logged) — the DURATION axis. */
data class PeriodDurationPoint(
    val index: Int,
    val startEpochDay: Long,
    val durationDays: Int, // inclusive: end − start + 1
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
    val cycleLengthVariationDays: Int?, // max − min
    val isRegular: Boolean?, // vs the age-banded threshold; null until enough data
    val regularityThresholdDays: Int, // the threshold used, exposed so the UI can explain the "why"
    // DURATION summary (needs ≥1 period with an end date):
    val typicalBleedingDurationDays: Int?, // median
    val bleedingDurationMinDays: Int?,
    val bleedingDurationMaxDays: Int?,
    // Counts for data-sufficiency gating:
    val periodCount: Int,
    val completedCycleCount: Int,
    val durationSampleCount: Int,
) {
    /** False on first run (no periods) → Insights shows the first-run privacy welcome / empty state. */
    val hasAnyData: Boolean get() = periodCount > 0
}

/**
 * Pure, deterministic cycle-history aggregation. Reuses the tested clinical helpers in
 * [CycleCalculations] (variation, regularity, bleeding duration) so the FIGO thresholds live in exactly
 * one place (guardrail #8 — no magic numbers).
 */
object CycleHistoryCalculator {

    fun compute(
        periods: List<PeriodEntity>,
        todayEpochDay: Long,
        ageYears: Int?,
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
                    ),
                )
            }
        }
        val lengths = cyclePoints.map { it.lengthDays }

        // Durations: every period whose end date was logged (independent of cycle completion).
        val durationPoints = buildList {
            var idx = 0
            for (p in sorted) {
                val d = CycleCalculations.bleedingDurationDays(p.startDate, p.endDate)
                if (d != null) add(PeriodDurationPoint(index = ++idx, startEpochDay = p.startDate, durationDays = d))
            }
        }
        val durations = durationPoints.map { it.durationDays }

        // Ongoing cycle = the most recent start (no next start yet). Cycle day only if it has begun.
        val ongoingStart = sorted.lastOrNull()?.startDate
        val ongoingDay = ongoingStart?.takeIf { it <= todayEpochDay }?.let { (todayEpochDay - it + 1).toInt() }

        val variation = CycleCalculations.cycleLengthVariationDays(lengths) // null if < 2 lengths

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
            completedCycleCount = cyclePoints.size,
            durationSampleCount = durationPoints.size,
        )
    }

    /** Median rounded to the nearest whole day, or null for an empty list. */
    private fun List<Int>.medianOrNull(): Int? {
        if (isEmpty()) return null
        val s = sorted()
        val mid = s.size / 2
        return if (s.size % 2 == 1) s[mid] else ((s[mid - 1] + s[mid]) / 2.0).roundToInt()
    }
}
