package com.hxxp.sable.domain.prediction

import com.hxxp.sable.data.db.entity.ContraceptionType
import com.hxxp.sable.data.db.entity.TrackerOption
import com.hxxp.sable.domain.contraception.ContraceptionTimeline
import com.hxxp.sable.domain.contraception.ContraceptionUse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What moves an estimate within a cycle: days that pass and signs of ovulation. */
class PredictionUpdatesTest {

    private val engine = PeriodPredictionEngineImpl()
    private val anchor = 20_000L

    private fun starts(vararg lengths: Int) = lengths.runningFold(anchor) { day, length -> day + length }

    private val regular = starts(28, 29, 27, 28, 29, 28)
    private val varied = starts(24, 33, 27, 36, 25, 31)

    private fun List<Long>.on(day: Int, signs: CycleSigns = CycleSigns.NONE) =
        engine.predictNextPeriod(this, 30, last() + day, signs = signs)!!

    // ── Days that pass ───────────────────────────────────────────────────────

    @Test
    fun beforeTheWindowOpens_nothingChanges() {
        assertEquals(regular.on(0), regular.on(20))
    }

    @Test
    fun onceItIsOpen_theWindowNeverIncludesADayThatHasPassed() {
        for (history in listOf(regular, varied)) for (day in 0..41) {
            val p = history.on(day)
            if (day > p.expectedCycleLengthDays * 1.4) continue
            assertTrue("day $day", p.latestStartEpochDay > history.last() + day)
            assertTrue("day $day", p.earliestStartEpochDay >= minOf(history.last() + day, history.on(0).earliestStartEpochDay))
            assertEquals("the first estimate is kept", history.on(0).likelyStartEpochDay, p.expectedStartEpochDay)
        }
    }

    @Test
    fun theWindowsEndNeverMovesEarlier_untilItStopsMovingOn() {
        val histories = listOf(regular, varied, starts(28), starts(24, 38, 27), starts(35, 21, 44, 30, 26, 41))
        for (history in histories) {
            var end = 0L
            for (day in 0..60) {
                val p = history.on(day)
                if (day >= p.expectedCycleLengthDays * 1.5 && p.latestStartEpochDay < history.last() + day) break
                assertTrue("day $day", p.latestStartEpochDay >= end)
                assertTrue("no day that has passed, day $day", day <= 20 || p.latestStartEpochDay >= history.last() + day)
                end = p.latestStartEpochDay
            }
        }
    }

    @Test
    fun pastTheFirstWindow_itSaysSo_withLowConfidence() {
        val first = regular.on(0)
        val late = regular.on((first.latestStartEpochDay - regular.last()).toInt() + 1)
        assertEquals(PredictionReason.RUNNING_LONG, late.reason)
        assertEquals(PredictionConfidence.LOW, late.confidence)
    }

    @Test
    fun halfACycleOver_itStopsMovingOn_andTheFirstWindowReadsAsPassed() {
        val p = regular.on(42)
        assertEquals(regular.on(0).latestStartEpochDay, p.latestStartEpochDay)
        assertTrue(p.reason != PredictionReason.RUNNING_LONG)
        assertEquals("a window that passed was no sure thing", PredictionConfidence.LOW, p.confidence)
    }

    @Test
    fun theLateSideIsNeverNarrowerThanTheEarlySide() {
        val p = varied.on(0)
        assertTrue(p.latestStartEpochDay - p.likelyStartEpochDay > p.likelyStartEpochDay - p.earliestStartEpochDay)
    }

    // ── Signs of ovulation ───────────────────────────────────────────────────

    @Test
    fun aLatePositiveTest_movesTheEstimateLater_andNarrowsIt() {
        val last = varied.last()
        val plain = varied.on(24)
        val p = varied.on(24, CycleSigns(positiveTestDays = setOf(last + 24)))
        assertEquals(PredictionReason.OVULATION_SIGN, p.reason)
        assertTrue(p.likelyStartEpochDay in last + 35..last + 38)
        assertTrue(p.latestStartEpochDay - p.earliestStartEpochDay < plain.latestStartEpochDay - plain.earliestStartEpochDay + 1)
        assertEquals(PredictionConfidence.MODERATE, p.confidence)
    }

    @Test
    fun whenATestFarFromTheCalendar_theEstimateFollowsTheTest_andIsNeverHigh() {
        val veryRegular = starts(28, 28, 28, 28, 28, 28, 28, 28)
        assertEquals(PredictionConfidence.HIGH, veryRegular.on(10).confidence)
        for (testDay in 20..26) {
            val p = veryRegular.on(testDay, CycleSigns(positiveTestDays = setOf(veryRegular.last() + testDay)))
            val gap = p.likelyStartEpochDay - veryRegular.last() - testDay
            assertTrue("test on $testDay: $gap days later", gap in 10..14)
            assertEquals(PredictionConfidence.MODERATE, p.confidence)
        }
    }

