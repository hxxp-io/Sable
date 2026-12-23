package com.hxxp.sable.ui.home

import com.hxxp.sable.data.db.entity.ContraceptionType
import com.hxxp.sable.domain.contraception.ContraceptionTimeline
import com.hxxp.sable.domain.contraception.ContraceptionUse
import com.hxxp.sable.domain.prediction.NoForecast
import com.hxxp.sable.data.db.entity.PeriodEntity
import com.hxxp.sable.domain.cycle.BleedingToday
import com.hxxp.sable.domain.cycle.CyclePhase
import com.hxxp.sable.domain.prediction.MissedBleedAdvice
import com.hxxp.sable.domain.prediction.CycleSigns
import com.hxxp.sable.domain.prediction.NextPeriodPrediction
import com.hxxp.sable.domain.prediction.PeriodPredictionEngine
import com.hxxp.sable.domain.prediction.PredictionConfidence
import com.hxxp.sable.domain.prediction.PredictionReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM coverage of [buildHomeUiState] — the mapping the Cycle/Today screens render from.
 *
 * This exists because the mapping contains the single most dangerous line in the feature: the argument
 * handed to `CyclePhaseCalculator`. It must be the RECORD (`todayIsBleedingDay`), never the live state
 * (`bleedingInProgress`). Swapping them compiles cleanly, and every Compose test would still pass —
 * they build [HomeUiState] by hand and so never exercise this function. Without these tests the
 * regression could return with a green suite on any machine without an emulator.
 */
class HomeUiStateBuilderTest {

    private val today = 20_000L
    private val currentYear = 2026

    private fun period(start: Long, end: Long?, id: Long = start) =
        PeriodEntity(id = id, startDate = start, endDate = end, createdAt = 0, updatedAt = 0)

    /** A regular 28-day predictor, so `phase` is always available when the method allows one. */
    private val engine = object : PeriodPredictionEngine {
        override fun predictNextPeriod(
            periodStartEpochDays: List<Long>,
            ageYears: Int?,
            todayEpochDay: Long,
            leaveOutCycleStarts: Set<Long>,
            signs: CycleSigns,
        ): NextPeriodPrediction? {
            val last = periodStartEpochDays.maxOrNull() ?: return null
            return NextPeriodPrediction(
                likelyStartEpochDay = last + 28,
                earliestStartEpochDay = last + 26,
                latestStartEpochDay = last + 30,
                confidence = PredictionConfidence.MODERATE,
                basedOnCycleCount = 6,
                expectedCycleLengthDays = 28,
                reason = PredictionReason.REGULAR,
            )
        }
    }

    private val noPrediction = object : PeriodPredictionEngine {
        override fun predictNextPeriod(
            periodStartEpochDays: List<Long>,
            ageYears: Int?,
            todayEpochDay: Long,
            leaveOutCycleStarts: Set<Long>,
            signs: CycleSigns,
        ): NextPeriodPrediction? = null
    }

    private fun on(method: ContraceptionType, emergencyPillDays: Set<Long> = emptySet()) =
        ContraceptionTimeline(listOf(ContraceptionUse(1, method, null, null, null)), emergencyPillDays, today)

    private fun build(
        periods: List<PeriodEntity>,
        timeline: ContraceptionTimeline = ContraceptionTimeline.EMPTY,
        predictor: PeriodPredictionEngine = engine,
    ) = buildHomeUiState(
        periods = periods,
        todayFlowIntensityCode = null,
        profile = null,
        timeline = timeline,
        todayEpochDay = today,
        currentYear = currentYear,
        predictionEngine = predictor,
    )

    @Test
    fun safetyAdvice_reachesTheScreen() {
        val periods = listOf(period(today - 100, today - 96), period(today - 72, today - 68), period(today - 44, today - 40))
        assertNull("this tab may be seen by others; Insights has it", build(periods).missedBleedAdvice)
        assertEquals(MissedBleedAdvice.COPPER_IUD, build(periods, on(ContraceptionType.COPPER_IUD)).missedBleedAdvice)
        assertEquals(false, build(periods).emergencyPillAdvice)
        assertEquals(true, build(periods, ContraceptionTimeline(emptyList(), setOf(today - 3), today)).emergencyPillAdvice)
    }

    @Test
    fun fertileDays_areHiddenOnceAnOvulationSignIsLogged() {
        val periods = listOf(period(today - 100, today - 96), period(today - 72, today - 68), period(today - 20, today - 16))
        fun state(signs: CycleSigns) = buildHomeUiState(
            periods = periods, todayFlowIntensityCode = null, profile = null,
            timeline = ContraceptionTimeline(emptyList(), emptySet(), today), todayEpochDay = today, currentYear = currentYear,
            predictionEngine = com.hxxp.sable.domain.prediction.PeriodPredictionEngineImpl(), signs = signs,
        )
        assertNotNull(state(CycleSigns.NONE).phase)
        val signed = state(CycleSigns(positiveTestDays = setOf(today)))
        assertEquals(true, signed.prediction!!.ovulationSignLogged)
        assertNull("a guess from the calendar could say the fertile days are over", signed.phase)
    }

    // ── The record-vs-live-state wiring (the regression guard) ────────────────

