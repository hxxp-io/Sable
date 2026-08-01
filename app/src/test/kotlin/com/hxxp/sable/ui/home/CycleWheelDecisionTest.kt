package com.hxxp.sable.ui.home

import com.hxxp.sable.domain.cycle.BleedingToday
import com.hxxp.sable.domain.cycle.CyclePhaseCalculator
import com.hxxp.sable.domain.prediction.NextPeriodPrediction
import com.hxxp.sable.domain.prediction.PredictionConfidence
import com.hxxp.sable.domain.prediction.PredictionReason
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * JVM coverage of the cycle graphic's two branch DECISIONS.
 *
 * The reported defect lived in exactly one of these branches: the centre kept selecting the "you are on
 * your period" state after the user had closed the period out. Rendering it needs a device, so the
 * decision is extracted pure and pinned here — otherwise the only tests that can tell a fixed build from
 * a broken one are instrumented, and this project has no CI to run them.
 */
class CycleWheelDecisionTest {

    private val today = 20_000L

    private fun prediction(daysAway: Long) = NextPeriodPrediction(
        likelyStartEpochDay = today + daysAway,
        earliestStartEpochDay = today + daysAway - 2,
        latestStartEpochDay = today + daysAway + 2,
        confidence = PredictionConfidence.MODERATE,
        basedOnCycleCount = 6,
        expectedCycleLengthDays = 28,
        reason = PredictionReason.REGULAR,
    )

    private fun state(
        bleeding: BleedingToday,
        cycleDay: Int? = 3,
        pred: NextPeriodPrediction? = prediction(25),
        suppressed: Boolean = false,
        masks: Boolean = false,
        withPhase: Boolean = true,
    ) = HomeUiState(
        loading = false,
        hasAnyData = true,
        cycleDay = cycleDay,
        bleedingToday = bleeding,
        currentPeriodId = 1L,
        todayFlow = null,
        todayEpochDay = today,
        prediction = pred,
        phase = if (withPhase && pred != null && cycleDay != null) {
            CyclePhaseCalculator.estimate(cycleDay, bleeding != BleedingToday.NONE, 28)
        } else {
            null
        },
        predictionSuppressedByMethod = suppressed,
        masksMenstruation = masks,
    )

    // ── The centre state (where the defect lived) ────────────────────────────

    @Test
    fun bleedingInProgress_showsTheOnYourPeriodCentre() {
        assertEquals(
            WheelCenterState.BLEEDING_NOW,
            wheelCenterStateOf(state(BleedingToday.IN_PROGRESS)),
        )
    }

    @Test
    fun periodEndedToday_leavesTheBleedingCentre_andReturnsToTheCountdown() {
        // THE REGRESSION GUARD. Pre-fix this returned the bleeding centre, which is what kept announcing
        // "You are on your period" for the rest of the day after she had ended it.
        assertEquals(
            WheelCenterState.COUNTDOWN,
            wheelCenterStateOf(state(BleedingToday.ENDED_TODAY)),
        )
    }

    @Test
    fun noBleedingToday_showsTheCountdown() {
        assertEquals(WheelCenterState.COUNTDOWN, wheelCenterStateOf(state(BleedingToday.NONE)))
    }

    @Test
    fun aSuppressingMethodBeatsTheCountdown_evenOnTheDayAPeriodEnds() {
        assertEquals(
            WheelCenterState.METHOD_NO_GUESS,
            wheelCenterStateOf(state(BleedingToday.ENDED_TODAY, pred = null, suppressed = true)),
        )
    }

    @Test
    fun bleedingInProgressStillBeatsASuppressingMethod_soTheOrderingIsUnchanged() {
        assertEquals(
            WheelCenterState.BLEEDING_NOW,
            wheelCenterStateOf(state(BleedingToday.IN_PROGRESS, pred = null, suppressed = true)),
        )
    }

