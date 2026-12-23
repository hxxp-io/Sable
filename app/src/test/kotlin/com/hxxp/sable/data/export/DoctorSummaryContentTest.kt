package com.hxxp.sable.data.export

import com.hxxp.sable.data.db.entity.ContraceptionType
import com.hxxp.sable.data.db.entity.FlowIntensity
import com.hxxp.sable.data.db.entity.FlowLogEntity
import com.hxxp.sable.data.db.entity.PeriodEntity
import com.hxxp.sable.domain.contraception.ContraceptionTimeline
import com.hxxp.sable.domain.contraception.ContraceptionUse
import com.hxxp.sable.domain.cycle.CycleFlagEngine
import com.hxxp.sable.domain.cycle.CycleHistoryCalculator
import com.hxxp.sable.domain.cycle.FlowHistoryCalculator
import com.hxxp.sable.domain.cycle.PbacCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The doctor summary must print EXACTLY what the Insights screen shows — same aggregates in, same
 * numbers out — plus honest nulls where data is thin and a hard cap on table sizes.
 */
class DoctorSummaryContentTest {

    private fun p(start: Long, end: Long? = null) =
        PeriodEntity(startDate = start, endDate = end, createdAt = 0L, updatedAt = 0L)

    @Test
    fun mirrorsTheOnScreenAggregates() {
        val periods = listOf(p(0, 4), p(28, 33), p(56, 61), p(84))
        val flow = listOf(
            FlowLogEntity(date = 2, intensityCode = FlowIntensity.HEAVY.code, productTypeCode = 1, productCount = 6, createdAt = 0L, updatedAt = 0L),
        )
        val h = CycleHistoryCalculator.compute(periods, todayEpochDay = 90L, ageYears = 30)
        val f = FlowHistoryCalculator.compute(flow, periods)
        val pbac = PbacCalculator.compute(flow, periods)
        val flags = CycleFlagEngine.evaluate(h, 0L, 30, maskingActive = false)
        val c = DoctorSummaryContent.from(h, f, flags, pbac, maskingActive = false, todayEpochDay = 90L)

        assertEquals(h.typicalCycleLengthDays, c.typicalCycleLengthDays)
        assertEquals(h.regularityThresholdDays, c.regularityThresholdDays)
        assertEquals(3, c.cycleRows.size) // lengths 28,28,28
        assertEquals(3, c.durationRows.size) // three end-dated periods
        // Only ONE cycle has flow logged: the screen's tile would still say "still learning", so the PDF
        // must withhold the "typical" too (same ≥2-sample floor) — even though the raw aggregate exists.
        assertNull(c.typicalFlowPeak)
        assertEquals(pbac.last().score, c.latestHmb?.score)
        assertEquals(0L, c.firstLoggedEpochDay)
        assertEquals(90L, c.generatedEpochDay)
    }

    @Test
    fun thinData_staysNull_neverInvented() {
        val h = CycleHistoryCalculator.compute(listOf(p(0)), todayEpochDay = 10L, ageYears = null)
        val c = DoctorSummaryContent.from(
            h, FlowHistoryCalculator.compute(emptyList(), listOf(p(0))),
            flags = emptyList(), pbacScores = emptyList(), maskingActive = false, todayEpochDay = 10L,
        )
        assertNull(c.typicalCycleLengthDays)
        assertNull(c.typicalFlowPeak)
        assertNull(c.latestHmb)
        assertTrue(c.cycleRows.isEmpty())
        assertEquals(0L, c.firstLoggedEpochDay) // the ongoing start still anchors the covered range
    }

    @Test
    fun tables_areCappedToTheMostRecentRows() {
        // 20 completed cycles → only the newest MAX_TABLE_ROWS appear, newest-last (chronological).
        val periods = (0..20).map { p(it * 28L) }
        val h = CycleHistoryCalculator.compute(periods, todayEpochDay = 600L, ageYears = 30)
        val c = DoctorSummaryContent.from(
            h, FlowHistoryCalculator.compute(emptyList(), periods),
            flags = emptyList(), pbacScores = emptyList(), maskingActive = false, todayEpochDay = 600L,
        )
        assertEquals(DoctorSummaryContent.MAX_TABLE_ROWS, c.cycleRows.size)
        assertEquals(19 * 28L, c.cycleRows.last().first) // the most recent completed cycle's start
    }

    @Test
    fun birthControl_isListedCurrentFirst_andLeftOutCyclesAreAdmitted() {
        val old = ContraceptionUse(1, ContraceptionType.IMPLANT, null, 0, 40)
        val current = ContraceptionUse(2, ContraceptionType.COPPER_IUD, null, 100, null)
        val periods = listOf(p(0), p(28), p(56), p(84), p(112))
        val timeline = ContraceptionTimeline(listOf(old, current), emptySet(), 120)
        val c = DoctorSummaryContent.from(
            CycleHistoryCalculator.compute(periods, 120, ageYears = 30, timeline = timeline),
            FlowHistoryCalculator.compute(emptyList(), periods, timeline),
            flags = emptyList(), pbacScores = emptyList(), maskingActive = false, todayEpochDay = 120L,
            birthControl = timeline.uses,
        )
        assertEquals(listOf(current, old), c.birthControl)
        assertTrue(c.someLeftOut)
        assertEquals("the table still shows every cycle", 4, c.cycleRows.size)
    }
}
