package com.hxxp.sable.domain.cycle

import com.hxxp.sable.data.db.entity.PeriodEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for [CycleHistoryCalculator] (Insights Phase 0.1). Verifies the FIGO frequency/regularity/
 * duration derivation, median-central + range spread, age-banded regularity, data-sufficiency nulls, the
 * ongoing-cycle day, and robustness to unsorted / future-dated input.
 */
class CycleHistoryCalculatorTest {

    private fun p(start: Long, end: Long? = null) =
        PeriodEntity(startDate = start, endDate = end, createdAt = 0L, updatedAt = 0L)

    private fun compute(periods: List<PeriodEntity>, today: Long = 1_000L, age: Int? = null) =
        CycleHistoryCalculator.compute(periods, todayEpochDay = today, ageYears = age)

    @Test
    fun empty_isAllNull() {
        val h = compute(emptyList())
        assertFalse(h.hasAnyData)
        assertEquals(0, h.periodCount)
        assertEquals(0, h.completedCycleCount)
        assertEquals(0, h.durationSampleCount)
        assertTrue(h.cycleLengths.isEmpty())
        assertTrue(h.periodDurations.isEmpty())
        assertNull(h.ongoingCycleStartEpochDay)
        assertNull(h.ongoingCycleDay)
        assertNull(h.typicalCycleLengthDays)
        assertNull(h.cycleLengthVariationDays)
        assertNull(h.isRegular)
        assertNull(h.typicalBleedingDurationDays)
    }

    @Test
    fun singleOngoingPeriod_hasOngoingCycleDay_noCycleOrDuration() {
        val h = compute(listOf(p(100)), today = 110)
        assertTrue(h.hasAnyData)
        assertEquals(1, h.periodCount)
        assertEquals(0, h.completedCycleCount)
        assertEquals(0, h.durationSampleCount)
        assertEquals(100L, h.ongoingCycleStartEpochDay)
        assertEquals(11, h.ongoingCycleDay) // 110 − 100 + 1
        assertNull(h.typicalCycleLengthDays)
        assertNull(h.typicalBleedingDurationDays)
        assertNull(h.isRegular)
    }

    @Test
    fun singlePeriodWithEnd_hasDurationOnly() {
        val h = compute(listOf(p(100, 104)))
        assertEquals(1, h.durationSampleCount)
        assertEquals(5, h.typicalBleedingDurationDays) // 104 − 100 + 1 inclusive
        assertEquals(5, h.bleedingDurationMinDays)
        assertEquals(5, h.bleedingDurationMaxDays)
        assertEquals(0, h.completedCycleCount)
        assertNull(h.typicalCycleLengthDays)
    }

    @Test
    fun twoPeriods_oneCycleLength_noVariationYet() {
        val h = compute(listOf(p(0, 4), p(28, 32)))
        assertEquals(1, h.completedCycleCount)
        assertEquals(listOf(28), h.cycleLengths.map { it.lengthDays })
        assertEquals(28, h.typicalCycleLengthDays)
        assertEquals(28, h.cycleLengthMinDays)
        assertEquals(28, h.cycleLengthMaxDays)
        assertNull(h.cycleLengthVariationDays) // needs ≥ 2 lengths
        assertNull(h.isRegular)
        assertEquals(2, h.durationSampleCount)
        assertEquals(5, h.typicalBleedingDurationDays)
        assertEquals(28L, h.ongoingCycleStartEpochDay) // the latest start is the open cycle
    }

    @Test
    fun threeRegularPeriods_isRegular() {
        val h = compute(listOf(p(0), p(28), p(56)))
        assertEquals(listOf(28, 28), h.cycleLengths.map { it.lengthDays })
        assertEquals(0, h.cycleLengthVariationDays)
        assertEquals(true, h.isRegular)
        assertEquals(28, h.typicalCycleLengthDays)
    }

    @Test
    fun irregularSpread_isNotRegular() {
        // lengths 20 and 40 → variation 20, well above the default ≤7 threshold.
        val h = compute(listOf(p(0), p(20), p(60)))
        assertEquals(listOf(20, 40), h.cycleLengths.map { it.lengthDays })
        assertEquals(20, h.cycleLengthVariationDays)
        assertEquals(false, h.isRegular)
    }

    @Test
    fun ageBandedRegularity_youngerBandIsMoreLenient() {
        // variation 8: within the 18–25 band (≤9) but outside the default/26–41 band (≤7).
        val periods = listOf(p(0), p(28), p(64)) // lengths 28, 36 → variation 8
        assertEquals(8, compute(periods).cycleLengthVariationDays)
        assertEquals(true, compute(periods, age = 20).isRegular)  // threshold 9
        assertEquals(9, compute(periods, age = 20).regularityThresholdDays)
        assertEquals(false, compute(periods, age = 30).isRegular) // threshold 7
        assertEquals(7, compute(periods, age = 30).regularityThresholdDays)
        assertEquals(false, compute(periods).isRegular)           // unknown age → strict default 7
    }

    @Test
    fun medianRounding_evenCounts() {
        // durations 4 and 7 → median 5.5 rounds to 6; lengths 28,30,28 → sorted 28,28,30 → median 28.
        val h = compute(listOf(p(0, 3), p(28, 34), p(58), p(86)))
        assertEquals(2, h.durationSampleCount) // only the two with end dates
        assertEquals(6, h.typicalBleedingDurationDays) // (4 + 7) / 2 = 5.5 → 6 (half-up rounding)
        assertEquals(listOf(28, 30, 28), h.cycleLengths.map { it.lengthDays })
        assertEquals(28, h.typicalCycleLengthDays)
        assertEquals(28, h.cycleLengthMinDays)
        assertEquals(30, h.cycleLengthMaxDays)
    }

    @Test
    fun unsortedInput_isSortedInternally() {
        val h = compute(listOf(p(56), p(0), p(28)), today = 60)
        assertEquals(listOf(28, 28), h.cycleLengths.map { it.lengthDays })
        assertEquals(56L, h.ongoingCycleStartEpochDay)
        assertEquals(5, h.ongoingCycleDay) // 60 − 56 + 1
    }

    @Test
    fun futureDatedLatestStart_hasNoOngoingCycleDay() {
        val h = compute(listOf(p(0), p(28), p(2_000)), today = 100)
        assertEquals(2_000L, h.ongoingCycleStartEpochDay)
        assertNull(h.ongoingCycleDay) // start is in the future relative to today
    }
}