    @Test
    fun periodEndedToday_isStillTheMenstrualPhase_becauseThePhaseIsFedTheRecordNotTheLiveState() {
        // THE GUARD. If this line is ever changed to pass `bleedingInProgress`, the phase becomes
        // FOLLICULAR while the wheel still draws the PERIOD band under the "you" dot — the
        // self-contradicting graphic. Nothing else in the suite would catch it.
        val state = build(listOf(period(start = today - 2, end = today)))

        assertEquals(BleedingToday.ENDED_TODAY, state.bleedingToday)
        assertNotNull("a phase is required for the graphic to draw", state.phase)
        assertEquals(CyclePhase.MENSTRUAL, state.phase!!.phase)
        assertEquals(3, state.cycleDay)
    }

    @Test
    fun bleedingInProgress_isAlsoMenstrual() {
        val state = build(listOf(period(start = today - 2, end = null)))
        assertEquals(BleedingToday.IN_PROGRESS, state.bleedingToday)
        assertEquals(CyclePhase.MENSTRUAL, state.phase!!.phase)
    }

    @Test
    fun theDayAfterAPeriodEnds_isNoLongerABleedingDay_andLeavesTheMenstrualPhase() {
        val state = build(listOf(period(start = today - 3, end = today - 1)))
        assertEquals(BleedingToday.NONE, state.bleedingToday)
        assertEquals(CyclePhase.FOLLICULAR, state.phase!!.phase)
    }

    // ── State plumbed through unchanged ──────────────────────────────────────

    @Test
    fun theCoveringPeriodIdIsCarried_soTheReopenActionHasSomethingToActOn() {
        val state = build(listOf(period(start = today - 1, end = today, id = 42)))
        assertEquals(42L, state.currentPeriodId)
        assertFalse(state.loading)
        assertTrue(state.hasAnyData)
    }

    @Test
    fun firstRun_hasNoDataAndNoPhase() {
        val state = build(emptyList())
        assertFalse(state.hasAnyData)
        assertEquals(BleedingToday.NONE, state.bleedingToday)
        assertNull(state.cycleDay)
        assertNull(state.phase)
        assertNull(state.currentPeriodId)
    }

    @Test
    fun withoutEnoughHistory_thereIsNoPredictionAndNoPhase_butTheEndedStateStillHolds() {
        // The close-out must still be representable before the engine can predict anything, otherwise a
        // first-cycle user ends her period and the Cycle tab shows no acknowledgement at all.
        val state = build(listOf(period(start = today - 2, end = today)), predictor = noPrediction)
        assertEquals(BleedingToday.ENDED_TODAY, state.bleedingToday)
        assertNull(state.prediction)
        assertNull(state.phase)
    }

    // ── Contraception routing (R4/A5 + E1) ───────────────────────────────────

    @Test
    fun progestinOnlyMethod_suppressesThePredictionAndMarksMasking() {
        val state = build(
            listOf(period(start = today - 2, end = today)),
            timeline = on(ContraceptionType.IMPLANT),
        )
        assertEquals(NoForecast.METHOD_HAS_NO_RHYTHM, state.noForecast)
        assertTrue(state.masksMenstruation)
        assertNull("no calendar can honestly predict breakthrough bleeding", state.prediction)
        assertNull("E6: no ovarian phases drawn on a suppressing method", state.phase)
        assertEquals(BleedingToday.ENDED_TODAY, state.bleedingToday)
    }

    @Test
    fun combinedPillKeepsItsWindow_butStillMasksMenstruation() {
        // A combined method's withdrawal bleed is pack-scheduled, so the window stays honest — but the
        // bleed is still not menstruation, so the copy must relabel it (E1).
        val state = build(
            listOf(period(start = today - 2, end = today)),
            timeline = on(ContraceptionType.COMBINED_PILL),
        )
        assertNull(state.noForecast)
        assertTrue(state.masksMenstruation)
        assertNotNull(state.prediction)
        assertNull("E6: its bleeding says nothing about ovulation, so no phase is charted", state.phase)
    }

    @Test
    fun noMethodOrCopperIud_doesNotMaskMenstruation() {
        val periods = listOf(period(start = today - 2, end = today))
        assertFalse(build(periods).masksMenstruation)
        assertFalse(build(periods, timeline = on(ContraceptionType.COPPER_IUD)).masksMenstruation)
        assertFalse(build(periods, timeline = on(ContraceptionType.OTHER)).masksMenstruation)
    }

    @Test
    fun anEmergencyPillThisCycle_hidesTheFertileWindow_butKeepsAWiderEstimate() {
        val state = build(
            listOf(period(start = today - 10, end = today - 6)),
            timeline = ContraceptionTimeline(emptyList(), setOf(today - 1), today),
        )
        assertNull(state.phase)
        assertEquals(PredictionConfidence.LOW, state.prediction!!.confidence)
    }

    @Test
    fun onAnUnknownMethod_thereIsAnEstimate_butNoFertileWindow() {
        val periods = listOf(period(start = today - 38, end = today - 34), period(start = today - 10, end = today - 6))
        assertNotNull(build(periods, timeline = on(ContraceptionType.COPPER_IUD)).phase)
        val state = build(periods, timeline = on(ContraceptionType.OTHER))
        assertNull(state.phase)
        assertNotNull(state.prediction)
    }

    @Test
    fun soonAfterStoppingAHormonalMethod_thereIsNoFertileWindow() {
        val stopped = ContraceptionUse(1, ContraceptionType.COMBINED_PILL, null, today - 400, today - 60)
        val state = build(
            listOf(period(start = today - 40, end = today - 36), period(start = today - 10, end = today - 6)),
            timeline = ContraceptionTimeline(listOf(stopped), emptySet(), today),
        )
        assertNotNull(state.prediction)
        assertNull(state.phase)
    }
}
