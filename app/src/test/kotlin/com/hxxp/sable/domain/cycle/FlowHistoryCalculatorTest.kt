package com.hxxp.sable.domain.cycle

import com.hxxp.sable.data.db.entity.ContraceptionType
import com.hxxp.sable.data.db.entity.FlowIntensity
import com.hxxp.sable.data.db.entity.FlowLogEntity
import com.hxxp.sable.data.db.entity.PeriodEntity
import com.hxxp.sable.domain.contraception.ContraceptionTimeline
import com.hxxp.sable.domain.contraception.ContraceptionUse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for [FlowHistoryCalculator] (Insights Phase 1.5, the VOLUME vital sign). Verifies per-cycle
 * PEAK bucketing (start-to-start windows), robustness to mid-cycle spotting, the lower-of-two median for
 * the "typical" tier, the light/heavy spread, data-sufficiency nulls, exclusion of the ongoing cycle, and
 * that flow with no completed cycle yields no per-cycle summary.
 */
class FlowHistoryCalculatorTest {

    private fun p(start: Long, end: Long? = null) =
        PeriodEntity(startDate = start, endDate = end, createdAt = 0L, updatedAt = 0L)

    private fun f(date: Long, intensity: FlowIntensity) =
        FlowLogEntity(date = date, intensityCode = intensity.code, createdAt = 0L, updatedAt = 0L)

    @Test
    fun noFlow_isEmpty() {
        val h = FlowHistoryCalculator.compute(emptyList(), listOf(p(0), p(28), p(56)))
        assertFalse(h.hasAnyFlowData)
        assertEquals(0, h.loggedDayCount)
        assertEquals(0, h.cyclesWithFlowCount)
        assertTrue(h.perCyclePeaks.isEmpty())
        assertNull(h.typicalPeak)
        assertNull(h.lightestPeak)
        assertNull(h.heaviestPeak)
    }

    @Test
    fun typicalFlow_leavesOutCyclesOnAHormonalMethod_butKeepsThemInTheChart() {
        val flow = listOf(f(0, FlowIntensity.HEAVY), f(28, FlowIntensity.LIGHT), f(56, FlowIntensity.LIGHT), f(84, FlowIntensity.HEAVY))
        val pill = ContraceptionUse(1, ContraceptionType.COMBINED_PILL, null, 20, 70)
        val h = FlowHistoryCalculator.compute(
            flow, listOf(p(0), p(28), p(56), p(84), p(112)), ContraceptionTimeline(listOf(pill), emptySet(), 120),
        )
        assertEquals(4, h.perCyclePeaks.size)
        assertEquals(2, h.cyclesWithFlowCount)
        assertEquals(FlowIntensity.HEAVY, h.lightestPeak)
    }

    @Test
    fun peakIsHeaviestDayInCycleWindow() {
        // Cycle 1 = [0, 28): days 1-4 rise LIGHT→MEDIUM→HEAVY→LIGHT, so the peak is HEAVY.
        val flow = listOf(
            f(1, FlowIntensity.LIGHT),
            f(2, FlowIntensity.MEDIUM),
            f(3, FlowIntensity.HEAVY),
            f(4, FlowIntensity.LIGHT),
        )
        val h = FlowHistoryCalculator.compute(flow, listOf(p(0), p(28)))
        assertEquals(1, h.cyclesWithFlowCount)
        assertEquals(FlowIntensity.HEAVY, h.perCyclePeaks.single().peak)
        assertEquals(0L, h.perCyclePeaks.single().startEpochDay)
        assertEquals(4, h.loggedDayCount)
        assertTrue(h.hasAnyFlowData)
    }

    @Test
    fun midCycleSpotting_doesNotLowerThePeak() {
        // Menstrual HEAVY on day 2, plus mid-cycle SPOTTING on day 15 — the peak stays HEAVY.
        val flow = listOf(
            f(2, FlowIntensity.HEAVY),
            f(15, FlowIntensity.SPOTTING),
        )
        val h = FlowHistoryCalculator.compute(flow, listOf(p(0), p(28)))
        assertEquals(FlowIntensity.HEAVY, h.perCyclePeaks.single().peak)
        assertEquals(2, h.loggedDayCount) // both days still count as logged
    }

    @Test
    fun nextPeriodDay1_belongsToTheNextCycle_notThisOne() {
        // Flow logged ON day 28 (the next period's start) must fall in cycle 2, not cycle 1.
        val flow = listOf(
            f(1, FlowIntensity.LIGHT), // cycle 1
            f(28, FlowIntensity.FLOODING), // cycle 2 (its start day) — NOT cycle 1's peak
        )
        val h = FlowHistoryCalculator.compute(flow, listOf(p(0), p(28), p(56)))
        assertEquals(listOf(FlowIntensity.LIGHT, FlowIntensity.FLOODING), h.perCyclePeaks.map { it.peak })
    }

    @Test
    fun ongoingCycle_isExcluded() {
        // Two starts → one completed cycle [0,28). Flow at day 30 is in the OPEN cycle → not summarised.
        val flow = listOf(
            f(2, FlowIntensity.MEDIUM), // completed cycle
            f(30, FlowIntensity.FLOODING), // ongoing cycle — excluded from the per-cycle series
        )
        val h = FlowHistoryCalculator.compute(flow, listOf(p(0), p(28)))
        assertEquals(1, h.cyclesWithFlowCount)
        assertEquals(FlowIntensity.MEDIUM, h.perCyclePeaks.single().peak)
        assertEquals(2, h.loggedDayCount) // the ongoing-cycle day is still a logged day
    }

