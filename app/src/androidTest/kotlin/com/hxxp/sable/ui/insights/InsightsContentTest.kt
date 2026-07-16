package com.hxxp.sable.ui.insights

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.hxxp.sable.data.db.entity.FlowIntensity
import com.hxxp.sable.data.db.entity.FlowLogEntity
import com.hxxp.sable.data.db.entity.PeriodEntity
import com.hxxp.sable.domain.cycle.CycleFlagEngine
import com.hxxp.sable.domain.cycle.CycleHistoryCalculator
import com.hxxp.sable.domain.cycle.FlowHistoryCalculator
import com.hxxp.sable.domain.prediction.NextPeriodPrediction
import com.hxxp.sable.domain.prediction.PredictionConfidence
import com.hxxp.sable.domain.prediction.PredictionReason
import com.hxxp.sable.ui.theme.SableTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Behaviour coverage for the Insights content (Phase 0/1.1): the honest empty state, the "typical cycle"
 * summary with an actual value + a regularity read-out + a "still learning" duration placeholder, and the
 * contraception masking note. Renders [InsightsContent] directly with a constructed state (no ViewModel).
 */
@RunWith(AndroidJUnit4::class)
class InsightsContentTest {

    @get:Rule
    val rule = createComposeRule()

    private fun p(start: Long, end: Long? = null) =
        PeriodEntity(startDate = start, endDate = end, createdAt = 0L, updatedAt = 0L)

    private fun f(date: Long, intensity: FlowIntensity) =
        FlowLogEntity(date = date, intensityCode = intensity.code, createdAt = 0L, updatedAt = 0L)

    private fun state(
        periods: List<PeriodEntity>,
        masking: Boolean = false,
        flow: List<FlowLogEntity> = emptyList(),
    ): InsightsUiState {
        val h = CycleHistoryCalculator.compute(periods, todayEpochDay = 60L, ageYears = 30)
        val fh = FlowHistoryCalculator.compute(flow, periods)
        return InsightsUiState(
            loading = false, hasAnyData = h.hasAnyData, history = h, maskingActive = masking,
            flowHistory = fh, todayEpochDay = 60L,
        )
    }

    @Test
    fun noData_showsHonestInvite() {
        rule.setContent { SableTheme { InsightsContent(state(emptyList())) } }
        rule.onNodeWithText("patterns show up here", substring = true).assertExists()
    }

    @Test
    fun withData_showsTypicalCycleSummary() {
        // lengths 28, 30, 28 → variation 2 (regular at age 30), median 28; ≥3 cycles so the verdict shows;
        // no end dates → duration still-learning.
        rule.setContent { SableTheme { InsightsContent(state(listOf(p(0), p(28), p(58), p(86)))) } }
        rule.onNodeWithText("Your typical cycle").assertExists()
        rule.onNodeWithText("28 days", substring = true).assertExists()
        rule.onNodeWithText("Steady", substring = true).assertExists()
        rule.onNodeWithText("Log a period", substring = true).assertExists() // duration still-learning
    }

    @Test
    fun twoCycles_holdsRegularityVerdict() {
        // Only 2 completed cycles → regularity stays "still learning" (a two-cycle spread is too thin).
        rule.setContent { SableTheme { InsightsContent(state(listOf(p(0), p(28), p(58)))) } }
        rule.onNodeWithText("Your typical cycle").assertExists()
        rule.onNodeWithText("A few more cycles", substring = true).assertExists()
    }

    @Test
    fun enoughData_showsTrendChartTakeaways() {
        // 4 starts (lengths 28,32,28) + 4 end-dated periods → both trend charts render with a spread.
        val h = CycleHistoryCalculator.compute(
            listOf(p(0, 4), p(28, 33), p(60, 65), p(88, 93)), todayEpochDay = 130L, ageYears = 30,
        )
        rule.setContent { SableTheme { InsightsContent(InsightsUiState(false, h.hasAnyData, h, false, todayEpochDay = 130L)) } }
        rule.onNodeWithText("Your recent cycles have run", substring = true).assertExists()
        rule.onNodeWithText("Your periods have lasted", substring = true).assertExists()
    }

    @Test
    fun viewAsTable_revealsTheDataTable() {
        val h = CycleHistoryCalculator.compute(
            listOf(p(0, 4), p(28, 33), p(60, 65), p(88, 93)), todayEpochDay = 130L, ageYears = 30,
        )
        rule.setContent { SableTheme { InsightsContent(InsightsUiState(false, h.hasAnyData, h, false, todayEpochDay = 130L)) } }
        rule.onAllNodesWithText("View as table").onFirst().performScrollTo().performClick()
        rule.onNodeWithText("When").assertExists() // the table's date-column header
    }

