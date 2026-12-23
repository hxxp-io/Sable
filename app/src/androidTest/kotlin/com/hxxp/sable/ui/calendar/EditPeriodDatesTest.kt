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

    private fun period(endDay: Long? = end, mayBeOngoing: Boolean = false, flowDays: List<Long> = emptyList()) = PeriodOnDay(
        id = 7L,
        startEpochDay = start,
        endEpochDay = endDay,
        bounds = PeriodDateRules.Bounds(
            earliestStartEpochDay = start - 20,
            latestDayEpochDay = start + 25,
            mayBeOngoing = mayBeOngoing,
            nextStartEpochDay = if (mayBeOngoing) null else start + 26,
        ),
        flowDays = flowDays,
    )

    /**
     * A clickable date-picker day cell announcing [date] - matched on its month name, year and day number
     * rather than one formatted string, so it holds in any locale ("Thursday, March 12, 2026" in en-US,
     * "Thursday 12 March 2026" in en-GB). Clickable excludes the picker's headline, which shows the
     * selected date as text too.
     */
    private fun dayCell(date: LocalDate) = androidx.compose.ui.test.hasClickAction() and
        androidx.compose.ui.test.SemanticsMatcher("day cell for $date") { node ->
            val key = androidx.compose.ui.semantics.SemanticsProperties.Text
            val text = if (key in node.config) node.config[key].joinToString(" ") { it.text } else ""
            val month = date.format(DateTimeFormatter.ofPattern("MMMM", java.util.Locale.getDefault()))
            text.contains(month) && text.contains(date.year.toString()) &&
                Regex("\\b${date.dayOfMonth}\\b").containsMatchIn(text.replace(date.year.toString(), ""))
        }

    private data class Saved(var calls: Int = 0, var id: Long? = null, var start: Long? = null, var end: Long? = -1L)

    private fun showSheet(
        detail: DayDetail,
        saved: Saved = Saved(),
        result: UpdatePeriodResult = UpdatePeriodResult.Updated,
        ended: MutableList<Pair<Long, Long>> = mutableListOf(),
    ) {
        rule.setContent {
            SableTheme {
                LogDaySheet(
                    detail = detail,
                    onDismiss = {},
                    onStartPeriod = {},
                    onRemovePeriodStart = {},
                    onEndPeriod = { id, day -> ended += id to day },
                    onSetFlow = { _, _ -> },
                    onClearFlow = {},
                    onSetFlowDetail = { _, _, _, _, _ -> },
                    onEditPeriodDates = { id, s, e ->
                        saved.calls++; saved.id = id; saved.start = s; saved.end = e
                        result
                    },
                    onToggleTracker = { _, _ -> },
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

    @Test
    fun pickingAnEarlierEnd_warnsThatFlowOnTheGivenUpDaysWillBeRemoved() {
        // Flow on every day of the period; ending it two days early gives up 2 of them.
        val saved = Saved()
        showSheet(dayInside(period(flowDays = (start..end).toList())), saved)
        rule.onNodeWithText("Edit period dates").performScrollTo().performClick()
        rule.onNodeWithText("outside these dates will be removed", substring = true).assertDoesNotExist() // unchanged yet

        // Pick the new end in the real date picker (its day cells are announced with the full date).
        rule.onNodeWithContentDescription("Ended: ${fmt(end)}. Change date").performClick()
        val newEnd = end - 2
        rule.onNode(dayCell(LocalDate.ofEpochDay(newEnd))).performClick()
        rule.onNodeWithText("OK").performClick()

        rule.onNodeWithText("3 days long").assertExists()
        rule.onNodeWithText("Flow you logged on 2 days outside these dates will be removed, including any details.").assertExists()
        rule.onNodeWithText("Save").performClick()
        rule.waitForIdle()
        assertEquals(newEnd, saved.end)
    }

    // ── "Period ended this day" ──────────────────────────────────────────────────────────────

    /**
     * The open latest period, tapped [daysIn] days after it began. It is painted start..start+15 (the
     * 16-day stale bound for a period with no end; today, start+25, is later).
     */
    private fun endableDay(daysIn: Long, flowDays: List<Long>): DayDetail {
        val open = period(endDay = null, mayBeOngoing = true, flowDays = flowDays)
        return DayDetail(
            epochDay = start + daysIn, isPeriodStart = false, flow = null,
            endablePeriodId = open.id, endablePeriod = open, period = open,
        )
    }

    @Test
    fun endingHere_withNoLaterFlow_isStillOneTap() {
        val ended = mutableListOf<Pair<Long, Long>>()
        showSheet(endableDay(3, flowDays = listOf(start, start + 1)), ended = ended)
        rule.onNodeWithText("Period ended this day").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(listOf(7L to start + 3), ended)
        rule.onNodeWithText("End period").assertDoesNotExist()
    }

    @Test
    fun endingHere_beforeLaterFlow_asksFirst_andCancelEndsNothing() {
        val ended = mutableListOf<Pair<Long, Long>>()
        showSheet(endableDay(3, flowDays = listOf(start, start + 4, start + 6)), ended = ended)
        rule.onNodeWithText("Period ended this day").performScrollTo().performClick()
        rule.onNodeWithText("End this period on ${fmt(start + 3)}?").assertExists()
        rule.onNodeWithText("Flow you logged on 2 later days of this period will be removed, including any details.")
            .assertExists()
        rule.onNodeWithText("Cancel").performClick()
        rule.waitForIdle()
        assertEquals(emptyList<Pair<Long, Long>>(), ended)

        rule.onNodeWithText("Period ended this day").performScrollTo().performClick()
        rule.onNodeWithText("End period").performClick()
        rule.waitForIdle()
        assertEquals(listOf(7L to start + 3), ended)
    }
}
