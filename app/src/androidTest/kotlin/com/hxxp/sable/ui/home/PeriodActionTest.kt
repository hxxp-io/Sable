package com.hxxp.sable.ui.home

import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.hxxp.sable.domain.cycle.BleedingToday
import com.hxxp.sable.ui.theme.SableTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Pins the one-tap period affordance across all three [BleedingToday] states.
 *
 * The [BleedingToday.ENDED_TODAY] case is the important one, and it exists as a TRIPWIRE. The obvious
 * reading of "ending the period should close it out" is to make the end day report as not-bleeding at
 * the source. That change is silently destructive:
 *
 *   • it makes the ENDED_TODAY arm unreachable, so "Still going" — the ONLY way to undo a mistakenly
 *     logged end — disappears from the app entirely, breaking the very escape hatch the requirement
 *     asks to preserve ("unless the user re-opens/re-starts their period due to an error"); and
 *   • the user instead gets "Period started today", which calls `logPeriodStart(today)`. Because her
 *     period started days ago, no row starts today, so that INSERTS A SECOND PERIOD — splitting one
 *     cycle into two and corrupting every downstream cycle-length statistic, permanently.
 *
 * If a future change makes this test fail by way of the ENDED_TODAY case, the change is wrong; the
 * close-out belongs in the presentation layer (the cycle graphic's centre-state decision,
 * `wheelCenterStateOf`), not in the record.
 */
@RunWith(AndroidJUnit4::class)
class PeriodActionTest {

    @get:Rule
    val rule = createComposeRule()

    private fun setAction(state: BleedingToday) = rule.setContent {
        SableTheme {
            PeriodAction(bleedingToday = state, onStarted = {}, onEnded = {}, onReopen = {})
        }
    }

    @Test
    fun noBleedingToday_offersOnlyTheStartAction() {
        setAction(BleedingToday.NONE)
        rule.onNodeWithText("Period started today").assertExists().assertHasClickAction()
        rule.onNodeWithText("Still going").assertDoesNotExist()
        rule.onNodeWithText("Period ended today").assertDoesNotExist()
    }

    @Test
    fun bleedingInProgress_offersTheEndAction() {
        setAction(BleedingToday.IN_PROGRESS)
        rule.onNodeWithText("Period ended today").assertExists().assertHasClickAction()
        rule.onNodeWithText("Period started today").assertDoesNotExist()
        rule.onNodeWithText("Still going").assertDoesNotExist()
    }

    @Test
    fun endedToday_keepsTheReopenEscapeHatch_andNeverOffersToStartASecondPeriod() {
        setAction(BleedingToday.ENDED_TODAY)
        // The undo path must remain, on the same screen where she pressed "Period ended today".
        rule.onNodeWithText("Still going").assertExists().assertHasClickAction()
        rule.onNodeWithText("Ended today").assertExists()
        // The data-corrupting offer must NOT be here. See the class KDoc.
        rule.onNodeWithText("Period started today").assertDoesNotExist()
    }

    @Test
    fun theEndedTodayControlMeetsTheTouchTargetFloor() {
        // UX-UI-GUIDE.md §2 (non-negotiable): every interactive element ≥48dp. Called out for this arm
        // specifically because it is the only one using an OutlinedButton with its own heightIn — the
        // other two arms' 56dp floors are covered by the sibling tests below.
        setAction(BleedingToday.ENDED_TODAY)
        rule.onNodeWithText("Still going").assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun theEndControlMeetsTheTouchTargetFloor() {
        setAction(BleedingToday.IN_PROGRESS)
        rule.onNodeWithText("Period ended today").assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun theStartControlMeetsTheTouchTargetFloor() {
        setAction(BleedingToday.NONE)
        rule.onNodeWithText("Period started today").assertHeightIsAtLeast(48.dp)
    }
}