    @Test
    fun hormonalMethod_showsMaskingNote() {
        rule.setContent { SableTheme { InsightsContent(state(listOf(p(0), p(28), p(58), p(86)), masking = true)) } }
        rule.onNodeWithText("hormonal method", substring = true).assertExists()
    }

    // Flow peaks: cycle 1 [0,28) MEDIUM, cycle 2 [28,58) HEAVY, cycle 3 [58,86) MEDIUM → typical MEDIUM.
    private val flowFixture = listOf(f(1, FlowIntensity.MEDIUM), f(29, FlowIntensity.HEAVY), f(59, FlowIntensity.MEDIUM))

    @Test
    fun flowLogged_showsTypicalFlowTile() {
        rule.setContent { SableTheme { InsightsContent(state(listOf(p(0), p(28), p(58), p(86)), flow = flowFixture)) } }
        rule.onNodeWithText("Typical flow").assertExists()
    }

    @Test
    fun enoughFlow_showsFlowTrendTakeaway() {
        rule.setContent { SableTheme { InsightsContent(state(listOf(p(0), p(28), p(58), p(86)), flow = flowFixture)) } }
        rule.onNodeWithText("Your heaviest days have ranged from", substring = true).assertExists()
    }

    /** Builds state through the REAL flag engine so the rendered copy matches what actually trips. */
    private fun flagState(periods: List<PeriodEntity>, masking: Boolean = false, age: Int? = 30): InsightsUiState {
        val h = CycleHistoryCalculator.compute(periods, todayEpochDay = 200L, ageYears = age)
        val flags = CycleFlagEngine.evaluate(h, windowStartEpochDay = 0L, ageYears = age, maskingActive = masking)
        return InsightsUiState(
            loading = false, hasAnyData = h.hasAnyData, history = h, maskingActive = masking,
            flags = flags, todayEpochDay = 200L,
        )
    }

    @Test
    fun persistentPattern_showsFlagWithWhyAndClinicianNudge() {
        // Lengths 20, 20, 20 → a majority of short cycles → the CYCLE_SHORT flag.
        rule.setContent { SableTheme { InsightsContent(flagState(listOf(p(0), p(20), p(40), p(60)))) } }
        rule.onNodeWithText("Worth mentioning").assertExists()
        rule.onNodeWithText("coming closer together", substring = true).assertExists()
        rule.onNodeWithText("shorter than 24 days", substring = true).assertExists() // the "why", from the rule
        rule.onNodeWithText("Consider mentioning this to a clinician.").assertExists() // guardrail #5
    }

    @Test
    fun healthyUser_showsNoFlagSection() {
        // Lengths 28, 28, 28 — nothing to raise. The section must not render at all.
        rule.setContent { SableTheme { InsightsContent(flagState(listOf(p(0), p(28), p(56), p(84)))) } }
        rule.onNodeWithText("Worth mentioning").assertDoesNotExist()
        rule.onNodeWithText("Consider mentioning this to a clinician.").assertDoesNotExist()
    }

    @Test
    fun hormonalMethod_suppressesTimingFlag() {
        // The same short-cycle history, but on a hormonal method the timing is method-driven → no flag.
        rule.setContent {
            SableTheme { InsightsContent(flagState(listOf(p(0), p(20), p(40), p(60)), masking = true)) }
        }
        rule.onNodeWithText("coming closer together", substring = true).assertDoesNotExist()
    }

    @Test
    fun hormonalMethod_relabelsTheProlongedFlag_asBleedingNotPeriods() {
        // Duration is the ONE flag that still fires on a hormonal method. Bleeding on a method is a
        // withdrawal bleed, so calling it a "period" would contradict the masking note directly above it.
        // (End dates are essential here — without them no duration flag exists and this path never runs.)
        val periods = listOf(p(0, 9), p(28, 37), p(56, 65))
        rule.setContent { SableTheme { InsightsContent(flagState(periods, masking = true)) } }
        rule.onNodeWithText("Your bleeding has been lasting a while").assertExists()
        rule.onNodeWithText("Your periods have been lasting a while").assertDoesNotExist()
    }

    @Test
    fun offAHormonalMethod_theProlongedFlagSaysPeriods() {
        val periods = listOf(p(0, 9), p(28, 37), p(56, 65))
        rule.setContent { SableTheme { InsightsContent(flagState(periods, masking = false)) } }
        rule.onNodeWithText("Your periods have been lasting a while").assertExists()
        rule.onNodeWithText("Your bleeding has been lasting a while").assertDoesNotExist()
    }

