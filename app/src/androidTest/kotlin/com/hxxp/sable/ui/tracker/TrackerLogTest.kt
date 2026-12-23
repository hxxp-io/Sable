package com.hxxp.sable.ui.tracker

import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.hxxp.sable.data.db.entity.TrackerOption
import com.hxxp.sable.ui.theme.SableTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Behaviour coverage for the daily-tracker buttons (Tasks 2–4 surface; Task 5 sizing): tapping a chip
 * reports exactly that option, and the selected set is reflected as the chip's selected state. Renders
 * [TrackerLogContent] directly with a plain selection set (no ViewModel), which is why it is `internal`.
 */
@RunWith(AndroidJUnit4::class)
class TrackerLogTest {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun tappingAChip_reportsThatOption() {
        val toggled = mutableListOf<TrackerOption>()
        rule.setContent {
            SableTheme { TrackerLogContent(selected = emptySet(), onToggle = { toggled += it }) }
        }

        rule.onNodeWithText("Happy").performClick()

        assertEquals(listOf(TrackerOption.MOOD_HAPPY), toggled)
    }

    @Test
    fun anEmergencyPill_showsWhenToTest_whereItIsLogged() {
        var recent by mutableStateOf(true)
        rule.setContent {
            SableTheme {
                TrackerLogContent(
                    selected = setOf(TrackerOption.ACTIVITY_EMERGENCY_PILL), onToggle = {}, showEmergencyPillAdvice = recent,
                )
            }
        }
        rule.onNodeWithText("no bleed within 3 weeks", substring = true).assertExists()
        rule.runOnUiThread { recent = false }
        rule.waitForIdle()
        rule.onNodeWithText("no bleed within 3 weeks", substring = true).assertDoesNotExist()
    }

    @Test
    fun selectedOptions_areShownSelected() {
        rule.setContent {
            SableTheme { TrackerLogContent(selected = setOf(TrackerOption.MOOD_HAPPY), onToggle = {}) }
        }

        // The chip carries the selected state (its own confirmation — no snackbar); others do not.
        rule.onNodeWithText("Happy").assertIsSelected()
        rule.onNodeWithText("Calm").assertIsNotSelected()
    }
}