    @Test
    fun aSign_neverRaisesConfidence() {
        val one = starts(28)
        val p = one.on(14, CycleSigns(positiveTestDays = setOf(one.last() + 14)))
        assertEquals(PredictionReason.OVULATION_SIGN, p.reason)
        assertEquals(PredictionConfidence.LOW, p.confidence)
    }

    @Test
    fun aSign_neverPutsOffTheDayTestAdviceGoesBy() {
        for (history in listOf(regular, varied)) for (testDay in 9..40) {
            val today = testDay + 1
            val p = history.on(today, CycleSigns(positiveTestDays = setOf(history.last() + testDay)))
            assertTrue("$testDay", p.firstExpectedByEpochDay <= history.on(0).latestStartEpochDay)
        }
    }

    @Test
    fun testsFromEarlierCycles_orBeforeOvulationIsPlausible_areNotThisCyclesSign() {
        val last = regular.last()
        val early = CycleSigns(positiveTestDays = setOf(last - 14, last + 3))
        assertTrue(regular.on(10, early).reason != PredictionReason.OVULATION_SIGN)
        val tomorrow = CycleSigns(positiveTestDays = setOf(last + 15))
        assertTrue(regular.on(14, tomorrow).reason != PredictionReason.OVULATION_SIGN)
    }

    @Test
    fun theUsersOwnGapFromTestToPeriod_isLearned() {
        val last = varied.last()
        fun likely(gap: Int) = varied.on(
            20, CycleSigns(positiveTestDays = varied.drop(1).map { it - gap }.toSet() + (last + 20)),
        ).likelyStartEpochDay
        assertTrue(likely(gap = 11) < likely(gap = 14))
        assertTrue(likely(gap = 14) < likely(gap = 17))
    }

    private fun temperatures(from: Long, vararg milli: Int) = milli.withIndex().associate { (i, t) -> from + i to t }

    @Test
    fun aTemperatureRise_needsThreeRaisedReadingsAfterSixLowOnes() {
        val s = regular.last()
        val rise = temperatures(s + 9, 36400, 36450, 36420, 36400, 36380, 36440, 36660, 36700, 36680)
        fun signIn(t: Map<Long, Int>) = OvulationSigns.inCycle(s, s + 25, CycleSigns(temperatures = t))
        assertEquals(OvulationSign(s + 15, OvulationSource.TEMPERATURE), signIn(rise))
        assertNull("only two raised", signIn(rise - (s + 17)))
        assertNull("not raised enough", signIn(rise + (s + 16 to 36640)))
        assertNull("too few low ones", signIn(rise - (s + 9)))
        assertNull("too many mornings missed", signIn(rise.mapKeys { (d, _) -> s + (d - s) * 2 - 9 }))
    }

    @Test
    fun aTestAndATemperatureRise_thatDisagree_leaveTheCalendar() {
        val s = regular.last()
        val rise = temperatures(s + 9, 36400, 36450, 36420, 36400, 36380, 36440, 36660, 36700, 36680)
        fun sign(test: Long) = OvulationSigns.inCycle(s, s + 25, CycleSigns(setOf(test), rise))
        assertEquals(OvulationSource.TEST, sign(s + 13)!!.source)
        assertNull(sign(s + 22))
    }

    @Test
    fun signsThatCancelOut_orComeTooEarly_stillHideTheCalendarsFertileDays() {
        val s = regular.last()
        val rise = temperatures(s + 5, 36400, 36450, 36420, 36400, 36380, 36440, 36660, 36700, 36680)
        fun known(today: Long, signs: CycleSigns) =
            CycleForecaster.forecast(regular, ContraceptionTimeline(emptyList(), emptySet(), today), 30, today, engine, signs).fertileDaysKnown
        assertTrue(known(s + 20, CycleSigns.NONE))
        assertTrue("a test from last cycle", known(s + 20, CycleSigns(setOf(s - 10))))
        val apart = CycleSigns(setOf(s + 20), rise)
        assertNull(OvulationSigns.inCycle(s, s + 21, apart))
        assertFalse(known(s + 20, apart))
        assertFalse("before ovulation is plausible", known(s + 6, CycleSigns(setOf(s + 5))))
    }

    @Test
    fun signsAreReadFromWhatWasLogged_withoutDoubtfulMornings() {
        val signs = CycleSigns.from(
            mapOf(
                1L to setOf(TrackerOption.OVULATION_HIGH), 2L to setOf(TrackerOption.OVULATION_PEAK),
                3L to setOf(TrackerOption.OVULATION_NEGATIVE), 4L to setOf(TrackerOption.ACTIVITY_ILLNESS),
                5L to setOf(TrackerOption.ACTIVITY_ALCOHOL), 6L to setOf(TrackerOption.ACTIVITY_VACCINATION),
            ),
            mapOf(3L to 36400, 4L to 38000, 5L to 36800, 6L to 37500),
        )
        assertEquals(CycleSigns(setOf(2L), mapOf(3L to 36400)), signs)
    }