    // ── Forward forecast (Phase 3.1) ───────────────────────────────────────────────────────────────

    /**
     * Confidence defaults to MODERATE, not HIGH: the engine never pairs HIGH with STILL_LEARNING or
     * IRREGULAR, and a fixture encoding an engine-impossible state can hide real defects.
     */
    private fun pred(
        earliest: Long = 98L,
        likely: Long = 100L,
        latest: Long = 102L,
        basedOn: Int = 8,
        reason: PredictionReason = PredictionReason.REGULAR,
        confidence: PredictionConfidence = PredictionConfidence.MODERATE,
    ) = NextPeriodPrediction(
        likelyStartEpochDay = likely,
        earliestStartEpochDay = earliest,
        latestStartEpochDay = latest,
        confidence = confidence,
        basedOnCycleCount = basedOn,
        expectedCycleLengthDays = 28,
        reason = reason,
    )

    private fun forecastState(
        prediction: NextPeriodPrediction?,
        today: Long = 90L,
        masking: Boolean = false,
        periods: List<PeriodEntity> = listOf(p(0), p(28), p(56)),
    ): InsightsUiState {
        val h = CycleHistoryCalculator.compute(periods, todayEpochDay = today, ageYears = 30)
        return InsightsUiState(
            loading = false, hasAnyData = h.hasAnyData, history = h, maskingActive = masking,
            prediction = prediction, todayEpochDay = today,
        )
    }

    @Test
    fun forecast_showsADateWindow_neverASingleDate() {
        rule.setContent { SableTheme { InsightsContent(forecastState(pred())) } }
        rule.onNodeWithText("What's likely next").assertExists()
        rule.onNodeWithText("is likely to start between", substring = true).assertExists()
    }

    @Test
    fun forecast_explainsWhyTheWindowIsThatWide() {
        // The engine's PredictionReason — computed all along, surfaced here for the first time.
        rule.setContent { SableTheme { InsightsContent(forecastState(pred(reason = PredictionReason.REGULAR))) } }
        rule.onNodeWithText("have been very consistent", substring = true).assertExists()
    }

    @Test
    fun forecast_wideBandIsExplainedWithoutBlamingTheUser() {
        rule.setContent {
            SableTheme { InsightsContent(forecastState(pred(earliest = 92L, latest = 112L, reason = PredictionReason.IRREGULAR))) }
        }
        rule.onNodeWithText("deliberately wide", substring = true).assertExists()
        rule.onNodeWithText("not something you did wrong", substring = true).assertExists()
    }

    @Test
    fun forecast_stillLearning_saysTheWindowNarrowsWithMoreData() {
        rule.setContent {
            SableTheme { InsightsContent(forecastState(pred(basedOn = 2, reason = PredictionReason.STILL_LEARNING))) }
        }
        rule.onNodeWithText("still learning your pattern", substring = true).assertExists()
    }

    @Test
    fun forecast_howWePredict_disclosesTheHonestAccuracyCeiling() {
        rule.setContent { SableTheme { InsightsContent(forecastState(pred())) } }
        rule.onNodeWithText("How Sable predicts this").performScrollTo().performClick()
        // The ~1.5-2 day RMSE ceiling, in plain words — the UI must never imply better (SCIENCE §1.3).
        rule.onNodeWithText("within a couple of days", substring = true).assertExists()
    }

    @Test
    fun forecast_passedWindow_saysSoWithoutAccusingTheUser() {
        // today (200) is past the window (98..102): stating it as still-coming would be false.
        rule.setContent { SableTheme { InsightsContent(forecastState(pred(), today = 200L)) } }
        rule.onNodeWithText("That window has passed", substring = true).assertExists()
        rule.onNodeWithText("late", substring = true).assertDoesNotExist() // never "you're late"
    }

    @Test
    fun forecast_onAHormonalMethod_saysBleedNotPeriod() {
        rule.setContent { SableTheme { InsightsContent(forecastState(pred(), masking = true)) } }
        rule.onNodeWithText("Your next bleed is likely", substring = true).assertExists()
        rule.onNodeWithText("Your next period is likely", substring = true).assertDoesNotExist()
    }

    @Test
    fun noPrediction_showsNoForecastCard() {
        rule.setContent { SableTheme { InsightsContent(forecastState(null)) } }
        rule.onNodeWithText("What's likely next").assertDoesNotExist()
    }

