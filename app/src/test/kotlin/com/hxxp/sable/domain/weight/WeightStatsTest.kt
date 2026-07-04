package com.hxxp.sable.domain.weight

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Pure-JVM tests for [WeightStats] — the deterministic weight analytics (Task 5). */
class WeightStatsTest {

    @Test
    fun emptySeries_isAllNull() {
        val s = WeightStats.summarize(emptyList())
        assertEquals(0, s.entryCount)
        assertNull(s.latest)
        assertNull(s.netChangeGrams)
        assertNull(s.recentTrend)
        assertNull(s.movingAverageGrams)
    }

    @Test
    fun singlePoint_hasCurrentButNoTrendOrNetChange() {
        val s = WeightStats.summarize(listOf(WeightPoint(100, 70_000)))
        assertEquals(1, s.entryCount)
        assertEquals(70_000, s.latest!!.grams)
        assertNull("net change needs >=2 points", s.netChangeGrams)
        assertNull("trend needs >=2 points", s.recentTrend)
        assertEquals(70_000.0, s.movingAverageGrams!!, 0.001)
    }

    @Test
    fun unsortedInput_isSortedByDay() {
        val s = WeightStats.summarize(
            listOf(
                WeightPoint(30, 71_000),
                WeightPoint(10, 70_000),
                WeightPoint(20, 70_500),
            ),
        )
        assertEquals(10L, s.earliest!!.epochDay)
        assertEquals(30L, s.latest!!.epochDay)
        assertEquals(1_000, s.netChangeGrams) // 71000 - 70000
    }

    @Test
    fun trend_up_whenLatestExceedsReferenceBeyondDeadband() {
        // reference ~7d before latest: day 100 (70000) -> day 108 (70800): +800g > 100g deadband
        val s = WeightStats.summarize(
            listOf(WeightPoint(100, 70_000), WeightPoint(108, 70_800)),
        )
        val t = s.recentTrend!!
        assertEquals(TrendDirection.UP, t.direction)
        assertEquals(800, t.deltaGrams)
        assertEquals(8, t.overDays)
    }

    @Test
    fun trend_down_whenLatestBelowReference() {
        val s = WeightStats.summarize(
            listOf(WeightPoint(0, 72_000), WeightPoint(10, 71_000)),
        )
        val t = s.recentTrend!!
        assertEquals(TrendDirection.DOWN, t.direction)
        assertEquals(-1_000, t.deltaGrams)
    }

    @Test
    fun trend_flat_whenWithinDeadband() {
        // +50g change is within the 100g deadband → FLAT (not a noisy UP)
        val s = WeightStats.summarize(
            listOf(WeightPoint(0, 70_000), WeightPoint(10, 70_050)),
        )
        assertEquals(TrendDirection.FLAT, s.recentTrend!!.direction)
        assertEquals(50, s.recentTrend!!.deltaGrams)
    }

    @Test
    fun trend_referencePrefersEntryAtOrBeforeWindow() {
        // Latest day 120. Window cutoff = 113. Points at 100, 115, 120.
        // The reference must be the last entry <= 113 → day 100 (68000), not day 115.
        val s = WeightStats.summarize(
            listOf(
                WeightPoint(100, 68_000),
                WeightPoint(115, 69_500),
                WeightPoint(120, 70_000),
            ),
        )
        val t = s.recentTrend!!
        assertEquals(2_000, t.deltaGrams) // 70000 - 68000
        assertEquals(20, t.overDays)      // 120 - 100
    }

    @Test
    fun trend_allSameDay_isNull() {
        // Multiple points on the same epoch-day → reference collapses to latest → no trend.
        val s = WeightStats.summarize(
            listOf(WeightPoint(50, 70_000), WeightPoint(50, 70_900)),
        )
        assertNull(s.recentTrend)
    }

    @Test
    fun trend_allSameWeight_isFlatWithZeroDelta() {
        val s = WeightStats.summarize(
            listOf(WeightPoint(0, 70_000), WeightPoint(10, 70_000)),
        )
        assertEquals(TrendDirection.FLAT, s.recentTrend!!.direction)
        assertEquals(0, s.recentTrend!!.deltaGrams)
    }

    @Test
    fun trend_exactlyAtDeadband_isFlat() {
        // +100g is exactly the deadband; UP requires strictly greater → FLAT.
        val s = WeightStats.summarize(
            listOf(WeightPoint(0, 70_000), WeightPoint(10, 70_100)),
        )
        assertEquals(TrendDirection.FLAT, s.recentTrend!!.direction)
        assertEquals(100, s.recentTrend!!.deltaGrams)
    }

    @Test
    fun trend_justOverDeadband_isUp() {
        val s = WeightStats.summarize(
            listOf(WeightPoint(0, 70_000), WeightPoint(10, 70_101)),
        )
        assertEquals(TrendDirection.UP, s.recentTrend!!.direction)
    }

    @Test
    fun movingAverage_usesOnlyMostRecentN() {
        // 9 entries; moving average should use the last 7 (MOVING_AVERAGE_ENTRIES).
        val points = (1..9).map { WeightPoint(it.toLong(), it * 1_000) } // 1000..9000
        val s = WeightStats.summarize(points)
        // last 7 = 3000..9000, mean = 6000
        assertEquals(6_000.0, s.movingAverageGrams!!, 0.001)
        assertEquals(8_000, s.netChangeGrams) // 9000 - 1000
    }
}
