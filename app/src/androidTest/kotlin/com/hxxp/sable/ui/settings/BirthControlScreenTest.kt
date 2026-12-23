package com.hxxp.sable.ui.settings

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.hxxp.sable.data.db.entity.ContraceptionType
import com.hxxp.sable.data.db.entity.PackSchedule
import com.hxxp.sable.domain.contraception.ContraceptionDateRules.Verdict
import com.hxxp.sable.domain.contraception.ContraceptionUse
import com.hxxp.sable.ui.theme.SableTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BirthControlScreenTest {

    @get:Rule
    val rule = createComposeRule()

    private val today = 20_000L
    private val saved = mutableListOf<ContraceptionUse>()
    private val lastInjections = mutableListOf<Long?>()
    private val deleted = mutableListOf<Long>()

    private fun show(
        current: ContraceptionUse? = null,
        past: List<ContraceptionUse> = emptyList(),
        answer: Verdict? = Verdict.OK,
        wearsOff: Long? = null,
    ) = rule.setContent {
        SableTheme {
            BirthControlContent(
                state = BirthControlUiState(loading = false, current = current, past = past, injectionWearsOffEpochDay = wearsOff, todayEpochDay = today),
                onBack = {},
                onSave = { use, lastInjection -> saved += use; lastInjections += lastInjection; answer },
                onDelete = { deleted += it },
                onSetNone = {},
            )
        }
    }

    private fun tap(text: String) = rule.onNodeWithText(text).performScrollTo().performClick()

    /** The picker opens on today. */
    private fun pickToday(index: Int = 0) {
        rule.onAllNodesWithText("Choose a date")[index].performScrollTo().performClick()
        rule.onNodeWithText("OK").performClick()
        rule.waitForIdle()
    }

    @Test
    fun addingAPill_asksHowItIsTaken_andSavesIt() {
        show()
        tap("Add birth control")
        rule.onNodeWithText("Save").assertIsNotEnabled()
        rule.onNodeWithText("How do you take it?").assertDoesNotExist()
        tap("Combined pill")
        tap("24 days on, 4 off")
        rule.onNodeWithText("Save").assertIsNotEnabled() // no first day yet, and none is assumed
        pickToday()
        tap("Save")
        rule.waitForIdle()
        assertEquals(
            listOf(ContraceptionUse(0, ContraceptionType.COMBINED_PILL, PackSchedule.DAYS_24_4, today, null)),
            saved,
        )
        rule.onNodeWithText("Add birth control").assertExists()
    }

    @Test
    fun aScheduleIsNotKept_whenTheMethodIsChangedToOneWithoutPacks() {
        show()
        tap("Add birth control")
        tap("Ring")
        tap("21 days on, 7 off")
        tap("Implant")
        tap("I don't remember")
        rule.onNodeWithText("A rough date works better", substring = true).assertExists()
        tap("Save")
        rule.waitForIdle()
        assertEquals(listOf(ContraceptionUse(0, ContraceptionType.IMPLANT, null, null, null)), saved)
    }

    @Test
    fun stopping_keepsTheEntryAndSetsItsLastDay() {
        val pill = ContraceptionUse(7, ContraceptionType.COMBINED_PILL, PackSchedule.DAYS_21_7, today - 100, null)
        show(current = pill)
        tap("I've stopped")
        tap("Save")
        rule.waitForIdle()
        assertEquals(listOf(pill.copy(endEpochDay = today)), saved)
    }

    @Test
    fun aRefusal_isExplained_andTheFormStaysOpen() {
        show(current = ContraceptionUse(7, ContraceptionType.IMPLANT, null, today - 100, null), answer = Verdict.OVERLAPS_ANOTHER)
        tap("Switch to another method")
        tap("Ring")
        pickToday()
        tap("Save")
        rule.onNodeWithText("edit that one instead", substring = true).assertExists()
        rule.onNodeWithText("Save").assertExists()
    }

    @Test
    fun switchingFromOrStoppingAnInjection_asksWhenTheLastOneWas() {
        show(current = ContraceptionUse(7, ContraceptionType.INJECTION, null, today - 300, null))
        tap("Switch to another method")
        tap("Copper IUD")
        pickToday(index = 0)
        rule.onNodeWithText("Save").assertIsNotEnabled()
        pickToday()
        tap("Save")
        rule.waitForIdle()
        assertEquals(listOf<Long?>(today), lastInjections)

        tap("I've stopped")
        rule.onNodeWithText("Save").assertIsNotEnabled()
        pickToday()
        tap("Save")
        rule.waitForIdle()
        assertEquals(today, saved.last().endEpochDay)
    }

    @Test
    fun aPastMethod_needsAnEndDate() {
        show()
        tap("Add a past method")
        rule.onNodeWithText("I'm still using it").assertDoesNotExist()
        tap("Implant")
        pickToday(index = 0)
        rule.onNodeWithText("Save").assertIsNotEnabled()
        pickToday()
        rule.onNodeWithText("Save").assertIsEnabled()
    }

    @Test
    fun aStoppedInjection_isStillSaidToAffectBleeding() {
        show(wearsOff = today + 20)
        rule.onNodeWithText("can affect your bleeding until at least", substring = true).assertExists()
    }

    @Test
    fun aPastInjection_isDescribedByItsLastInjection_andCanBeDeletedAfterConfirming() {
        show(past = listOf(ContraceptionUse(9, ContraceptionType.INJECTION, null, today - 300, today - 120)))
        rule.onNodeWithText("Last injection", substring = true).assertExists()
        rule.onNodeWithContentDescription("Edit Injection").performScrollTo().performClick()
        tap("Delete")
        assertEquals(emptyList<Long>(), deleted)
        rule.onNodeWithText("Delete this method?").assertExists()
        rule.onNodeWithText("Cancel").performClick()
        assertEquals(emptyList<Long>(), deleted)
        tap("Delete")
        rule.onAllNodesWithText("Delete").onLast().performClick()
        assertEquals(listOf(9L), deleted)
    }

    @Test
    fun thePageAlwaysSaysItCannotTellIfYouAreProtected() {
        show()
        rule.onNodeWithText("can't tell whether you're protected", substring = true).assertExists()
    }
}