    @Test
    fun forecast_alwaysShowsTheConfidenceTier_notJustTheReason() {
        // SCIENCE §1 requires a VISIBLE confidence level beside the range. The reason is not a stand-in:
        // the engine pairs reason=REGULAR with confidence=MODERATE at n=4, so a card showing only the
        // reason would imply more certainty than the engine actually holds.
        rule.setContent {
            SableTheme {
                InsightsContent(
                    forecastState(pred(reason = PredictionReason.REGULAR, confidence = PredictionConfidence.MODERATE)),
                )
            }
        }
        rule.onNodeWithText("Confidence: moderate.").assertExists()
    }

    @Test
    fun forecast_lowConfidence_saysMoreHistoryWillFirmItUp() {
        rule.setContent {
            SableTheme {
                InsightsContent(
                    forecastState(pred(basedOn = 2, reason = PredictionReason.STILL_LEARNING, confidence = PredictionConfidence.LOW)),
                )
            }
        }
        rule.onNodeWithText("still building", substring = true).assertExists()
    }

    @Test
    fun forecast_highConfidence_saysHigh() {
        rule.setContent {
            SableTheme { InsightsContent(forecastState(pred(confidence = PredictionConfidence.HIGH))) }
        }
        rule.onNodeWithText("Confidence: high.").assertExists()
    }

    @Test
    fun forecast_somewhatVariable_explainsTheSpan() {
        rule.setContent {
            SableTheme { InsightsContent(forecastState(pred(reason = PredictionReason.SOMEWHAT_VARIABLE))) }
        }
        rule.onNodeWithText("vary by a few days", substring = true).assertExists()
    }

    @Test
    fun forecast_lifestageReason_doesNotCallTheUserIrregular() {
        rule.setContent {
            SableTheme { InsightsContent(forecastState(pred(reason = PredictionReason.LIFESTAGE_VARIABLE))) }
        }
        rule.onNodeWithText("at your stage of life", substring = true).assertExists()
    }

    @Test
    fun forecast_singleCycle_usesTheSingularWording() {
        rule.setContent {
            SableTheme {
                InsightsContent(forecastState(pred(basedOn = 1, reason = PredictionReason.STILL_LEARNING, confidence = PredictionConfidence.LOW)))
            }
        }
        rule.onNodeWithText("last 1 cycle,", substring = true).assertExists() // not "1 cycles"
    }

    @Test
    fun forecast_whilePriorDominates_warnsTheWindowMaySitOffYourPattern() {
        // n=3 fires reason=REGULAR, but the population prior still holds ~57% of the estimate — enough to
        // drag the window several days off a consistently long- or short-cycled user. The band is built
        // from variance and cannot express that, so the card must say it.
        rule.setContent {
            SableTheme { InsightsContent(forecastState(pred(basedOn = 3, reason = PredictionReason.REGULAR))) }
        }
        rule.onNodeWithText("may sit a few days off your own pattern", substring = true).assertExists()
    }

    @Test
    fun forecast_withEnoughHistory_dropsThePriorWarning() {
        // Past the shrinkage constant the user's own history leads, so the count-based caveat must not
        // linger — the window here sits ON her own 28-day pattern, so nothing needs disclosing.
        rule.setContent {
            SableTheme { InsightsContent(forecastState(pred(basedOn = 8, reason = PredictionReason.REGULAR))) }
        }
        rule.onNodeWithText("may sit a few days off your own pattern", substring = true).assertDoesNotExist()
        rule.onNodeWithText("hasn't leaned fully onto your own pattern", substring = true).assertDoesNotExist()
    }

    @Test
    fun forecast_regularLongCycledUser_isToldTheWindowSitsOffHerPattern() {
        // THE case the count gate misses: six consistent 36-day cycles. The prior drags the estimate to
        // ~33, so the window (±2) never contains her real date — while reason=REGULAR and confidence=HIGH
        // claim the opposite, and the summary card directly above says "Typical cycle length: 36 days".
        // She did nothing unusual; without this note the screen contradicts itself in her field of view.
        val sixLongCycles = listOf(p(0), p(36), p(72), p(108), p(144), p(180), p(216))
        rule.setContent {
            SableTheme {
                InsightsContent(
                    forecastState(
                        pred(
                            earliest = 249L, likely = 251L, latest = 253L, // engine centre ~33d, not her 36
                            basedOn = 6,
                            reason = PredictionReason.REGULAR,
                            confidence = PredictionConfidence.HIGH,
                        ),
                        today = 220L,
                        periods = sixLongCycles,
                    ),
                )
            }
        }
        rule.onNodeWithText("typically run 36 days", substring = true).assertExists()
        rule.onNodeWithText("hasn't leaned fully onto your own pattern", substring = true).assertExists()
        // And it must NOT borrow the prior-note wording, which would overclaim at n=6 (prior is ~40%).
        rule.onNodeWithText("leaning at least as much", substring = true).assertDoesNotExist()
    }

