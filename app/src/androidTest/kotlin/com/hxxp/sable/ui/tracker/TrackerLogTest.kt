package com.hxxp.sable.ui.tracker

import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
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
            SableTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) { TrackerLogContent(selected = emptySet(), onToggle = { toggled += it }) }
            }
        }

        rule.onNodeWithText("Travel").performScrollTo().performClick()

        assertEquals(listOf(TrackerOption.ACTIVITY_TRAVEL), toggled)
    }

    @Test
    fun feelingOptions_openFromThePlus_andStayOpenForMore() {
        var selected by mutableStateOf(emptySet<TrackerOption>())
        show({ selected }) { selected = if (it in selected) selected - it else selected + it }

        rule.onNodeWithText("Happy").assertDoesNotExist()
        rule.onNodeWithContentDescription("Mood: add or change").performScrollTo().performClick()
        rule.onNodeWithText("Cramps").assertDoesNotExist() // one category at a time
        rule.onNodeWithText("Happy").performScrollTo().performClick()
        rule.onNodeWithText("Apathetic").performScrollTo().performClick()
        assertEquals(setOf(TrackerOption.MOOD_HAPPY, TrackerOption.MOOD_APATHETIC), selected)

        rule.onNodeWithText("Done").performClick()
        rule.onNodeWithText("Done").assertDoesNotExist()
        rule.onNodeWithText("Happy, Apathetic").assertExists() // what was logged stays in view

        rule.onNodeWithContentDescription("Mood: add or change").performScrollTo().performClick()
        rule.onNodeWithText("Happy").assertIsSelected().performClick()
        assertEquals(setOf(TrackerOption.MOOD_APATHETIC), selected)
    }

    @Test
    fun aCategoryWhereOnlyOneApplies_closesOnceItIsPicked() {
        var selected by mutableStateOf(emptySet<TrackerOption>())
        show({ selected }) { selected = if (it in selected) emptySet() else setOf(it) }

        rule.onNodeWithContentDescription("Sex drive: add or change").performScrollTo().performClick()
        rule.onNodeWithText("Low").performClick()
        rule.onNodeWithText("Done").assertDoesNotExist()
        rule.onNodeWithText("Low").assertExists()
        rule.onNodeWithContentDescription("Sex drive: Low").assertExists()
        rule.onNodeWithContentDescription("Sex drive: add or change")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Low"))
            .performClick()

        rule.onNode(hasText("Low") and hasAnyAncestor(isDialog())).performClick() // tapping it again clears it
        rule.onNodeWithText("Done").assertDoesNotExist()
        rule.onNodeWithText("Low").assertDoesNotExist()
        assertEquals(emptySet<TrackerOption>(), selected)
    }

    @Test
    fun openOptions_surviveRotation() {
        val restoration = StateRestorationTester(rule)
        restoration.setContent { SableTheme { TrackerLogContent(selected = emptySet(), onToggle = {}) } }
        rule.onNodeWithContentDescription("Digestion: add or change").performClick()
        restoration.emulateSavedInstanceStateRestore()
        rule.onNodeWithText("Gassy").assertExists()
        rule.onNodeWithText("Cramps").assertDoesNotExist()
    }

    @Test
    fun choosingAnOption_movesNoOtherOption() {
        var selected by mutableStateOf(emptySet<TrackerOption>())
        show({ selected }) { selected = selected + it }
        rule.onNodeWithContentDescription("Mood: add or change").performScrollTo().performClick()
        val before = rule.onNodeWithText("Calm").getBoundsInRoot()
        rule.onNodeWithText("Happy").performClick()
        rule.onNode(hasText("Happy") and hasAnyAncestor(isDialog())).assertIsSelected() // its row says it too now
        assertEquals(before, rule.onNodeWithText("Calm").getBoundsInRoot())
    }

    @Test
    fun everyFeelingOption_isReachable_alsoWithLargeText() {
        val toggled = mutableListOf<TrackerOption>()
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 2f)) {
                SableTheme {
                    Column(Modifier.verticalScroll(rememberScrollState())) { TrackerLogContent(selected = emptySet(), onToggle = { toggled += it }) }
                }
            }
        }
        val titles = InstrumentationRegistry.getInstrumentation().targetContext
        val hasRole = SemanticsMatcher.keyIsDefined(SemanticsProperties.Role) // the option, not the dialog's title
        TrackerGroup.STATUS.categories.forEach { category ->
            val title = titles.getString(trackerCategoryTitleRes(category))
            TrackerOption.forCategory(category).forEach { option ->
                if (rule.onAllNodesWithText("Done").fetchSemanticsNodes().isEmpty()) {
                    rule.onNodeWithContentDescription("$title: add or change").performScrollTo().performClick()
                }
                rule.onNode(hasText(titles.getString(trackerOptionLabelRes(option))) and hasRole and hasAnyAncestor(isDialog())).performScrollTo()
                    .assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp).performClick()
                assertEquals(option, toggled.last())
            }
            if (!category.singleSelect) rule.onNodeWithText("Done").performClick()
        }
    }

    private fun show(selected: () -> Set<TrackerOption>, onToggle: (TrackerOption) -> Unit) = rule.setContent {
        SableTheme {
            Column(Modifier.verticalScroll(rememberScrollState())) { TrackerLogContent(selected = selected(), onToggle = onToggle) }
        }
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
            SableTheme { TrackerLogContent(selected = setOf(TrackerOption.ACTIVITY_TRAVEL), onToggle = {}) }
        }

        // The chip carries the selected state (its own confirmation — no snackbar); others do not.
        rule.onNodeWithText("Travel").assertIsSelected()
        rule.onNodeWithText("Stress").assertIsNotSelected()
    }
}
