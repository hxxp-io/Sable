package com.hxxp.sable.domain.prediction

import com.hxxp.sable.data.clinical.ClinicalConstants
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.roundToInt

/** Days counted from the start of the current cycle (0 = the day the last period started). */
data class DayWindow(val earliest: Int, val likely: Int, val latest: Int)

/**
 * When the next period may start, given an expected cycle length and how much the user's cycles vary.
 *
 * Every day without a period rules that day out, so [on] spreads the remaining chance over the days still
 * possible (DATA-INTERCONNECTIONS A2). Cycles run long more often than short, so the late side is wider.
 */
class OnsetWindow(private val expectedDays: Int, sdDays: Double) {

    /** Never surer than the narrowest window Sable shows. */
    private val sd = max(
        sdDays,
        ClinicalConstants.PREDICTION_BAND_MIN_HALF_WIDTH_DAYS / ClinicalConstants.PREDICTION_BAND_COVERAGE_MULTIPLIER,
    )
    private val sdBefore = sd * 2 / (1 + ClinicalConstants.PREDICTION_LATE_TO_EARLY_SPREAD)
    private val sdAfter = sdBefore * ClinicalConstants.PREDICTION_LATE_TO_EARLY_SPREAD

    /** The window at the start of the cycle, before any day has been ruled out. */
    val initial = DayWindow(
        earliest = expectedDays - halfWidth(sdBefore),
        likely = expectedDays,
        latest = expectedDays + halfWidth(sdAfter),
    )

    /** The window on [day], if the period has not started before then. The period may still start that day. */
    fun on(day: Int): DayWindow {
        if (day <= initial.earliest) return initial
        val chances = (day..day + HORIZON_DAYS).map { chanceOf(it) }
        val total = chances.sum()
        fun dayReaching(share: Double): Int {
            var sum = 0.0
            chances.forEachIndexed { i, c ->
                sum += c
                if (sum >= share * total) return day + i
            }
            return day + HORIZON_DAYS
        }
        return DayWindow(
            earliest = day,
            likely = dayReaching(0.5),
            // The same share as before is left beyond the window's end, so it never moves earlier.
            latest = dayReaching(ClinicalConstants.PREDICTION_WINDOW_END_SHARE),
        )
    }

    private fun halfWidth(sd: Double) = max(
        (ClinicalConstants.PREDICTION_BAND_COVERAGE_MULTIPLIER * sd).roundToInt(),
        ClinicalConstants.PREDICTION_BAND_MIN_HALF_WIDTH_DAYS,
    )

    /** Relative chance of the period starting on [day]: a two-sided bell, plus a few cycles that run much longer. */
    private fun chanceOf(day: Int): Double {
        val off = (day - expectedDays).toDouble()
        val sd = if (off < 0) sdBefore else sdAfter
        val bell = exp(-0.5 * (off / sd) * (off / sd)) / ((sdBefore + sdAfter) * SQRT_HALF_PI)
        val longCycle = if (off < 0) 0.0 else exp(-off / LONG_MEAN) / LONG_MEAN
        val share = ClinicalConstants.PREDICTION_LONG_CYCLE_SHARE
        return (1 - share) * bell + share * longCycle
    }

    private companion object {
        const val HORIZON_DAYS = 120
        const val SQRT_HALF_PI = 1.2533141373155
        const val LONG_MEAN = ClinicalConstants.PREDICTION_LONG_CYCLE_EXTRA_DAYS
    }
}
