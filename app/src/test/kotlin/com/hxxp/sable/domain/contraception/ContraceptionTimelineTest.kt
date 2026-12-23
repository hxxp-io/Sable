package com.hxxp.sable.domain.contraception

import com.hxxp.sable.data.db.entity.ContraceptionType
import com.hxxp.sable.data.db.entity.ContraceptionType.COMBINED_PILL
import com.hxxp.sable.data.db.entity.ContraceptionType.COPPER_IUD
import com.hxxp.sable.data.db.entity.ContraceptionType.HORMONAL_IUD
import com.hxxp.sable.data.db.entity.ContraceptionType.IMPLANT
import com.hxxp.sable.data.db.entity.ContraceptionType.INJECTION
import com.hxxp.sable.data.db.entity.ContraceptionUseEntity
import com.hxxp.sable.data.db.entity.PackSchedule
import com.hxxp.sable.data.db.entity.PeriodEntity
import com.hxxp.sable.domain.contraception.ContraceptionDateRules.Verdict
import com.hxxp.sable.domain.cycle.CycleFlagCode
import com.hxxp.sable.domain.cycle.CycleFlagEngine
import com.hxxp.sable.domain.cycle.CycleHistoryCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ContraceptionTimelineTest {

    private val today = 20_000L

    private fun use(method: ContraceptionType, start: Long?, end: Long?, id: Long = 1, schedule: PackSchedule? = null) =
        ContraceptionUse(id, method, schedule, start, end)

    private fun timeline(vararg uses: ContraceptionUse, pills: Set<Long> = emptySet()) =
        ContraceptionTimeline(uses.toList(), pills, today)

    @Test
    fun offHormonalMethods_onlyCyclesUntouchedByOneCount() {
        val t = timeline(use(COMBINED_PILL, today - 300, today - 100))
        assertFalse(t.maskingNow)
        assertTrue("ends the day before the pill", t.cycleCounts(today - 328, today - 300))
        assertFalse("the pill starts on its last day", t.cycleCounts(today - 327, today - 299))
        assertFalse(t.cycleCounts(today - 200, today - 172))
        assertFalse("the last withdrawal bleed", t.cycleCounts(today - 93, today - 65))
        assertTrue(t.cycleCounts(today - 92, today - 65))
        assertEquals(today - 93, t.lastMaskedEpochDay)
    }

    @Test
    fun onAHormonalMethod_onlyBleedsOnItCount() {
        val t = timeline(
            use(IMPLANT, today - 900, today - 301, id = 1),
            use(COMBINED_PILL, today - 300, null, id = 2),
        )
        assertTrue(t.maskingNow)
        assertFalse("before any method", t.periodCounts(today - 1000))
        assertFalse("on a different method", t.periodCounts(today - 400))
        assertFalse("the period it was started on", t.periodCounts(today - 300))
        assertFalse(t.cycleCounts(today - 300, today - 277))
        assertTrue(t.periodCounts(today - 299))
        assertFalse(t.cycleCounts(today - 310, today - 280))
        assertNull(t.lastMaskedEpochDay)
    }

    @Test
    fun aNonHormonalMethodChangesNothingAboutWhichCyclesCount() {
        val t = timeline(use(COPPER_IUD, today - 300, null))
        assertFalse(t.maskingNow)
        assertTrue(t.cycleCounts(today - 400, today - 372))
        assertTrue(t.cycleCounts(today - 200, today - 172))
    }

    @Test
    fun anInjectionKeepsWorkingFor13WeeksAfterItWasGiven() {
        val recent = timeline(use(INJECTION, today - 500, today - 91))
        assertEquals(INJECTION, recent.current?.method)
        assertTrue(recent.maskingNow)
        val wornOff = timeline(use(INJECTION, today - 500, today - 92))
        assertNull(wornOff.current)
        assertEquals(today - 1, wornOff.lastMaskedEpochDay)
        assertFalse(wornOff.cycleCounts(today - 60, today - 30))
    }

    @Test
    fun anInjectionStillWorking_outranksTheNonHormonalMethodThatReplacedIt() {
        val copper = use(COPPER_IUD, today - 30, null, id = 2)
        val t = timeline(use(INJECTION, today - 500, today - 40), copper)
        assertEquals(INJECTION, t.current?.method)
        assertTrue(t.maskingNow)
        val pill = use(COMBINED_PILL, today - 30, null, id = 2)
        assertEquals("a hormonal one in use comes first", pill, timeline(use(INJECTION, today - 500, today - 40), pill).current)
        assertEquals(copper, timeline(use(INJECTION, today - 500, today - 92), copper).current)
    }

    @Test
    fun stoppingAPack_leavesOneWeekForItsLastBleed() {
        assertTrue(timeline(use(COMBINED_PILL, today - 500, today - 7)).maskingNow)
        assertFalse(timeline(use(COMBINED_PILL, today - 500, today - 8)).maskingNow)
        assertFalse(timeline(use(IMPLANT, today - 500, today - 1)).maskingNow)
    }

    @Test
    fun anUndatedMethodReachesBackOverEverythingLogged() {
        val t = timeline(use(COMBINED_PILL, null, null))
        assertTrue(t.periodCounts(1L))
        assertNull("no start date, so no way to say it is new", t.settlingMonthsFor(listOf(today)))
    }

    @Test
    fun anEmergencyPillDropsItsOwnCycleOnly() {
        val t = timeline(pills = setOf(today - 60))
        assertTrue(t.cycleCounts(today - 88, today - 60))
        assertFalse(t.cycleCounts(today - 60, today - 30))
        assertTrue("the bleeding itself still counts", t.periodCounts(today - 60))
    }

    @Test
    fun aCycleStartingSoonAfterAnEmergencyPillDoesntCount_becauseItMayNotBeAPeriod() {
        val t = timeline(pills = setOf(today - 60))
        assertFalse(t.cycleCounts(today - 46, today - 20))
        assertTrue(t.cycleCounts(today - 45, today - 20))
    }

    @Test
    fun emergencyPillAdvice_lastsFiveWeeks() {
        assertTrue(timeline(pills = setOf(today - 35)).emergencyPillRecent)
        assertFalse(timeline(pills = setOf(today - 36)).emergencyPillRecent)
        assertFalse("logged ahead of time", timeline(pills = setOf(today + 1)).emergencyPillRecent)
    }

    @Test
    fun newMethodPeriod_followsTheEvidencePerMethod() {
        fun months(use: ContraceptionUse) = timeline(use).settlingMonthsFor(listOf(today - 5))
        assertEquals(3, months(use(COMBINED_PILL, today - 89, null)))
        assertNull(months(use(COMBINED_PILL, today - 90, null)))
        assertEquals(6, months(use(COMBINED_PILL, today - 179, null, schedule = PackSchedule.CONTINUOUS)))
        assertEquals(6, months(use(COPPER_IUD, today - 10, null)))
        assertNull("longer bleeding isn't usual on it", months(use(HORMONAL_IUD, today - 10, null)))
        assertNull("implant bleeding may never settle", months(use(IMPLANT, today - 10, null)))
    }

    @Test
    fun aNewMethodIsNotBlamedForBleedingFromBeforeIt() {
        val t = timeline(use(COMBINED_PILL, today - 60, null))
        assertEquals(3, t.settlingMonthsFor(listOf(today - 59, today - 30)))
        assertNull(t.settlingMonthsFor(listOf(today - 90, today - 30)))
        assertNull("started on the period", t.settlingMonthsFor(listOf(today - 60)))
        assertNull(t.settlingMonthsFor(emptyList()))
    }

    @Test
    fun rowsWithAnUnknownOrNoneCodeAreIgnored() {
        fun row(code: Int) = ContraceptionUseEntity(methodCode = code, createdAt = 0, updatedAt = 0)
        val t = ContraceptionTimeline.of(listOf(row(1), row(77)), emptySet(), today)
        assertTrue(t.uses.isEmpty())
        assertNull(t.current)
    }

    // ── What the statistics and flags make of it ─────────────────────────────

    private fun periods(vararg starts: Long, days: Long = 5) =
        starts.map { PeriodEntity(id = it, startDate = it, endDate = it + days - 1, createdAt = 0, updatedAt = 0) }

    @Test
    fun theSummaryUsesOnlyCyclesThatCount_whileTheChartKeepsThemAll() {
        // 35-day natural cycles, then two 28-day pill cycles, then natural again.
        val p = periods(today - 231, today - 196, today - 161, today - 133, today - 105, today - 70, today - 35)
        val t = timeline(use(COMBINED_PILL, today - 161, today - 113))
        val h = CycleHistoryCalculator.compute(p, today, ageYears = 30, timeline = t)
        assertEquals(6, h.cycleLengths.size)
        assertEquals(4, h.completedCycleCount)
        assertEquals(35, h.typicalCycleLengthDays)
        assertEquals(0, h.cycleLengthVariationDays)
        assertTrue(h.someLeftOut)
        assertTrue(CycleFlagEngine.evaluate(h, today - 180, 30, maskingActive = false).isEmpty())
    }

    @Test
    fun prolongedBleedingIsFlagged_evenWhenItHappenedOnAnotherMethod() {
        val p = periods(today - 120, today - 90, today - 60, days = 12)
        val t = timeline(use(IMPLANT, today - 130, today - 40, id = 1), use(COMBINED_PILL, today - 39, null, id = 2))
        val h = CycleHistoryCalculator.compute(p, today, ageYears = 30, timeline = t)
        assertEquals(0, h.durationSampleCount)
        val flags = CycleFlagEngine.evaluate(h, today - 180, 30, maskingActive = true)
        assertEquals(listOf(CycleFlagCode.PROLONGED_BLEEDING), flags.map { it.code })
    }

    // ── Date rules ───────────────────────────────────────────────────────────

    @Test
    fun dateRules() {
        val past = use(COPPER_IUD, today - 400, today - 200)
        fun check(start: Long?, end: Long?) = ContraceptionDateRules.validate(start, end, listOf(past), today)
        assertEquals(Verdict.OK, check(today - 199, null))
        assertEquals(Verdict.OK, check(today, today))
        assertEquals(Verdict.OK, check(null, today - 401))
        assertEquals(Verdict.IN_FUTURE, check(today + 1, null))
        assertEquals(Verdict.IN_FUTURE, check(today - 1, today + 1))
        assertEquals(Verdict.END_BEFORE_START, check(today - 5, today - 6))
        assertEquals(Verdict.OVERLAPS_ANOTHER, check(today - 200, null))
        assertEquals(Verdict.OVERLAPS_ANOTHER, check(today - 500, null))
        assertEquals(Verdict.NEEDS_START, check(null, null))
        assertEquals(Verdict.OVERLAPS_ANOTHER, check(null, today - 300))
    }

    @Test
    fun switchingMethods_endsTheOldOneTheDayBefore() {
        val current = use(COPPER_IUD, today - 400, null)
        assertEquals(today - 11, ContraceptionDateRules.endWhenReplacedOn(current, today - 10))
        assertEquals(today - 400, ContraceptionDateRules.endWhenReplacedOn(current, today - 399))
        assertNull(ContraceptionDateRules.endWhenReplacedOn(current, today - 400))
        assertEquals(today - 11, ContraceptionDateRules.endWhenReplacedOn(use(COPPER_IUD, null, null), today - 10))
    }
}
