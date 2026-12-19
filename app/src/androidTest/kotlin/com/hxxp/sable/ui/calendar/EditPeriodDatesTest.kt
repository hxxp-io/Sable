package com.hxxp.sable.ui.calendar

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.hxxp.sable.data.repository.UpdatePeriodResult
import com.hxxp.sable.domain.cycle.PeriodDateRules
import com.hxxp.sable.ui.theme.SableTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * Editing a period's dates from the calendar day sheet. Interactions scroll into view first (the sheet
 * scrolls; see LogDaySheetTest for why an off-screen click silently lands nothing).
 */
@RunWith(AndroidJUnit4::class)
class EditPeriodDatesTest {

    @get:Rule
    val rule = createComposeRule()

    private val start = LocalDate.of(2026, 3, 10).toEpochDay()
    private val end = start + 4

    private fun fmt(day: Long) = LocalDate.ofEpochDay(day).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))

    private fun period(endDay: Long? = end, mayBeOngoing: Boolean = false) = PeriodOnDay(
        id = 7L,
        startEpochDay = start,
        endEpochDay = endDay,
        bounds = PeriodDateRules.Bounds(
            earliestStartEpochDay = start - 20,
            latestDayEpochDay = start + 25,
            mayBeOngoing = mayBeOngoing,
            nextStartEpochDay = if (mayBeOngoing) null else start + 26,
        ),
    )

    private data class Saved(var calls: Int = 0, var id: Long? = null, var start: Long? = null, var end: Long? = -1L)

    private fun showSheet(
        detail: DayDetail,
        saved: Saved = Saved(),
        result: UpdatePeriodResult = UpdatePeriodResult.Updated,
    ) {
        rule.setContent {
            SableTheme {
                LogDaySheet(
                    detail = detail,
                    onDismiss = {},
                    onStartPeriod = {},
                    onRemovePeriodStart = {},
                    onEndPeriod = { _, _ -> },
                    onSetFlow = { _, _ -> },
                    onClearFlow = {},
                    onSetFlowDetail = { _, _, _, _, _ -> },
                    onEditPeriodDates = { id, s, e ->
                        saved.calls++; saved.id = id; saved.start = s; saved.end = e
                        result
                    },
                )
            }
        }
    }

    private fun dayInside(periodOnDay: PeriodOnDay = period()) = DayDetail(
        epochDay = start + 2, isPeriodStart = false, flow = null, endablePeriodId = null, period = periodOnDay,
    )

    @Test
    fun aDayInsideAPeriod_offersEdit_andNotASecondStart() {
        showSheet(dayInside())
        rule.onNodeWithText("Bleeding started this day").assertDoesNotExist()
        rule.onNodeWithText("This period: ${fmt(start)} to ${fmt(end)}").performScrollTo().assertExists()
        rule.onNodeWithText("Edit period dates").performScrollTo().assertExists()
    }

    @Test
    fun aDayOutsideAnyPeriod_stillOffersAStart_andNoEdit() {
        showSheet(DayDetail(epochDay = start - 5, isPeriodStart = false, flow = null, endablePeriodId = null))
        rule.onNodeWithText("Bleeding started this day").assertExists()
        rule.onNodeWithText("Edit period dates").assertDoesNotExist()
    }

    @Test
    fun dialogShowsCurrentDates_andSavingUnchangedPassesThemThrough() {
        val saved = Saved()
        showSheet(dayInside(), saved)
        rule.onNodeWithText("Edit period dates").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Started: ${fmt(start)}. Change date").assertExists()
        rule.onNodeWithContentDescription("Ended: ${fmt(end)}. Change date").assertExists()
        rule.onNodeWithText("5 days long").assertExists()
        rule.onNodeWithText("Save").performClick()
        rule.waitForIdle()
        assertEquals(1, saved.calls)
        assertEquals(7L, saved.id)
        assertEquals(start, saved.start)
        assertEquals(end, saved.end)
        rule.onNodeWithText("Save").assertDoesNotExist() // closed on success
    }

    @Test
    fun aRefusedEdit_explainsWhy_andKeepsTheDialogOpen() {
        showSheet(dayInside(), result = UpdatePeriodResult.Rejected(PeriodDateRules.Verdict.OVERLAPS_NEXT))
        rule.onNodeWithText("Edit period dates").performScrollTo().performClick()
        rule.onNodeWithText("Save").performClick()
        rule.onNodeWithText("That would run into your next period.").assertExists()
        rule.onNodeWithText("Save").assertExists()
    }

    @Test
    fun onlyTheLatestPeriod_offersStillGoing_andCheckingItSavesNoEnd() {
        val saved = Saved()
        showSheet(dayInside(period(mayBeOngoing = true)), saved)
        rule.onNodeWithText("Edit period dates").performScrollTo().performClick()
        rule.onNodeWithText("Still going (no end date yet)").performClick()
        // The end is now plain readable text, not a disabled button you can't use.
        rule.onNodeWithText("No end date yet").assertExists()
        rule.onNodeWithContentDescription("Ended: ${fmt(end)}. Change date").assertDoesNotExist()
        rule.onNodeWithText("Save").performClick()
        rule.waitForIdle()
        assertNull(saved.end)
    }

    @Test
    fun anUnendedOlderPeriod_defaultsItsEndToWhatTheCalendarShows_notOneDay() {
        // Never ended, and a later period exists: it must get an end, and the default is the stale
        // bound the calendar paints (start + 16 days - 1, within this period's latest day) - not start.
        val saved = Saved()
        showSheet(dayInside(period(endDay = null)), saved)
        rule.onNodeWithText("Edit period dates").performScrollTo().performClick()
        rule.onNodeWithText("Save").performClick()
        rule.waitForIdle()
        val expectedEnd = minOf(start + com.hxxp.sable.data.clinical.ClinicalConstants.OPEN_PERIOD_STALE_AFTER_DAYS - 1, start + 25)
        assertEquals(expectedEnd, saved.end)
    }

    @Test
    fun aRefusal_isShownAboveTheDates() {
        showSheet(dayInside(), result = UpdatePeriodResult.Rejected(PeriodDateRules.Verdict.OVERLAPS_PREVIOUS))
        rule.onNodeWithText("Edit period dates").performScrollTo().performClick()
        rule.onNodeWithText("Save").performClick()
        val errorTop = rule.onNodeWithText("That would overlap your previous period. If that one's dates are off, edit it first.").fetchSemanticsNode().boundsInRoot.top
        val startTop = rule.onNodeWithContentDescription("Started: ${fmt(start)}. Change date").fetchSemanticsNode().boundsInRoot.top
        org.junit.Assert.assertTrue("error should sit above the date rows", errorTop < startTop)
    }

    @Test
    fun aDayJustBeforeAPeriod_offersToMoveItsStart_andKeepsItsEnd() {
        val saved = Saved()
        showSheet(
            DayDetail(epochDay = start - 2, isPeriodStart = false, flow = null, endablePeriodId = null, movablePeriod = period()),
            saved,
        )
        rule.onNodeWithText("Bleeding started this day").assertDoesNotExist() // would make a fake 2-day cycle
        rule.onNodeWithText("Move period start to this day").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(7L, saved.id)
        assertEquals(start - 2, saved.start)
        assertEquals(end, saved.end)
    }

    @Test
    fun aRefusedMove_isExplained_notSilent() {
        showSheet(
            DayDetail(epochDay = start - 2, isPeriodStart = false, flow = null, endablePeriodId = null, movablePeriod = period()),
            result = UpdatePeriodResult.Rejected(PeriodDateRules.Verdict.OVERLAPS_PREVIOUS),
        )
        rule.onNodeWithText("Move period start to this day").performScrollTo().performClick()
        rule.onNodeWithText("That would overlap your previous period. If that one's dates are off, edit it first.")
            .performScrollTo().assertExists()
    }

    @Test
    fun anOlderPeriod_doesNotOfferStillGoing() {
        showSheet(dayInside())
        rule.onNodeWithText("Edit period dates").performScrollTo().performClick()
        rule.onNodeWithText("Still going (no end date yet)").assertDoesNotExist()
    }
}
