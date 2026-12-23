package com.hxxp.sable.ui.home

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.hxxp.sable.data.db.entity.ContraceptionType
import com.hxxp.sable.data.db.entity.PackSchedule
import com.hxxp.sable.domain.contraception.ContraceptionUse
import com.hxxp.sable.domain.cycle.BleedingToday
import com.hxxp.sable.domain.cycle.CyclePhaseCalculator
import com.hxxp.sable.domain.prediction.MissedBleedAdvice
import com.hxxp.sable.domain.prediction.NextPeriodPrediction
import com.hxxp.sable.domain.prediction.NoForecast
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
                CycleSafetyNotes(state)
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
            loading = false, hasAnyData = true, cycleDay = 20, bleedingToday = BleedingToday.NONE,
            currentPeriodId = null, todayFlow = null,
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
        // The clarifier sits on its OWN LINE, not run together with the provenance. Asserted across the
        // join because every other assertion here matches inside a single sentence and so would pass
        // whether the break existed or not — this is the only one that pins it.
        rule.onNodeWithText("moderate confidence.\nThis is an estimate", substring = true).assertExists()
        // ...and it is still ONE text node, so a screen reader announces the caption once (the whole
        // reason the disclaimers were moved out of the card). Two nodes would fail this exact match.
        rule.onNodeWithText(
            "Based on your last 6 cycles · moderate confidence.\nThis is an estimate — your cycle can vary.",
        ).assertExists()
    }

    @Test
    fun progestinOnlyMethod_showsTheHonestNoGuessState_neverTheLearningPromise() {
        // R4/A5: on a progestin-only-class method no window can honestly exist. The wheel must show its
        // dedicated state — and never "log a couple of cycles for an estimate", which would be a false
        // promise (logging more will never produce a date on these methods). Phase is null (E6): no
        // fertile/ovulation description, so no non-contraception caution is owed either.
        val state = HomeUiState(
            loading = false, hasAnyData = true, cycleDay = 20, bleedingToday = BleedingToday.NONE,
            currentPeriodId = null, todayFlow = null,
            todayEpochDay = today, prediction = null, phase = null,
            noForecast = NoForecast.METHOD_HAS_NO_RHYTHM,
        )
        setCycleContent(state)
        rule.onNodeWithContentDescription("doesn't guess dates on your method", substring = true).assertExists()
        rule.onNodeWithContentDescription("log a couple of cycles", substring = true).assertDoesNotExist()
        rule.onNodeWithContentDescription("ovulation", substring = true).assertDoesNotExist()
    }

    @Test
    fun onAPack_aBleedThatDoesntCome_isNeverCalledAPeriodOrLate() {
        setCycleContent(
            HomeUiState(
                loading = false, hasAnyData = true, cycleDay = 33, bleedingToday = BleedingToday.NONE,
                currentPeriodId = null, todayFlow = null, todayEpochDay = today, phase = null,
                prediction = NextPeriodPrediction(
                    likelyStartEpochDay = today - 5, earliestStartEpochDay = today - 7,
                    latestStartEpochDay = today - 3, confidence = PredictionConfidence.MODERATE,
                    basedOnCycleCount = 6, expectedCycleLengthDays = 28, reason = PredictionReason.PACK_SCHEDULE,
                ),
                masksMenstruation = true,
                birthControl = ContraceptionUse(1, ContraceptionType.COMBINED_PILL, PackSchedule.DAYS_21_7, today - 200, null),
                missedBleedAdvice = MissedBleedAdvice.MONTHLY_PACK,
            ),
        )
        rule.onNodeWithContentDescription("next bleed was expected about 5 days ago", substring = true).assertExists()
        rule.onNodeWithText("test after two missed in a row", substring = true).assertExists()
        rule.onNodeWithContentDescription("period", substring = true).assertDoesNotExist()
        rule.onNodeWithContentDescription("late", substring = true).assertDoesNotExist()
        rule.onNodeWithText("Based on your pack schedule", substring = true).assertExists()
    }

    @Test
    fun safetyAdvice_isShownEvenWithNoDateToShow() {
        setCycleContent(
            HomeUiState.loading(today).copy(
                loading = false, hasAnyData = true, masksMenstruation = true, noForecast = NoForecast.NOTHING_LOGGED_LATELY,
                birthControl = ContraceptionUse(1, ContraceptionType.COMBINED_PILL, PackSchedule.DAYS_21_7, null, null),
                missedBleedAdvice = MissedBleedAdvice.MONTHLY_PACK, emergencyPillAdvice = true,
            ),
        )
        rule.onNodeWithText("test after two missed in a row", substring = true).assertExists()
        // The Cycle tab opens first, where others may see it, so an emergency pill isn't named.
        rule.onNodeWithText("advice for this cycle in Insights", substring = true).assertExists()
        rule.onNodeWithText("emergency pill", substring = true, ignoreCase = true).assertDoesNotExist()
    }

    @Test
    fun withACopperIud_theFertileWindowSaysNotToRelyOnIt() {
        setCycleContent(
            HomeUiState(
                loading = false, hasAnyData = true, cycleDay = 12, bleedingToday = BleedingToday.NONE,
                currentPeriodId = null, todayFlow = null, todayEpochDay = today,
                prediction = NextPeriodPrediction(
                    likelyStartEpochDay = today + 16, earliestStartEpochDay = today + 14,
                    latestStartEpochDay = today + 18, confidence = PredictionConfidence.MODERATE,
                    basedOnCycleCount = 6, expectedCycleLengthDays = 28, reason = PredictionReason.REGULAR,
                ),
                phase = CyclePhaseCalculator.estimate(12, false, 28),
                birthControl = ContraceptionUse(1, ContraceptionType.COPPER_IUD, null, today - 200, null),
            ),
        )
        rule.onNodeWithText("IUD removed or replaced", substring = true).assertExists()
    }

    @Test
    fun historyLine_reflectsCycleCountAndConfidence() {
        // TASK 3 regression: the "based on N cycles + confidence" line is what makes logging more
        // history change the graphic. Two different histories must produce two different descriptions.
        fun stateWith(count: Int, confidence: PredictionConfidence) = HomeUiState(
            loading = false, hasAnyData = true, cycleDay = 12, bleedingToday = BleedingToday.NONE,
            currentPeriodId = null, todayFlow = null,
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
            loading = false, hasAnyData = true, cycleDay = 3, bleedingToday = BleedingToday.IN_PROGRESS,
            currentPeriodId = 1L, todayFlow = null,
            todayEpochDay = today, prediction = pred,
            phase = CyclePhaseCalculator.estimate(3, true, 28),
        )
        setCycleContent(state)

        rule.onNodeWithContentDescription("on your period", substring = true).assertExists()
        // The PREDICTION estimate caveat must be absent while bleeding (no countdown shown).
        rule.onNodeWithText("your cycle can vary", substring = true).assertDoesNotExist()
        // The fix must not overshoot: a period still IN PROGRESS must never read as ended.
        rule.onNodeWithContentDescription("ended today", substring = true).assertDoesNotExist()
        // The history-only caption is ONE sentence, so it must carry no line break. Exact match (not a
        // substring) so a stray "\n" appended to the wrong joiner would fail here.
        rule.onNodeWithText("Based on your last 6 cycles · moderate confidence.").assertExists()
    }

    @Test
    fun periodEndedToday_stopsClaimingSheIsOnHerPeriod_andReturnsToTheCountdown() {
        // THE REPORTED DEFECT. She taps "Period ended today"; end_date is INCLUSIVE, so today is still a
        // logged bleeding day and the wheel used to keep announcing "You are on your period" until the
        // next day. Ending it must close the period out on the glance surface straight away.
        val pred = NextPeriodPrediction(
            likelyStartEpochDay = today + 25,
            earliestStartEpochDay = today + 23,
            latestStartEpochDay = today + 27,
            confidence = PredictionConfidence.MODERATE,
            basedOnCycleCount = 6,
            expectedCycleLengthDays = 28,
            reason = PredictionReason.REGULAR,
        )
        val state = HomeUiState(
            loading = false, hasAnyData = true, cycleDay = 3,
            bleedingToday = BleedingToday.ENDED_TODAY,
            currentPeriodId = 1L, todayFlow = null,
            todayEpochDay = today, prediction = pred,
            // Still MENSTRUAL: today WAS a bleeding day, so the "you" dot stays inside the period band.
            phase = CyclePhaseCalculator.estimate(3, true, 28),
        )
        setCycleContent(state)

        // 1. The present-tense claim is gone — this is the regression that was reported.
        rule.onNodeWithContentDescription("on your period", substring = true).assertDoesNotExist()
        // 2. Today is still acknowledged as a bleeding day (she must not think her log was discarded).
        rule.onNodeWithContentDescription("Period ended today", substring = true).assertExists()
        // 3. The glance surface has moved on to its real job — the next-period RANGE, not a point.
        rule.onNodeWithContentDescription("estimated in 23 to 27 days", substring = true).assertExists()
        // 4. A countdown is on screen now, so §B.3 owes the "this is an estimate" clarifier.
        rule.onNodeWithText("your cycle can vary", substring = true).assertExists()
    }

    @Test
    fun periodEndedToday_isAcknowledgedEvenWithNoPredictionYet() {
        // The acknowledgement is keyed off the bleeding state, not off `phase` — so it still appears in
        // the states where phase is null (too little history for a prediction, or a masking method).
        // Without this, a first-cycle user would end her period and see no change at all on Cycle.
        val state = HomeUiState(
            loading = false, hasAnyData = true, cycleDay = 4,
            bleedingToday = BleedingToday.ENDED_TODAY,
            currentPeriodId = 1L, todayFlow = null,
            todayEpochDay = today, prediction = null, phase = null,
        )
        setCycleContent(state)

        rule.onNodeWithContentDescription("Period ended today", substring = true).assertExists()
        rule.onNodeWithContentDescription("on your period", substring = true).assertDoesNotExist()
        rule.onNodeWithContentDescription("Still learning", substring = true).assertExists()
    }

    @Test
    fun onAMaskingMethod_theCloseOutSaysBleeding_neverPeriod() {
        // E1 / §B.2: on a hormonal method the bleed is a WITHDRAWAL or breakthrough bleed, not
        // menstruation, so the close-out must be relabelled — the convention the Insights copy already
        // follows. Without this the string `home_phase_bleeding_ended` has no rendering coverage at all
        // and a mis-wired label arm would ship green.
        val state = HomeUiState(
            loading = false, hasAnyData = true, cycleDay = 5,
            bleedingToday = BleedingToday.ENDED_TODAY,
            currentPeriodId = 1L, todayFlow = null,
            todayEpochDay = today, prediction = null,
            // E6: a masking method charts no ovarian phases, so `phase` is null here.
            phase = null,
            masksMenstruation = true,
        )
        setCycleContent(state)

        rule.onNodeWithContentDescription("Bleeding ended today", substring = true).assertExists()
        rule.onNodeWithContentDescription("Period ended", substring = true).assertDoesNotExist()
        rule.onNodeWithContentDescription("on your period", substring = true).assertDoesNotExist()
    }

    @Test
    fun periodEndedToday_afterALongBleed_readsAsRunningLong_notAsStillBleeding() {
        // Closing out a bleed that outran the expected cycle length lands the centre on "running long"
        // the same day. The pairing is honest — the phase line says the bleed ended, the centre says the
        // NEXT one is overdue — and this pins that the sub-state is chosen from the prediction dates
        // (which only the composable does) rather than from the bleeding state.
        val pred = NextPeriodPrediction(
            likelyStartEpochDay = today - 5, earliestStartEpochDay = today - 8, latestStartEpochDay = today - 3,
            confidence = PredictionConfidence.MODERATE, basedOnCycleCount = 6, expectedCycleLengthDays = 28,
            reason = PredictionReason.REGULAR,
        )
        val state = HomeUiState(
            loading = false, hasAnyData = true, cycleDay = 33,
            bleedingToday = BleedingToday.ENDED_TODAY,
            currentPeriodId = 1L, todayFlow = null,
            todayEpochDay = today, prediction = pred,
            phase = CyclePhaseCalculator.estimate(33, true, 28),
        )
        setCycleContent(state)

        rule.onNodeWithContentDescription("Period ended today", substring = true).assertExists()
        rule.onNodeWithContentDescription("past Sable's estimate", substring = true).assertExists()
        rule.onNodeWithContentDescription("on your period", substring = true).assertDoesNotExist()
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
            loading = false, hasAnyData = true, cycleDay = 28, bleedingToday = BleedingToday.NONE,
            currentPeriodId = null, todayFlow = null,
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
            loading = false, hasAnyData = true, cycleDay = 33, bleedingToday = BleedingToday.NONE,
            currentPeriodId = null, todayFlow = null,
            todayEpochDay = today, prediction = pred, phase = CyclePhaseCalculator.estimate(33, false, 28),
        )
        setCycleContent(state)
        rule.onNodeWithContentDescription("past Sable's estimate", substring = true).assertExists()
        // The §B.3 clarifier specifically — "estimate" alone now matches both footnotes.
        rule.onNodeWithText("your cycle can vary", substring = true).assertExists()
    }

    @Test
    fun anEstimateFromAnOvulationSign_carriesTheContraceptionCaution_withoutFertileDays() {
        val pred = NextPeriodPrediction(
            likelyStartEpochDay = today + 13, earliestStartEpochDay = today + 10, latestStartEpochDay = today + 16,
            confidence = PredictionConfidence.MODERATE, basedOnCycleCount = 6, expectedCycleLengthDays = 30,
            reason = PredictionReason.OVULATION_SIGN, ovulationSignLogged = true,
        )
        setCycleContent(HomeUiState.loading(today).copy(loading = false, hasAnyData = true, cycleDay = 17, prediction = pred))
        rule.onNodeWithText("can be used to prevent pregnancy", substring = true).assertExists()
        rule.onNodeWithText("Based on your ovulation sign", substring = true).assertExists()
    }

    @Test
    fun runningLong_withAWindowThatMovedOn_countsFromTheFirstEstimate_andGivesTheNewOne() {
        val pred = NextPeriodPrediction(
            likelyStartEpochDay = today + 2, earliestStartEpochDay = today, latestStartEpochDay = today + 6,
            confidence = PredictionConfidence.LOW, basedOnCycleCount = 6, expectedCycleLengthDays = 28,
            reason = PredictionReason.RUNNING_LONG, expectedStartEpochDay = today - 5,
        )
        setCycleContent(
            HomeUiState.loading(today).copy(loading = false, hasAnyData = true, cycleDay = 34, prediction = pred),
        )
        rule.onNodeWithContentDescription("5 days past Sable's estimate", substring = true).assertExists()
        rule.onNodeWithText("If this is just a long cycle, likely within 6 days", substring = true).assertExists()
    }

    @Test
    fun noPredictionState_describesStillLearning() {
        val state = HomeUiState(
            loading = false, hasAnyData = true, cycleDay = 4, bleedingToday = BleedingToday.NONE,
            currentPeriodId = null, todayFlow = null,
            todayEpochDay = today, prediction = null, phase = null,
        )
        setCycleContent(state)

        rule.onNodeWithContentDescription("Still learning", substring = true).assertExists()
    }
}
