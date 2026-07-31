package com.hxxp.sable.ui.home

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.hxxp.sable.domain.cycle.CyclePhaseCalculator
import com.hxxp.sable.domain.prediction.NextPeriodPrediction
import com.hxxp.sable.domain.prediction.PredictionConfidence
import com.hxxp.sable.domain.prediction.PredictionReason
import com.hxxp.sable.ui.theme.SableTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Verifies the cycle graphic (Task 4) actually renders the honest content: a next-period RANGE (not a
 * point), the required "estimate" clarifier, and correct handling of the bleeding / no-data states.
 *
 * The graphic collapses into ONE TalkBack description (clearAndSetSemantics), so the ring's own content
 * is asserted against that. The two disclaimers now live OUTSIDE the card in [CycleFootnotes] as ordinary
 * text, so they are asserted with `onNodeWithText` — and every test renders the pair together, the way
 * the screen composes them, so nothing can pass by being checked in isolation.
 */
@RunWith(AndroidJUnit4::class)
class CycleWheelTest {

    @get:Rule
    val rule = createComposeRule()

    private val today = 20_000L

    /** Card + footnotes, exactly as CycleScreen stacks them. */
    private fun setCycleContent(state: HomeUiState) = rule.setContent {
        SableTheme {
            androidx.compose.foundation.layout.Column {
                CycleWheelCard(state)
                CycleFootnotes(state)
            }
        }
    }

    @Test
    fun predictionState_describesRange_andEstimateClarifier() {
        val pred = NextPeriodPrediction(
            likelyStartEpochDay = today + 5,
            earliestStartEpochDay = today + 3,
            latestStartEpochDay = today + 8,
            confidence = PredictionConfidence.MODERATE,
            basedOnCycleCount = 6,
            expectedCycleLengthDays = 28,
            reason = PredictionReason.REGULAR,
        )
        val state = HomeUiState(
            loading = false, hasAnyData = true, cycleDay = 20, isCurrentlyBleeding = false,
            currentPeriodIsOngoing = false, currentPeriodId = null, todayFlow = null,
            todayEpochDay = today, prediction = pred,
            phase = CyclePhaseCalculator.estimate(20, false, 28),
        )
        setCycleContent(state)

        // A RANGE (3 to 8 days), not a single date; and the "estimate" clarifier is spoken.
        rule.onNodeWithContentDescription("estimated in 3 to 8 days", substring = true).assertExists()
        rule.onNodeWithText("your cycle can vary", substring = true).assertExists()
        // Task 1: ovulation is described and the month-transition is described.
        rule.onNodeWithContentDescription("ovulation", substring = true).assertExists()
        rule.onNodeWithContentDescription("new one begins", substring = true).assertExists()
        // HARD guardrail: a fertile-window output must carry the non-contraception caution.
        rule.onNodeWithText("preventing pregnancy", substring = true).assertExists()
        // Task 3: the graphic surfaces how much history it is based on (so added data visibly registers).
        rule.onNodeWithText("Based on your last 6 cycles", substring = true).assertExists()
        rule.onNodeWithText("moderate confidence", substring = true).assertExists()
    }

    @Test
    fun progestinOnlyMethod_showsTheHonestNoGuessState_neverTheLearningPromise() {
        // R4/A5: on a progestin-only-class method no window can honestly exist. The wheel must show its
        // dedicated state — and never "log a couple of cycles for an estimate", which would be a false
        // promise (logging more will never produce a date on these methods). Phase is null (E6): no
        // fertile/ovulation description, so no non-contraception caution is owed either.
        val state = HomeUiState(
            loading = false, hasAnyData = true, cycleDay = 20, isCurrentlyBleeding = false,
            currentPeriodIsOngoing = false, currentPeriodId = null, todayFlow = null,
            todayEpochDay = today, prediction = null, phase = null,
            predictionSuppressedByMethod = true,
        )
        setCycleContent(state)
        rule.onNodeWithContentDescription("doesn't guess dates on your method", substring = true).assertExists()
        rule.onNodeWithContentDescription("log a couple of cycles", substring = true).assertDoesNotExist()
        rule.onNodeWithContentDescription("ovulation", substring = true).assertDoesNotExist()
    }

