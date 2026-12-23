package com.hxxp.sable.ui.insights

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.hxxp.sable.data.db.entity.ContraceptionType
import com.hxxp.sable.data.db.entity.FlowIntensity
import com.hxxp.sable.data.db.entity.FlowLogEntity
import com.hxxp.sable.data.db.entity.PackSchedule
import com.hxxp.sable.data.db.entity.PeriodEntity
import com.hxxp.sable.data.db.entity.TrackerOption
import com.hxxp.sable.domain.contraception.ContraceptionTimeline
import com.hxxp.sable.domain.contraception.ContraceptionUse
import com.hxxp.sable.domain.cycle.CycleFlagEngine
import com.hxxp.sable.domain.cycle.CycleHistoryCalculator
import com.hxxp.sable.domain.cycle.FlowHistoryCalculator
import com.hxxp.sable.domain.prediction.CycleForecast
import com.hxxp.sable.domain.prediction.MissedBleedAdvice
import com.hxxp.sable.domain.prediction.NextPeriodPrediction
import com.hxxp.sable.domain.prediction.NoForecast
import com.hxxp.sable.domain.prediction.PredictionConfidence
import com.hxxp.sable.domain.prediction.PredictionReason
import com.hxxp.sable.domain.prediction.PredictionTrackRecord
import com.hxxp.sable.domain.tracker.PatternTiming
import com.hxxp.sable.domain.tracker.SymptomPattern
import com.hxxp.sable.domain.tracker.SymptomPatternReport
import com.hxxp.sable.ui.theme.SableTheme
import org.junit.Assert.assertFalse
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

    private fun showPatterns(report: SymptomPatternReport, masking: Boolean = false) = rule.setContent {
        SableTheme { InsightsContent(state(listOf(p(0), p(28)), masking = masking).copy(symptomPatterns = report)) }
    }

    @Test
    fun symptomPattern_showsBothCounts_andTheNotADiagnosisLine() {
        showPatterns(
            SymptomPatternReport(true, 6, listOf(SymptomPattern(TrackerOption.SYMPTOM_CRAMPS, PatternTiming.BEFORE_PERIOD, 5, 1, 6))),
        )
        rule.onNodeWithText("Around your period").performScrollTo().assertExists()
        rule.onNodeWithText("than on days 5 to 11, which Sable uses for comparison", substring = true).assertExists()
        rule.onNodeWithText("Based on the last 6 periods", substring = true).assertExists()
        rule.onNodeWithText("by chance", substring = true).assertExists()
        rule.onNodeWithText("early look", substring = true).assertDoesNotExist()
        rule.onNodeWithText("In the week before 5 of 6 periods", substring = true).assertExists()
        rule.onNodeWithText("On days 5 to 11, for comparison: 1 of 6", substring = true).assertExists()
        rule.onNodeWithText("not a cause or a diagnosis", substring = true).assertExists()
    }

    @Test
    fun symptomPattern_noPattern_isStatedAsCommon_withTheClinicianLine() {
        showPatterns(SymptomPatternReport(true, 4, emptyList()))
        rule.onNodeWithText("That's common.", substring = true).performScrollTo().assertExists()
        rule.onNodeWithText("consider mentioning them to a clinician", substring = true).assertExists()
        rule.onNodeWithText("Based on the last 4 periods", substring = true).assertExists()
    }

    @Test
    fun symptomPattern_tooFewCycles_showsProgress_notAnAnswer() {
        showPatterns(SymptomPatternReport(true, 1, emptyList()))
        rule.onNodeWithText("1 of 4 periods ready to compare", substring = true).performScrollTo().assertExists()
        rule.onNodeWithText("That's common", substring = true).assertDoesNotExist()
        rule.onNodeWithText("more than 3 days later aren't used", substring = true).assertExists()
    }

    @Test
    fun symptomPattern_onAHormonalMethod_saysBleed_neverPeriod() {
        showPatterns(
            SymptomPatternReport(true, 4, listOf(SymptomPattern(TrackerOption.SYMPTOM_CRAMPS, PatternTiming.DURING_PERIOD, 4, 0, 4))),
            masking = true,
        )
        rule.onNodeWithText("Around your bleeds").performScrollTo().assertExists()
        rule.onNodeWithText("In the first 4 days of 4 of 4 bleeds", substring = true).assertExists()
        rule.onNodeWithText("early look", substring = true).assertExists()
    }

    @Test
    fun symptomPattern_nothingEverLogged_showsNoCard() {
        showPatterns(SymptomPatternReport.EMPTY)
        rule.onNodeWithText("Around your period").assertDoesNotExist()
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
        rule.onNodeWithText("end-dated periods", substring = true).assertExists() // duration still-learning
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
        rule.onNodeWithText("Your cycles have run", substring = true).assertExists()
        rule.onNodeWithText("Your periods have lasted", substring = true).assertExists()
    }

    @Test
    fun charts_speakTheirCalendarSpan() {
        // The x-axis months drawn on the charts are canvas scaffolding, so their spoken twin must reach
        // TalkBack through EVERY chart's collapsed description ("Covering <month> to <month>.") — this
        // fixture renders exactly two charts (cycle + duration; no flow logged), so exactly two nodes.
        val h = CycleHistoryCalculator.compute(
            listOf(p(0, 4), p(28, 33), p(60, 65), p(88, 93)), todayEpochDay = 130L, ageYears = 30,
        )
        rule.setContent { SableTheme { InsightsContent(InsightsUiState(false, h.hasAnyData, h, false, todayEpochDay = 130L)) } }
        rule.onAllNodesWithContentDescription("Covering", substring = true).assertCountEquals(2)
    }

    @Test
    fun flowChart_speaksItsCalendarSpan() {
        // The flow bar chart's span goes through the same shared append — pinned with a flow-logged
        // fixture: exactly two charts render (cycle + flow; no end dates → no duration chart).
        rule.setContent { SableTheme { InsightsContent(state(listOf(p(0), p(28), p(58), p(86)), flow = flowFixture)) } }
        rule.onAllNodesWithContentDescription("Covering", substring = true).assertCountEquals(2)
    }

    @Test
    fun singleMonthChart_speaksOneCoveringMonth_notAFakeSpan() {
        // Both periods start in Jan 1970 → the honest spoken frame is one month ("Covering Jan 1970."),
        // never "Jan 1970 to Jan 1970" (a repeated month would fake a wider span). Only the duration
        // chart renders here (two end-dated periods but a single completed cycle).
        rule.setContent { SableTheme { InsightsContent(state(listOf(p(0, 4), p(20, 25)))) } }
        rule.onAllNodesWithContentDescription("Covering Jan 1970.", substring = true).assertCountEquals(1)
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

    @Test
    fun hormonalMethod_relabelsDurationSurfaces_asBleedingNotPeriods() {
        // E1: the masking note says the bleeding isn't a true period, so the duration tile + chart on the
        // same screen must not call it one.
        val periods = listOf(p(0, 9), p(28, 37), p(58, 67), p(86, 95))
        rule.setContent { SableTheme { InsightsContent(state(periods, masking = true)) } }
        rule.onNodeWithText("Typical bleeding length").assertExists()
        rule.onNodeWithText("Typical period length").assertDoesNotExist()
        rule.onNodeWithText("Bleeding length over time").assertExists()
        rule.onNodeWithText("Period length over time").assertDoesNotExist()
    }

    @Test
    fun singleCompletedCycle_holdsTheTypicalTiles_asStillLearning() {
        // One completed cycle is a data point, not a pattern — "Typical cycle length: 28 days" off n=1
        // would be quiet false precision. The tile keeps its invitation until two samples exist.
        rule.setContent { SableTheme { InsightsContent(state(listOf(p(0), p(28)))) } }
        rule.onNodeWithText("Log another period to see this").assertExists()
        rule.onNodeWithText("28 days", substring = true).assertDoesNotExist()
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

    // ── Doctor summary (Phase 5) ─────────────────────────────────────────────────────────────────────

    @Test
    fun doctorSummary_isFirstClass_andHonestAboutThePlaintextFile() {
        rule.setContent { SableTheme { InsightsContent(state(listOf(p(0), p(28), p(58), p(86)))) } }
        // ≤2 taps: the button is right on the page…
        rule.onNodeWithText("Create doctor summary").assertExists().performClick()
        // …and the FIRST thing shown is the plaintext-honesty dialog, before any file exists.
        rule.onNodeWithText("UNENCRYPTED", substring = true).assertExists()
        rule.onNodeWithText("leaves Sable's protection", substring = true).assertExists()
        rule.onNodeWithText("Cancel").performClick()
        rule.onNodeWithText("UNENCRYPTED", substring = true).assertDoesNotExist()
    }

    @Test
    fun doctorSummary_isNotOfferedBeforeAnyDataExists() {
        rule.setContent { SableTheme { InsightsContent(state(emptyList())) } }
        rule.onNodeWithText("Create doctor summary").assertDoesNotExist()
    }

    // ── HMB / anemia screen (Phase 2.4) — built through the REAL PbacCalculator ─────────────────────

    private fun hmbState(padCount: Int, masking: Boolean = false): InsightsUiState {
        val periods = listOf(p(0), p(28), p(56))
        val flow = listOf(
            FlowLogEntity(
                date = 2, intensityCode = FlowIntensity.HEAVY.code, productTypeCode = 1, // PAD
                productCount = padCount, createdAt = 0L, updatedAt = 0L,
            ),
        )
        val h = CycleHistoryCalculator.compute(periods, todayEpochDay = 60L, ageYears = 30)
        return InsightsUiState(
            loading = false, hasAnyData = h.hasAnyData, history = h, maskingActive = masking,
            hmbScore = com.hxxp.sable.domain.cycle.PbacCalculator.compute(flow, periods).lastOrNull(),
            todayEpochDay = 60L,
        )
    }

    @Test
    fun heavyCycle_showsTheHmbScreen_withScoreAndNudge() {
        // 6 fully-soaked pads on a HEAVY day = 120 > 100 → the gentle screen tier.
        rule.setContent { SableTheme { InsightsContent(hmbState(padCount = 6)) } }
        rule.onNodeWithText("Your flow has been on the heavy side").assertExists()
        rule.onNodeWithText("flow score of 120", substring = true).assertExists() // no "at least": fully weighted
        rule.onNodeWithText("rough screen", substring = true).assertExists() // never a verdict
        rule.onNodeWithText("Consider mentioning this to a clinician.").assertExists()
        rule.onNodeWithText("run iron down", substring = true).assertDoesNotExist() // < 150: no iron line yet
    }

    @Test
    fun typicalCycle_showsNoHmbScreen() {
        // 4 soaked pads = 80 ≤ 100 → quiet (the common, healthy outcome).
        rule.setContent { SableTheme { InsightsContent(hmbState(padCount = 4)) } }
        rule.onNodeWithText("Your flow has been on the heavy side").assertDoesNotExist()
    }

    @Test
    fun anemiaTierOnAHormonalMethod_addsIronLine_andSaysBleeding() {
        // 8 soaked pads = 160 ≥ 150 → the stronger iron nudge; masked wording says "bleeding".
        rule.setContent { SableTheme { InsightsContent(hmbState(padCount = 8, masking = true)) } }
        rule.onNodeWithText("run iron down", substring = true).assertExists()
        rule.onNodeWithText("heavier-than-typical bleeding", substring = true).assertExists()
        rule.onNodeWithText("heavier-than-typical periods", substring = true).assertDoesNotExist()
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
            forecast = CycleForecast(prediction), todayEpochDay = today,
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
        rule.onNodeWithText("Your next withdrawal bleed is likely", substring = true).assertExists()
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
        rule.onNodeWithText("1 cycle Sable could measure", substring = true).assertExists() // not "1 cycles"
    }

    @Test
    fun forecast_onAHormonalMethod_suppressesTheShiftNote() {
        // "Your cycles overall have typically run N days" is a cycle-pattern read; under masking the
        // reason line above says Sable doesn't make one from method-driven bleeding, so it must not.
        val sixLongCycles = listOf(p(0), p(36), p(72), p(108), p(144), p(180), p(216))
        rule.setContent {
            SableTheme {
                InsightsContent(
                    forecastState(pred(earliest = 249L, likely = 251L, latest = 253L, basedOn = 6), today = 220L, masking = true, periods = sixLongCycles),
                )
            }
        }
        rule.onNodeWithText("doesn't read a cycle pattern", substring = true).assertExists()
        rule.onNodeWithText("leans on your most recent ones", substring = true).assertDoesNotExist()
    }

    @Test
    fun forecast_onPatternWindow_showsNoShiftNote() {
        // The window sits ON her own 28-day pattern (pred() default expectedCycleLengthDays = 28 matches
        // the 28-day fixture history), so there is no contradiction to disclose and no note may render.
        rule.setContent {
            SableTheme { InsightsContent(forecastState(pred(basedOn = 8, reason = PredictionReason.REGULAR))) }
        }
        rule.onNodeWithText("leans on your most recent ones", substring = true).assertDoesNotExist()
    }

    @Test
    fun forecast_windowOffHerTypicalLength_namesTheGapSheCanSee() {
        // The summary card says "Typical cycle length: 36 days" (median of all history) while the window
        // is centred off it — e.g. her pattern drifted and the engine correctly leans on recent cycles.
        // Without this note the same screen shows two contradicting numbers with no explanation.
        val sixLongCycles = listOf(p(0), p(36), p(72), p(108), p(144), p(180), p(216))
        rule.setContent {
            SableTheme {
                InsightsContent(
                    forecastState(
                        pred(
                            earliest = 249L, likely = 251L, latest = 253L, // gate input: expectedCycleLengthDays=28 vs her 36-day typical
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
        rule.onNodeWithText("leans on your most recent ones", substring = true).assertExists()
        // The note must not promise the window will move back toward the all-history number — in a
        // genuine drift case it correctly won't.
        rule.onNodeWithText("shifting toward you", substring = true).assertDoesNotExist()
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
    fun progestinOnlyMethod_replacesTheForecastWithTheHonestNote() {
        // R4/A5: no window can honestly exist on a progestin-only-class method — the card says why, and
        // makes clear irregular/absent bleeding is EXPECTED, not a problem. No dates, no countdown.
        val h = CycleHistoryCalculator.compute(listOf(p(0), p(28), p(56)), todayEpochDay = 60L, ageYears = 30)
        rule.setContent {
            SableTheme {
                InsightsContent(
                    InsightsUiState(
                        loading = false, hasAnyData = h.hasAnyData, history = h, maskingActive = true,
                        forecast = CycleForecast(null, NoForecast.METHOD_HAS_NO_RHYTHM), todayEpochDay = 60L,
                    ),
                )
            }
        }
        rule.onNodeWithText("What's likely next").assertExists()
        rule.onNodeWithText("won't guess a date", substring = true).assertExists()
        rule.onNodeWithText("that's expected", substring = true).assertExists()
        rule.onNodeWithText("likely to start between", substring = true).assertDoesNotExist()
    }

    private fun showForecast(prediction: NextPeriodPrediction, today: Long = 90L, change: InsightsUiState.() -> InsightsUiState = { this }) =
        rule.setContent { SableTheme { InsightsContent(forecastState(prediction, today = today).change()) } }

    private fun assertShown(text: String) = rule.onNodeWithText(text, substring = true).assertExists()

    @Test
    fun aCycleRunningLong_getsANewWindow_notAPassedOne() {
        val p = pred(earliest = 94, likely = 96, latest = 101, reason = PredictionReason.RUNNING_LONG, confidence = PredictionConfidence.LOW)
        showForecast(p.copy(expectedStartEpochDay = 84, firstExpectedByEpochDay = 88), today = 94) {
            copy(forecast = forecast.copy(missedBleedAdvice = MissedBleedAdvice.GENERAL))
        }
        assertShown("Sable first expected your period by")
        assertShown("If this is just a long cycle")
        assertShown("take a pregnancy test")
        assertShown("any day now")
        assertShown("it moves on each day")
        assertShown("low for this cycle")
        rule.onNodeWithText("That window has passed", substring = true).assertDoesNotExist()
        // The whole word: the advice says "a week later".
        rule.onAllNodesWithText("late", substring = true).fetchSemanticsNodes().forEach { node ->
            val text = node.config[SemanticsProperties.Text].joinToString(" ")
            assertFalse(text, Regex("\\blate\\b").containsMatchIn(text))
        }
    }

    @Test
    fun aPassedWindow_isLowForThisCycle_andKeepsTheCautionAfterASign() {
        val p = pred(confidence = PredictionConfidence.LOW).copy(ovulationSignLogged = true)
        showForecast(p, today = p.latestStartEpochDay + 20)
        assertShown("low for this cycle")
        assertShown("can be used to prevent pregnancy")
        rule.onNodeWithText("more history will firm this up", substring = true).assertDoesNotExist()
    }

    @Test
    fun aForecastFromAnOvulationSign_saysSo_andThatItIsNotContraception() {
        showForecast(pred(reason = PredictionReason.OVULATION_SIGN))
        assertShown("about two weeks after a positive test")
        assertShown("never a way to prevent pregnancy")
    }

    @Test
    fun howCloseWerePastEstimates_isShownOnceThereAreEnough() {
        var record by mutableStateOf(PredictionTrackRecord(2, 2, 1, 7))
        rule.setContent { SableTheme { InsightsContent(forecastState(pred()).copy(trackRecord = record)) } }
        rule.onNodeWithText("How close were past estimates?").assertDoesNotExist()
        rule.runOnUiThread { record = PredictionTrackRecord(8, 5, 2, 7) }
        rule.waitForIdle()
        assertShown("Of the last 8 periods Sable could check, 5 started inside")
        assertShown("Typically 2 days from the date")
        assertShown("typically 7 days wide")
    }

    @Test
    fun anEmergencyPill_showsWhenToTest_evenWithoutAForecast() {
        rule.setContent {
            SableTheme {
                InsightsContent(
                    forecastState(null).copy(
                        forecast = CycleForecast(null, NoForecast.STILL_LEARNING, emergencyPill = true, emergencyPillAdvice = true),
                        hasAnyData = false,
                    ),
                )
            }
        }
        rule.onNodeWithText("within 3 weeks of taking the pill", substring = true).assertExists()
    }

    @Test
    fun heavyBleedingOnANewCopperIud_saysThatIsCommonAtFirst_andOnlyThen() {
        var method by mutableStateOf(ContraceptionType.COPPER_IUD)
        rule.setContent {
            val timeline = ContraceptionTimeline(listOf(ContraceptionUse(1, method, null, -10L, null)), emptySet(), 60L)
            SableTheme { InsightsContent(hmbState(padCount = 6).copy(birthControl = timeline)) }
        }
        rule.onNodeWithText("months with a copper IUD", substring = true).assertExists()
        rule.runOnUiThread { method = ContraceptionType.OTHER }
        rule.waitForIdle()
        rule.onNodeWithText("months with a copper IUD", substring = true).assertDoesNotExist()
    }

    @Test
    fun missedBleedAdvice_isShownWithAnyForecastOrNone_andOnlyWhenItApplies() {
        val dated = CycleForecast(pred(reason = PredictionReason.PACK_SCHEDULE))
        var forecast by mutableStateOf(dated)
        var hasData by mutableStateOf(true)
        rule.setContent {
            SableTheme { InsightsContent(forecastState(null, masking = true).copy(forecast = forecast, hasAnyData = hasData)) }
        }
        rule.onNodeWithText("test after two missed in a row", substring = true).assertDoesNotExist()
        val monthly = MissedBleedAdvice.MONTHLY_PACK
        for (f in listOf(dated) + NoForecast.entries.filter { it != NoForecast.METHOD_HAS_NO_RHYTHM && it != NoForecast.NO_PLANNED_BREAK }
            .map { CycleForecast(null, it) }) {
            rule.runOnUiThread { forecast = f.copy(missedBleedAdvice = monthly) }
            rule.waitForIdle()
            rule.onNodeWithText("test after two missed in a row", substring = true).assertExists()
        }
        rule.runOnUiThread { hasData = false }
        rule.waitForIdle()
        rule.onNodeWithText("test after two missed in a row", substring = true).assertExists()
        rule.runOnUiThread { forecast = dated.copy(missedBleedAdvice = MissedBleedAdvice.EXTENDED_PACK) }
        rule.waitForIdle()
        rule.onNodeWithText("tell the clinician who prescribed it", substring = true).assertExists()
    }

    @Test
    fun prolongedBleedingOnANewMethod_saysThatIsCommonAtFirst() {
        val periods = (0L..4L).map { p(it * 28, it * 28 + 9) }
        val h = CycleHistoryCalculator.compute(periods, todayEpochDay = 130L, ageYears = 30)
        val pill = ContraceptionUse(1, ContraceptionType.COMBINED_PILL, PackSchedule.EXTENDED_84_7, -5L, null)
        rule.setContent {
            SableTheme {
                InsightsContent(
                    InsightsUiState(
                        loading = false, hasAnyData = true, history = h, maskingActive = true, todayEpochDay = 130L,
                        flags = CycleFlagEngine.evaluate(h, windowStartEpochDay = 0L, ageYears = 30, maskingActive = true),
                        birthControl = ContraceptionTimeline(listOf(pill), emptySet(), 130L),
                    ),
                )
            }
        }
        rule.onNodeWithText("months on a new method", substring = true).assertExists()
    }

    @Test
    fun forecast_beforeTheLikelyDay_staysUpcoming_matchingTheWheel() {
        // today = 99 sits inside the band (earliest 98) but BEFORE the likely day (100). The wheel still
        // shows a days-range there, so the card must too — the "any day now" flip happens at likely.
        rule.setContent { SableTheme { InsightsContent(forecastState(pred(), today = 99L)) } }
        rule.onNodeWithText("is likely to start between", substring = true).assertExists()
        rule.onNodeWithText("could start any day now", substring = true).assertDoesNotExist()
    }

    @Test
    fun forecast_insideTheWindow_saysAnyDayNow() {
        // 3.2: while today sits INSIDE the window (earliest ≤ today ≤ latest) the honest tense is "could
        // start any day now" — mirroring the Cycle wheel's straddle state, flipping at the same instants.
        rule.setContent { SableTheme { InsightsContent(forecastState(pred(), today = 100L)) } }
        rule.onNodeWithText("could start any day now", substring = true).assertExists()
        rule.onNodeWithText("is likely to start between", substring = true).assertDoesNotExist()
        rule.onNodeWithText("That window has passed", substring = true).assertDoesNotExist()
    }

    @Test
    fun forecast_onTheLastDayOfTheWindow_isStillOpen_notPassed() {
        // Boundary: today == latest is still inside the window (inclusive) — same comparator as the wheel.
        rule.setContent { SableTheme { InsightsContent(forecastState(pred(), today = 102L)) } }
        rule.onNodeWithText("That window has passed", substring = true).assertDoesNotExist()
        rule.onNodeWithText("could start any day now", substring = true).assertExists()
    }

    @Test
    fun forecast_mildlyLate_recentresWithHerOwnOdds_withoutTheUnloggedPrompt() {
        // Lengths 30, 26; today is 27 days since the last start, past a hand-built window ending at 81.
        // 1 of her 2 measured cycles had begun by day 27 → "about 5 in 10". 27 days is well under the
        // missed-log boundary (1.5 × 28 = 42), so the unlogged prompt must NOT appear yet.
        val periods = listOf(p(0), p(30), p(56))
        rule.setContent {
            SableTheme {
                InsightsContent(
                    forecastState(pred(earliest = 78L, likely = 80L, latest = 81L), today = 83L, periods = periods),
                )
            }
        }
        rule.onNodeWithText("5 in 10", substring = true).assertExists()
        rule.onNodeWithText("running a little longer than your usual", substring = true).assertExists()
        rule.onNodeWithText("late", substring = true).assertDoesNotExist() // never "you're late"
        rule.onNodeWithText("came and went unlogged", substring = true).assertDoesNotExist()
    }

    @Test
    fun forecast_farPast_offersTheUnloggedPromptAsHousekeeping() {
        // today = 200 → 144 days since the last start (56): every measured cycle had begun by now
        // ("every time" wording), and 144 ≥ 1.5 × 28 — the engine's own missed-log boundary — so the
        // gentle unlogged-period prompt appears.
        rule.setContent { SableTheme { InsightsContent(forecastState(pred(), today = 200L)) } }
        rule.onNodeWithText("had begun by this point every time", substring = true).assertExists()
        rule.onNodeWithText("came and went unlogged", substring = true).assertExists()
    }

    @Test
    fun forecast_farPastOnAHormonalMethod_hidesTheOddsButKeepsTheMaskedPrompt() {
        // The odds line is a cycle-pattern read → suppressed under masking; the housekeeping prompt
        // survives, relabelled ("a bleed").
        rule.setContent { SableTheme { InsightsContent(forecastState(pred(), today = 200L, masking = true)) } }
        rule.onNodeWithText("had begun by this point", substring = true).assertDoesNotExist()
        rule.onNodeWithText("If a bleed came and went unlogged", substring = true).assertExists()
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
        rule.onNodeWithText("Sable expected your withdrawal bleed between", substring = true).assertExists()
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
