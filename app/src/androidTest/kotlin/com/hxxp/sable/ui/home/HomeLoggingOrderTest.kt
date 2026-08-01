package com.hxxp.sable.ui.home

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.hxxp.sable.domain.cycle.BleedingToday
import com.hxxp.sable.ui.theme.SableTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Pins the one thing the feature request states as a POSITION rather than a behaviour: the colour and
 * texture selectors sit **below** "Today's flow" on the daily-entry screen.
 *
 * Every other test in the suite would still pass if the two sections were moved to the bottom of Today,
 * to a different screen, or deleted from [HomeScreen] entirely — they render the sections standalone.
 * This one composes the real logging block and compares laid-out bounds.
 */
@RunWith(AndroidJUnit4::class)
class HomeLoggingOrderTest {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun appearanceSectionsSitBelowTodaysFlow_inColourThenTextureOrder() {
        rule.setContent {
            SableTheme {
                PeriodLoggingSections(
                    bleedingToday = BleedingToday.NONE,
                    flow = null,
                    appearanceSelected = emptySet(),
                    onStarted = {},
                    onEnded = {},
                    onReopen = {},
                    onSelectFlow = {},
                    onClearFlow = {},
                    onToggleAppearance = {},
                )
            }
        }

        val flowTop = rule.onNodeWithText("Today’s flow").getUnclippedBoundsInRoot().top
        val colorTop = rule.onNodeWithText("Flow color").getUnclippedBoundsInRoot().top
        val textureTop = rule.onNodeWithText("Flow texture").getUnclippedBoundsInRoot().top

        assertTrue("Flow color must sit below Today's flow (flow=$flowTop, color=$colorTop)", colorTop > flowTop)
        assertTrue("Flow texture must sit below Flow color (color=$colorTop, texture=$textureTop)", textureTop > colorTop)
    }

    @Test
    fun theLoggingBlockStillLeadsWithTheOneTapPeriodAction() {
        // Guards the other half of the ordering: the primary action must not get pushed down by the two
        // new optional sections (UX-UI-GUIDE §0.3 — the most frequent action stays one tap from the top).
        rule.setContent {
            SableTheme {
                PeriodLoggingSections(
                    bleedingToday = BleedingToday.NONE,
                    flow = null,
                    appearanceSelected = emptySet(),
                    onStarted = {},
                    onEnded = {},
                    onReopen = {},
                    onSelectFlow = {},
                    onClearFlow = {},
                    onToggleAppearance = {},
                )
            }
        }

        val actionTop = rule.onNodeWithText("Period started today").getUnclippedBoundsInRoot().top
        val flowTop = rule.onNodeWithText("Today’s flow").getUnclippedBoundsInRoot().top

        rule.onNodeWithText("Period started today").assertIsDisplayed()
        assertTrue("the period action must stay above the flow sections", actionTop < flowTop)
    }
}