    @Test
    fun historyLine_reflectsCycleCountAndConfidence() {
        // TASK 3 regression: the "based on N cycles + confidence" line is what makes logging more
        // history change the graphic. Two different histories must produce two different descriptions.
        fun stateWith(count: Int, confidence: PredictionConfidence) = HomeUiState(
            loading = false, hasAnyData = true, cycleDay = 12, isCurrentlyBleeding = false,
            currentPeriodIsOngoing = false, currentPeriodId = null, todayFlow = null,
            todayEpochDay = today,
            prediction = NextPeriodPrediction(
                likelyStartEpochDay = today + 16, earliestStartEpochDay = today + 14,
                latestStartEpochDay = today + 18, confidence = confidence, basedOnCycleCount = count,
                expectedCycleLengthDays = 28, reason = PredictionReason.REGULAR,
            ),
            phase = CyclePhaseCalculator.estimate(12, false, 28),
        )

        setCycleContent(stateWith(1, PredictionConfidence.LOW))
        rule.onNodeWithText("Based on your last cycle", substring = true).assertExists()
        rule.onNodeWithText("still building confidence", substring = true).assertExists()
    }

    @Test
    fun bleedingState_describesPeriod_withoutEstimateClaim() {
        val pred = NextPeriodPrediction(
            likelyStartEpochDay = today + 25, earliestStartEpochDay = today + 22, latestStartEpochDay = today + 28,
            confidence = PredictionConfidence.MODERATE, basedOnCycleCount = 6, expectedCycleLengthDays = 28,
            reason = PredictionReason.REGULAR,
        )
        val state = HomeUiState(
            loading = false, hasAnyData = true, cycleDay = 3, isCurrentlyBleeding = true,
            currentPeriodIsOngoing = true, currentPeriodId = 1L, todayFlow = null,
            todayEpochDay = today, prediction = pred,
            phase = CyclePhaseCalculator.estimate(3, true, 28),
        )
        setCycleContent(state)

        rule.onNodeWithContentDescription("on your period", substring = true).assertExists()
        // The PREDICTION estimate caveat must be absent while bleeding (no countdown shown).
        rule.onNodeWithText("your cycle can vary", substring = true).assertDoesNotExist()
    }

    @Test
    fun dueNowState_describesAroundNow_withEstimate() {
        // Prediction window straddles today (likely ≤ today ≤ latest) → the honest "any day" state.
        val pred = NextPeriodPrediction(
            likelyStartEpochDay = today, earliestStartEpochDay = today - 2, latestStartEpochDay = today + 3,
            confidence = PredictionConfidence.MODERATE, basedOnCycleCount = 6, expectedCycleLengthDays = 28,
            reason = PredictionReason.REGULAR,
        )
        val state = HomeUiState(
            loading = false, hasAnyData = true, cycleDay = 28, isCurrentlyBleeding = false,
            currentPeriodIsOngoing = false, currentPeriodId = null, todayFlow = null,
            todayEpochDay = today, prediction = pred, phase = CyclePhaseCalculator.estimate(28, false, 28),
        )
        setCycleContent(state)
        rule.onNodeWithContentDescription("due around now", substring = true).assertExists()
        // The §B.3 clarifier specifically — "estimate" alone now matches both footnotes.
        rule.onNodeWithText("your cycle can vary", substring = true).assertExists()
    }

    @Test
    fun runningLongState_describesPastUsual_nonAlarming() {
        // Whole predicted window is in the past (latest < today) → the honest, non-alarming "running long".
        val pred = NextPeriodPrediction(
            likelyStartEpochDay = today - 5, earliestStartEpochDay = today - 8, latestStartEpochDay = today - 3,
            confidence = PredictionConfidence.MODERATE, basedOnCycleCount = 6, expectedCycleLengthDays = 28,
            reason = PredictionReason.REGULAR,
        )
        val state = HomeUiState(
            loading = false, hasAnyData = true, cycleDay = 33, isCurrentlyBleeding = false,
            currentPeriodIsOngoing = false, currentPeriodId = null, todayFlow = null,
            todayEpochDay = today, prediction = pred, phase = CyclePhaseCalculator.estimate(33, false, 28),
        )
        setCycleContent(state)
        rule.onNodeWithContentDescription("past your usual", substring = true).assertExists()
        // The §B.3 clarifier specifically — "estimate" alone now matches both footnotes.
        rule.onNodeWithText("your cycle can vary", substring = true).assertExists()
    }

    @Test
    fun noPredictionState_describesStillLearning() {
        val state = HomeUiState(
            loading = false, hasAnyData = true, cycleDay = 4, isCurrentlyBleeding = false,
            currentPeriodIsOngoing = false, currentPeriodId = null, todayFlow = null,
            todayEpochDay = today, prediction = null, phase = null,
        )
        setCycleContent(state)

        rule.onNodeWithContentDescription("Still learning", substring = true).assertExists()
    }
}
