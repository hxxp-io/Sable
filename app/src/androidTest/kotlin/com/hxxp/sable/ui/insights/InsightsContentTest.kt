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
import com.hxxp.sable.domain.cycle.CycleHistoryCalculator
import com.hxxp.sable.domain.cycle.FlowHistoryCalculator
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
            loading = false, hasAnyData = h.hasAnyData, history = h, maskingActive = masking, flowHistory = fh,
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
        rule.setContent { SableTheme { InsightsContent(InsightsUiState(false, h.hasAnyData, h, false)) } }
        rule.onNodeWithText("Your recent cycles have run", substring = true).assertExists()
        rule.onNodeWithText("Your periods have lasted", substring = true).assertExists()
    }

    @Test
    fun viewAsTable_revealsTheDataTable() {
        val h = CycleHistoryCalculator.compute(
            listOf(p(0, 4), p(28, 33), p(60, 65), p(88, 93)), todayEpochDay = 130L, ageYears = 30,
        )
        rule.setContent { SableTheme { InsightsContent(InsightsUiState(false, h.hasAnyData, h, false)) } }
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

    @Test
    fun flowChart_viewAsTable_revealsHeaviestDayColumn() {
        rule.setContent { SableTheme { InsightsContent(state(listOf(p(0), p(28), p(58), p(86)), flow = flowFixture)) } }
        // The flow chart is the last trend card → its "View as table" toggle is the last one; scroll it
        // into view first (the taller 4-tile summary can push it below the fold).
        rule.onAllNodesWithText("View as table").onLast().performScrollTo().performClick()
        rule.onNodeWithText("Peak flow").assertExists() // the flow table's value-column header
    }
}