    @Test
    fun flowButNoCompletedCycle_hasDataButNoSummary() {
        // A single ongoing period: flow exists, but there is no completed cycle to attribute it to.
        val h = FlowHistoryCalculator.compute(listOf(f(1, FlowIntensity.MEDIUM)), listOf(p(0)))
        assertTrue(h.hasAnyFlowData)
        assertEquals(1, h.loggedDayCount)
        assertEquals(0, h.cyclesWithFlowCount)
        assertNull(h.typicalPeak)
    }

    @Test
    fun typicalPeak_isMedian_evenCountTakesLower() {
        // Four DISTINCT peaks LIGHT, MEDIUM, HEAVY, FLOODING → codes [2,3,4,5]; even count → the LOWER of
        // the two central values = s[1] = 3 (MEDIUM), NOT the upper s[2] = 4 (HEAVY). Locks the documented
        // "never over-state flow" rule (a [2,3,3,4]-style fixture couldn't tell lower- from upper-middle).
        val flow = listOf(
            f(1, FlowIntensity.LIGHT), // cycle 1 [0,28)
            f(29, FlowIntensity.MEDIUM), // cycle 2 [28,56)
            f(57, FlowIntensity.HEAVY), // cycle 3 [56,84)
            f(85, FlowIntensity.FLOODING), // cycle 4 [84,112)
        )
        val h = FlowHistoryCalculator.compute(flow, listOf(p(0), p(28), p(56), p(84), p(112)))
        assertEquals(4, h.cyclesWithFlowCount)
        assertEquals(FlowIntensity.MEDIUM, h.typicalPeak) // lower-middle, deliberately not HEAVY
        assertEquals(FlowIntensity.LIGHT, h.lightestPeak)
        assertEquals(FlowIntensity.FLOODING, h.heaviestPeak)
    }

    @Test
    fun unknownIntensityCode_isDroppedFromPeak_butStillCountsAsALoggedDay() {
        // A row written by a NEWER app version (code 99, no matching tier) must not be treated as the
        // "heaviest" day, but it is still a day on which flow was logged.
        val flow = listOf(
            f(2, FlowIntensity.LIGHT),
            FlowLogEntity(date = 3, intensityCode = 99, createdAt = 0L, updatedAt = 0L), // unknown tier
        )
        val h = FlowHistoryCalculator.compute(flow, listOf(p(0), p(28)))
        assertEquals(FlowIntensity.LIGHT, h.perCyclePeaks.single().peak) // 99 is ignored, not "heaviest"
        assertEquals(2, h.loggedDayCount)
    }

    @Test
    fun flowWithNoPeriodsAtAll_hasDataButNoSummary_noCrash() {
        // Zero periods → `0 until -1` is an empty range: no crash, data present but nothing to attribute.
        val h = FlowHistoryCalculator.compute(listOf(f(1, FlowIntensity.MEDIUM)), emptyList())
        assertTrue(h.hasAnyFlowData)
        assertEquals(1, h.loggedDayCount)
        assertEquals(0, h.cyclesWithFlowCount)
        assertNull(h.typicalPeak)
    }

    @Test
    fun typicalPeak_oddCount_isTrueMiddle() {
        // Three peaks LIGHT, HEAVY, FLOODING → codes [2,4,5] → middle = 4 (HEAVY).
        val flow = listOf(
            f(1, FlowIntensity.LIGHT),
            f(29, FlowIntensity.HEAVY),
            f(57, FlowIntensity.FLOODING),
        )
        val h = FlowHistoryCalculator.compute(flow, listOf(p(0), p(28), p(56), p(84)))
        assertEquals(FlowIntensity.HEAVY, h.typicalPeak)
        assertEquals(FlowIntensity.LIGHT, h.lightestPeak)
        assertEquals(FlowIntensity.FLOODING, h.heaviestPeak)
    }

    @Test
    fun unsortedPeriods_areBucketedCorrectly() {
        val flow = listOf(f(57, FlowIntensity.HEAVY), f(1, FlowIntensity.LIGHT))
        val h = FlowHistoryCalculator.compute(flow, listOf(p(56), p(0), p(28), p(84)))
        // cycles [0,28)=LIGHT, [28,56)=none, [56,84)=HEAVY → two summarised, in chronological order.
        assertEquals(listOf(FlowIntensity.LIGHT, FlowIntensity.HEAVY), h.perCyclePeaks.map { it.peak })
        assertEquals(listOf(1, 2), h.perCyclePeaks.map { it.index }) // re-indexed 1..n over cycles-with-flow
    }

    @Test
    fun cycleWithNoFlow_isSkipped_indexingStaysContiguous() {
        // Middle cycle has no flow → only cycles 1 and 3 appear, indexed 1 and 2 (not 1 and 3).
        val flow = listOf(f(1, FlowIntensity.MEDIUM), f(57, FlowIntensity.LIGHT))
        val h = FlowHistoryCalculator.compute(flow, listOf(p(0), p(28), p(56), p(84)))
        assertEquals(2, h.cyclesWithFlowCount)
        assertEquals(listOf(0L, 56L), h.perCyclePeaks.map { it.startEpochDay })
        assertEquals(listOf(1, 2), h.perCyclePeaks.map { it.index })
    }
}
