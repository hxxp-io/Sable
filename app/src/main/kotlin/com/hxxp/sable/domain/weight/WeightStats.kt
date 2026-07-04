package com.hxxp.sable.domain.weight

/** A single weight measurement: canonical grams on an epoch-day. */
data class WeightPoint(val epochDay: Long, val grams: Int)

/** Direction of the recent weight trend. Deliberately value-NEUTRAL — up/down is not good/bad. */
enum class TrendDirection { UP, DOWN, FLAT }

/**
 * The recent trend: which way weight moved and by how much, over how many days. [deltaGrams] is signed
 * (latest − reference). Presented neutrally in the UI (a plain ↑/↓ + "±X since …"), never as praise or
 * alarm — weight is sensitive and this app does not judge it (CLAUDE.md §B.0.1 respectful voice).
 */
data class WeightTrend(
    val direction: TrendDirection,
    val deltaGrams: Int,
    val overDays: Int,
)

/**
 * Everything the weight UI needs to render, derived purely from the logged series. All amounts are in
 * canonical grams; the UI converts to the user's kg/lb at the edge. Null fields mean "not enough data".
 */
data class WeightSummary(
    val latest: WeightPoint?,
    val earliest: WeightPoint?,
    /** latest − earliest across the whole series (net change since the user started logging). */
    val netChangeGrams: Int?,
    /** Direction + magnitude over roughly the last [WeightStats.TREND_WINDOW_DAYS] days. */
    val recentTrend: WeightTrend?,
    /** Mean of the most recent up-to-[WeightStats.MOVING_AVERAGE_ENTRIES] entries (smooths daily noise). */
    val movingAverageGrams: Double?,
    val entryCount: Int,
)

/**
 * Pure, deterministic weight analytics (Task 5) — no clock, no DB, no Android. Given the logged series
 * it computes the current value, net change, a recent-window trend, and a short moving average
 * (deliberately NO min/max — see the SAFETY note below).
 *
 * [JUDGMENT] The trend uses a small DEADBAND so ordinary day-to-day fluctuation (water weight, meals)
 * reads as "steady" rather than flip-flopping ↑/↓ — honest-over-impressive (§B.3): we don't imply a
 * meaningful change that isn't there. These are display/analytics constants, not clinical thresholds.
 *
 * SAFETY [JUDGMENT, evidence-based]: this summary DELIBERATELY does NOT expose all-time min/max ("lowest
 * ever" / "highest ever"). An app-authored, persistently re-displayed personal-record weight is the
 * documented "it had to keep going down" relapse anchor for the disordered-eating-risk and teen audience
 * this feature explicitly serves (ED clinical practice uses "blind weighing" to hide exactly such
 * numbers; Project EAT longitudinal + BJPsych Open 2021 + J Eat Disord 2020). The range is still fully
 * visible in-context on the line chart's own y-axis — which is not a reified target. Do NOT re-add a
 * min/max / "range" statistic here; if a per-value extreme is ever needed it belongs only in the opt-in
 * doctor-summary export, never the daily surface. (Resolved by 3-persona deliberation, 2026-07.)
 */
object WeightStats {

    /** Look back about this many days to characterise the "recent" trend. */
    const val TREND_WINDOW_DAYS: Int = 7

    /** Number of most-recent entries averaged for the smoothing/moving average. */
    const val MOVING_AVERAGE_ENTRIES: Int = 7

    /** Below this magnitude of change, the trend is reported FLAT (0.1 kg). */
    const val TREND_DEADBAND_GRAMS: Int = 100

    /**
     * Summarise [points] (any order; may contain at most one per day already, but this is robust to
     * duplicates by taking them as given). Returns an all-null summary for an empty series.
     */
    fun summarize(points: List<WeightPoint>): WeightSummary {
        if (points.isEmpty()) {
            return WeightSummary(null, null, null, null, null, 0)
        }
        val sorted = points.sortedBy { it.epochDay }
        val latest = sorted.last()
        val earliest = sorted.first()

        val movingAverage = sorted.takeLast(MOVING_AVERAGE_ENTRIES)
            .map { it.grams }
            .average()

        return WeightSummary(
            latest = latest,
            earliest = earliest,
            netChangeGrams = if (sorted.size >= 2) latest.grams - earliest.grams else null,
            recentTrend = computeTrend(sorted, latest),
            movingAverageGrams = movingAverage,
            entryCount = sorted.size,
        )
    }

    /**
     * Compare the latest entry to a reference point about [TREND_WINDOW_DAYS] ago: the most recent entry
     * at or before (latestDay − window). If none exists (series shorter than the window), fall back to
     * the earliest entry so a trend still shows once there are ≥2 points. Null if fewer than 2 points.
     */
    private fun computeTrend(sortedAsc: List<WeightPoint>, latest: WeightPoint): WeightTrend? {
        if (sortedAsc.size < 2) return null
        val cutoff = latest.epochDay - TREND_WINDOW_DAYS
        val reference = sortedAsc.lastOrNull { it.epochDay <= cutoff && it.epochDay != latest.epochDay }
            ?: sortedAsc.first()
        if (reference.epochDay == latest.epochDay) return null

        val delta = latest.grams - reference.grams
        val direction = when {
            delta > TREND_DEADBAND_GRAMS -> TrendDirection.UP
            delta < -TREND_DEADBAND_GRAMS -> TrendDirection.DOWN
            else -> TrendDirection.FLAT
        }
        return WeightTrend(
            direction = direction,
            deltaGrams = delta,
            overDays = (latest.epochDay - reference.epochDay).toInt(),
        )
    }
}