    // ── Birth control and emergency pills come first ─────────────────────────

    private fun forecast(today: Long, signs: CycleSigns, vararg uses: ContraceptionUse, pills: Set<Long> = emptySet()) =
        CycleForecaster.forecast(regular, ContraceptionTimeline(uses.toList(), pills, today), 30, today, engine, signs).prediction!!

    @Test
    fun aSignIsIgnored_onAPillOrUnknownMethod_andAfterAnEmergencyPill() {
        val last = regular.last()
        val signs = CycleSigns(positiveTestDays = setOf(last + 18))
        fun on(method: ContraceptionType) = ContraceptionUse(1, method, null, anchor - 100, null)
        assertEquals(PredictionReason.OVULATION_SIGN, forecast(last + 19, signs).reason)
        assertEquals(PredictionReason.OVULATION_SIGN, forecast(last + 19, signs, on(ContraceptionType.COPPER_IUD)).reason)
        assertTrue(forecast(last + 19, signs, on(ContraceptionType.OTHER)).reason != PredictionReason.OVULATION_SIGN)
        assertTrue(forecast(last + 19, signs, on(ContraceptionType.COMBINED_PILL)).reason != PredictionReason.OVULATION_SIGN)
        assertEquals(PredictionReason.EMERGENCY_PILL, forecast(last + 19, signs, pills = setOf(last + 10)).reason)
    }

    @Test
    fun onACombinedMethod_aWindowThatPassedStaysPassed_soTestAdviceIsNotPutOff() {
        val last = regular.last()
        val pill = ContraceptionUse(1, ContraceptionType.COMBINED_PILL, null, anchor - 100, null)
        val p = forecast(last + 34, CycleSigns.NONE, pill)
        assertTrue(p.latestStartEpochDay < last + 34)
        assertEquals(forecast(last + 1, CycleSigns.NONE, pill).copy(confidence = PredictionConfidence.LOW), p)
    }

    @Test
    fun anEmergencyPillWindow_doesNotMoveWithTheDays() {
        val last = regular.last()
        val pills = setOf(last + 10)
        assertEquals(forecast(last + 11, CycleSigns.NONE, pills = pills), forecast(last + 33, CycleSigns.NONE, pills = pills))
    }

    // ── How past estimates turned out ────────────────────────────────────────

    private fun replay(starts: List<Long>, vararg uses: ContraceptionUse, signs: CycleSigns = CycleSigns.NONE) =
        PredictionReplay.evaluate(starts, ContraceptionTimeline(uses.toList(), emptySet(), starts.last() + 5), 30, engine, signs)

    @Test
    fun theReplay_countsHitsAndMisses_fromWhatWasKnownThen() {
        val steady = starts(28, 28, 28, 28, 28, 28)
        val record = replay(steady)
        assertEquals(listOf(5, 5, 0), listOf(record.scored, record.insideWindow, record.typicalMissDays))
        assertTrue(record.typicalWidthDays in 5..12)
        val latestTest = CycleSigns(positiveTestDays = setOf(steady[5] + 20))
        assertEquals("a test logged after the day being replayed", record, replay(steady, signs = latestTest))
        val surprise = replay(starts(28, 28, 28, 28, 28, 40))
        assertEquals(5, surprise.scored)
        assertEquals(4, surprise.insideWindow)
    }

    @Test
    fun theReplay_leavesOutMissedLogs_andBirthControl() {
        val gap = replay(starts(28, 28, 28, 56, 28, 28))
        assertEquals(listOf(4, 4, 0), listOf(gap.scored, gap.insideWindow, gap.typicalMissDays))
        val s = starts(28, 28, 28, 28, 28, 28)
        assertEquals(PredictionTrackRecord.EMPTY, replay(s, ContraceptionUse(1, ContraceptionType.IMPLANT, null, s[4], null)))
        val stopped = ContraceptionUse(1, ContraceptionType.IMPLANT, null, s[0] - 300, s[2])
        assertFalse(replay(s, stopped).isReady && replay(s, stopped).scored > 2)
        assertEquals(PredictionTrackRecord.EMPTY, replay(starts(28)))
        // Cycles before a method began are judged as they were then.
        val long = starts(28, 28, 28, 28, 28, 28, 28, 28)
        val brief = ContraceptionUse(1, ContraceptionType.IMPLANT, null, long[6] + 2, long[6] + 9)
        assertEquals(5, replay(long, brief).scored)
    }
}
