package com.hxxp.sable.domain.cycle

import com.hxxp.sable.data.db.entity.FlowIntensity
import com.hxxp.sable.data.db.entity.FlowLogEntity
import com.hxxp.sable.data.db.entity.PeriodEntity
import com.hxxp.sable.domain.contraception.ContraceptionTimeline

/** One completed cycle's flow summary: the heaviest flow logged within that cycle window (VOLUME axis). */
data class FlowCyclePoint(
    val index: Int, // 1-based chronological index over cycles-with-flow (chart / data-table label)
    val startEpochDay: Long, // the cycle's period-start day (for the data-table "when")
    val peak: FlowIntensity, // the heaviest intensity logged in [start, nextStart)
)

/**
 * The user's own VOLUME vital sign — the fourth FIGO "menstrual vital sign", layered onto period dates
 * from the per-day flow log (the other three live in [CycleHistory]). PURE/deterministic: [compute] takes
 * every input explicitly (no clock, DB, or Android), so it is fully unit-testable, offline, and
 * timezone-safe (epoch-day arithmetic).
 *
 * Flow is logged per calendar DAY and is ORDINAL (SPOTTING→FLOODING) with NO measured millilitres, so
 * this reports the user's own ordinal pattern RELATIVE TO THEMSELVES and never synthesises a volume/mL
 * figure or a PBAC score (DATA-INTERCONNECTIONS.md §4/§5: "fall back to relative-to-self trend, never
 * synthesise mL"; the PBAC/HMB *screen* — weighted sum vs a clinical threshold — is a separate, later
 * feature). Each completed cycle is summarised by its PEAK (heaviest) day: a real logged value that maps
 * to a named tier and is the heaviness signal that matters, robust to mid-cycle spotting (a low tier can
 * never win the max). It carries NO "trending heavier" claim — that direction-of-change reading is
 * weak-evidence and needs ≥6 cycles (SCIENCE-FRAMEWORK.md); this is purely descriptive.
 *
 * Null summary fields mean "not enough data yet" (honest data-sufficiency gating / "still learning").
 * The central value is the MEDIAN peak — and when the count is even it is the LOWER of the two central
 * tiers, so a skewed-heavy set is never over-stated (honest-over-impressive, §B.3).
 */
data class FlowHistory(
    val perCyclePeaks: List<FlowCyclePoint>, // chronological; every completed cycle that had flow
    val typicalPeak: FlowIntensity?, // median peak; null until ≥1 completed cycle has a flow log
    val lightestPeak: FlowIntensity?, // min peak across cycles (the spread's light end)
    val heaviestPeak: FlowIntensity?, // max peak across cycles (the spread's heavy end)
    val cyclesWithFlowCount: Int, // data-sufficiency: completed cycles that had ≥1 flow log
    val loggedDayCount: Int, // total days with any flow logged (drives [hasAnyFlowData])
) {
    /** Any flow logged at all (even outside a completed cycle) — distinct from having a per-cycle summary. */
    val hasAnyFlowData: Boolean get() = loggedDayCount > 0

    companion object {
        val EMPTY = FlowHistory(
            perCyclePeaks = emptyList(),
            typicalPeak = null,
            lightestPeak = null,
            heaviestPeak = null,
            cyclesWithFlowCount = 0,
            loggedDayCount = 0,
        )
    }
}

/**
 * Pure, deterministic flow-history aggregation. Buckets the per-day flow log into completed cycles using
 * the period starts as boundaries, exactly as [CycleHistoryCalculator] defines a cycle (start-to-start),
 * so the VOLUME axis lines up with the other three.
 */
object FlowHistoryCalculator {

    fun compute(
        flowLogs: List<FlowLogEntity>,
        periods: List<PeriodEntity>,
        timeline: ContraceptionTimeline = ContraceptionTimeline.EMPTY,
    ): FlowHistory {
        if (flowLogs.isEmpty()) return FlowHistory.EMPTY

        // One flow row per calendar day (unique index on log_date), so a row count is a logged-day count.
        val loggedDayCount = flowLogs.size
        val starts = periods.map { it.startDate }.sorted()

        // Bucket per-day flow into COMPLETED cycles: window [start_i, start_{i+1}); the heaviest valid day
        // in the window is that cycle's peak (max is robust to mid-cycle spotting — a low tier never wins).
        // The ongoing cycle (last start, no next start) is excluded — its flow may not be complete yet,
        // matching how [CycleHistoryCalculator] only emits completed cycle-length points.
        val points = buildList {
            var idx = 0
            for (i in 0 until starts.size - 1) {
                val from = starts[i]
                val toExclusive = starts[i + 1] // day-1 of the next period belongs to the next cycle
                val peak = flowLogs
                    .asSequence()
                    .filter { it.date >= from && it.date < toExclusive }
                    .mapNotNull { FlowIntensity.fromCode(it.intensityCode) } // drop any unknown code defensively
                    .maxByOrNull { it.code }
                if (peak != null) add(FlowCyclePoint(index = ++idx, startEpochDay = from, peak = peak))
            }
        }

        // Bleeding is usually lighter on a hormonal method, so "typical" uses only cycles that match now.
        val peakCodes = points.filter { timeline.periodCounts(it.startEpochDay) }.map { it.peak.code }
        return FlowHistory(
            perCyclePeaks = points,
            typicalPeak = FlowIntensity.fromCode(peakCodes.medianCodeOrNull()),
            lightestPeak = FlowIntensity.fromCode(peakCodes.minOrNull()),
            heaviestPeak = FlowIntensity.fromCode(peakCodes.maxOrNull()),
            cyclesWithFlowCount = peakCodes.size,
            loggedDayCount = loggedDayCount,
        )
    }

    /**
     * Median of ordinal intensity codes. For an even count this is the LOWER of the two central values —
     * NOT their average (averaging ordinal tiers is meaningless, and rounding a skewed-heavy set up would
     * over-state flow). Null for an empty list.
     */
    internal fun List<Int>.medianCodeOrNull(): Int? {
        if (isEmpty()) return null
        val s = sorted()
        return s[(s.size - 1) / 2]
    }
}