    @Test
    fun forecast_neverClaimsTheBandIsAtItsHonestFloor() {
        // The band's width can't account for the prior's pull on its centre, so no copy may assert the
        // window is as narrow as Sable will honestly go.
        rule.setContent {
            SableTheme { InsightsContent(forecastState(pred(basedOn = 12, reason = PredictionReason.REGULAR))) }
        }
        rule.onNodeWithText("as narrow as", substring = true).assertDoesNotExist()
    }

    @Test
    fun forecast_liveWindow_doesNotShowThePassedNote() {
        // The negative direction of the passed-window branch — without this only the positive is pinned.
        rule.setContent { SableTheme { InsightsContent(forecastState(pred(), today = 90L)) } }
        rule.onNodeWithText("That window has passed", substring = true).assertDoesNotExist()
        rule.onNodeWithText("is likely to start between", substring = true).assertExists()
    }

    @Test
    fun forecast_onTheLastDayOfTheWindow_isStillLive() {
        // Boundary: today == latest must still count as live (the window is inclusive). This is the case
        // most likely to regress, and it matches the Cycle wheel's own comparator exactly.
        rule.setContent { SableTheme { InsightsContent(forecastState(pred(), today = 102L)) } }
        rule.onNodeWithText("That window has passed", substring = true).assertDoesNotExist()
        rule.onNodeWithText("is likely to start between", substring = true).assertExists()
    }

    @Test
    fun forecast_passedWindow_usesPastTense_notAFutureClaimAboutPastDates() {
        rule.setContent { SableTheme { InsightsContent(forecastState(pred(), today = 200L)) } }
        rule.onNodeWithText("Sable expected your period between", substring = true).assertExists()
        rule.onNodeWithText("is likely to start between", substring = true).assertDoesNotExist()
    }

    @Test
    fun forecast_onAHormonalMethod_theReasonMakesNoRegularityVerdict() {
        // The engine's REGULAR reason would say "your cycles have been very consistent" — a regularity
        // verdict Sable refuses to make from method-driven bleeding (the flag engine suppresses that very
        // axis, and the masking note says it may not apply). It must collapse to the neutral wording.
        rule.setContent {
            SableTheme { InsightsContent(forecastState(pred(reason = PredictionReason.REGULAR), masking = true)) }
        }
        rule.onNodeWithText("doesn't read a cycle pattern", substring = true).assertExists()
        rule.onNodeWithText("very consistent", substring = true).assertDoesNotExist()
    }

    @Test
    fun forecast_onAHormonalMethod_suppressesTheLifeStageRead() {
        // E6 gates life-stage reads off method-driven bleeding outright.
        rule.setContent {
            SableTheme {
                InsightsContent(forecastState(pred(reason = PredictionReason.LIFESTAGE_VARIABLE), masking = true))
            }
        }
        // Paired with a positive assertion so the absence can't pass vacuously on a card that never rendered.
        rule.onNodeWithText("doesn't read a cycle pattern", substring = true).assertExists()
        rule.onNodeWithText("at your stage of life", substring = true).assertDoesNotExist()
    }

    @Test
    fun forecast_passedWindowOnAHormonalMethod_isBothPastTenseAndRelabelled() {
        // The 4th branch of the range `when` — passed AND masked — which no other test reaches.
        rule.setContent { SableTheme { InsightsContent(forecastState(pred(), today = 200L, masking = true)) } }
        rule.onNodeWithText("Sable expected your bleeding between", substring = true).assertExists()
        rule.onNodeWithText("Sable expected your period between", substring = true).assertDoesNotExist()
    }

    @Test
    fun flowChart_viewAsTable_revealsHeaviestDayColumn() {
        rule.setContent { SableTheme { InsightsContent(state(listOf(p(0), p(28), p(58), p(86)), flow = flowFixture)) } }
        // The flow chart is the last trend card → its "View as table" toggle is the last one; scroll it
        // into view first (the taller 4-tile summary can push it below the fold).
        rule.onAllNodesWithText("View as table").onLast().performScrollTo().performClick()
        rule.onNodeWithText("Peak flow").assertExists() // the flow table's value-column header
    }
}