    @Test
    fun withoutAPredictionTheCentreIsStillLearning_evenOnTheDayAPeriodEnds() {
        assertEquals(
            WheelCenterState.STILL_LEARNING,
            wheelCenterStateOf(state(BleedingToday.ENDED_TODAY, pred = null)),
        )
    }

    // NOTE: the "due around now" / "running long" SUB-states are chosen from the prediction dates inside
    // the countdown arm of the composable, not here — [wheelCenterStateOf] reads neither `cycleDay` nor
    // any date. Asserting them at this layer would only re-assert COUNTDOWN, so that coverage lives in
    // `CycleWheelTest.periodEndedToday_afterALongBleed_readsAsRunningLong_notAsStillBleeding`.

    @Test
    fun theLastTwoCentreStatesAreDistinguishedSolelyByWhetherAPredictionExists() {
        // rememberWheelDisplay writes its last two arms as `prediction == null` / `else` so the compiler
        // can smart-cast the countdown maths. This pins the property those arms rely on: once BLEEDING_NOW
        // and METHOD_NO_GUESS are ruled out, STILL_LEARNING and COUNTDOWN are separated by exactly
        // `prediction == null` and nothing else. (It cannot detect an edit to the composable itself —
        // that file is not reachable from a JVM test — so it is a property check, not a mirror.)
        for (bleeding in BleedingToday.entries) {
            for (suppressed in listOf(false, true)) {
                for (pred in listOf(null, prediction(25))) {
                    val s = state(bleeding, pred = pred, suppressed = suppressed)
                    val decided = wheelCenterStateOf(s)
                    val rendered = when {
                        decided == WheelCenterState.BLEEDING_NOW -> WheelCenterState.BLEEDING_NOW
                        decided == WheelCenterState.METHOD_NO_GUESS -> WheelCenterState.METHOD_NO_GUESS
                        s.prediction == null -> WheelCenterState.STILL_LEARNING
                        else -> WheelCenterState.COUNTDOWN
                    }
                    assertEquals("bleeding=$bleeding suppressed=$suppressed pred=${pred != null}", decided, rendered)
                }
            }
        }
    }

    // ── The phase label ──────────────────────────────────────────────────────

    @Test
    fun periodEndedToday_labelsThePhaseLineAsEnded_notAsThePhase() {
        assertEquals(
            WheelPhaseLabel.PERIOD_ENDED_TODAY,
            wheelPhaseLabelOf(state(BleedingToday.ENDED_TODAY)),
        )
    }

    @Test
    fun onAMaskingMethod_theEndedLabelSaysBleeding_notPeriod() {
        // §B.2 / E1: a withdrawal or breakthrough bleed is not menstruation, and the Insights copy
        // already relabels it. The close-out acknowledgement must not reintroduce "period" there.
        assertEquals(
            WheelPhaseLabel.BLEEDING_ENDED_TODAY,
            wheelPhaseLabelOf(state(BleedingToday.ENDED_TODAY, masks = true, withPhase = false)),
        )
    }

    @Test
    fun theEndedLabelSurvivesEvenWithNoPhase_soTheCloseOutIsAlwaysAcknowledged() {
        assertEquals(
            WheelPhaseLabel.PERIOD_ENDED_TODAY,
            wheelPhaseLabelOf(state(BleedingToday.ENDED_TODAY, pred = null, withPhase = false)),
        )
    }

    @Test
    fun otherwiseTheLabelComesFromThePhase_orIsAbsentWhenThereIsNone() {
        assertEquals(WheelPhaseLabel.FROM_PHASE, wheelPhaseLabelOf(state(BleedingToday.IN_PROGRESS)))
        assertEquals(WheelPhaseLabel.FROM_PHASE, wheelPhaseLabelOf(state(BleedingToday.NONE)))
        assertEquals(
            WheelPhaseLabel.NONE,
            wheelPhaseLabelOf(state(BleedingToday.NONE, pred = null, withPhase = false)),
        )
    }
}
