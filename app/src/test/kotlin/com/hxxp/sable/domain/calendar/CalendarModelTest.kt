package com.hxxp.sable.domain.calendar

import com.hxxp.sable.data.db.entity.FlowIntensity
import com.hxxp.sable.data.db.entity.FlowLogEntity
import com.hxxp.sable.data.db.entity.PeriodEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth

/** Unit tests for the pure calendar math (offline, deterministic; firstDayOfWeek passed explicitly). */
class CalendarModelTest {

    private fun period(start: Long, end: Long?, id: Long = start) =
        PeriodEntity(id = id, startDate = start, endDate = end, createdAt = 0, updatedAt = 0)

    private fun ed(y: Int, m: Int, d: Int) = LocalDate.of(y, m, d).toEpochDay()

    // ── coveredPeriodDays ─────────────────────────────────────────────────

    @Test
    fun coveredDays_endedPeriodIsInclusiveRange() {
        val covered = CalendarModel.coveredPeriodDays(listOf(period(100, 104)), todayEpochDay = 200)
        assertEquals(setOf(100L, 101L, 102L, 103L, 104L), covered)
    }

    @Test
    fun coveredDays_ongoingPeriodStopsAtToday() {
        val covered = CalendarModel.coveredPeriodDays(listOf(period(200, null)), todayEpochDay = 203)
        assertEquals(setOf(200L, 201L, 202L, 203L), covered)
    }

    @Test
    fun coveredDays_explicitFutureEndIsClampedToToday() {
        // Defensive: an end date beyond today (only reachable via a future import) is clamped so we
        // never paint the future and the expansion loop stays bounded.
        val covered = CalendarModel.coveredPeriodDays(listOf(period(100, 10_000)), todayEpochDay = 103)
        assertEquals(setOf(100L, 101L, 102L, 103L), covered)
    }

    @Test
    fun coveredDays_invalidAndFutureRowsSkipped() {
        val periods = listOf(
            period(300, 299),        // end < start → skipped
            period(500, null, id = 2), // ongoing but start is in the future relative to today=400
        )
        val covered = CalendarModel.coveredPeriodDays(periods, todayEpochDay = 400)
        assertTrue(covered.isEmpty())
    }

    // ── buildWeeks ────────────────────────────────────────────────────────

    @Test
    fun buildWeeks_structureAndFlags() {
        val ym = YearMonth.of(2026, 7) // July 2026, 31 days
        val today = ed(2026, 7, 15)
        val periods = listOf(period(ed(2026, 7, 10), ed(2026, 7, 13)))
        val flows = listOf(
            FlowLogEntity(id = 1, date = ed(2026, 7, 12), intensityCode = FlowIntensity.MEDIUM.code, createdAt = 0, updatedAt = 0),
        )

        val weeks = CalendarModel.buildWeeks(ym, periods, flows, today, DayOfWeek.MONDAY)

        // Every week has exactly 7 slots; padding is null.
        assertTrue(weeks.all { it.size == 7 })
        val cells = weeks.flatten()
        val dayCells = cells.filterNotNull()
        assertEquals(31, dayCells.size) // one cell per calendar day
        assertEquals((1..31).toList(), dayCells.map { it.dayOfMonth })

        // Leading blanks match the (Monday-based) offset of the 1st.
        val firstOfMonth = ym.atDay(1)
        val expectedLeading = ((firstOfMonth.dayOfWeek.value - DayOfWeek.MONDAY.value) + 7) % 7
        assertEquals(expectedLeading, cells.indexOfFirst { it != null })

        fun cellFor(day: Int) = dayCells.first { it.dayOfMonth == day }

        // Period range 10..13 tinted; 10 is the start; 12 has flow; 9 and 14 are outside.
        assertTrue(cellFor(10).inPeriod)
        assertTrue(cellFor(10).isPeriodStart)
        assertTrue(cellFor(13).inPeriod)
        assertFalse(cellFor(9).inPeriod)
        assertFalse(cellFor(14).inPeriod)
        assertEquals(FlowIntensity.MEDIUM.code, cellFor(12).flowIntensityCode)
        assertNull(cellFor(11).flowIntensityCode)

        // today / future flags.
        assertTrue(cellFor(15).isToday)
        assertFalse(cellFor(14).isFuture)
        assertTrue(cellFor(16).isFuture)
    }

    @Test
    fun buildWeeks_marksOnlyDaysWithATrackerEntry() {
        val weeks = CalendarModel.buildWeeks(
            YearMonth.of(2026, 7), emptyList(), emptyList(), ed(2026, 7, 15), DayOfWeek.MONDAY,
            trackerDays = setOf(ed(2026, 7, 3), ed(2026, 7, 9), ed(2026, 8, 3)),
        )
        assertEquals(listOf(3, 9), weeks.flatten().filterNotNull().filter { it.hasTrackerLog }.map { it.dayOfMonth })
    }

    @Test
    fun buildWeeks_respectsFirstDayOfWeekSunday() {
        val ym = YearMonth.of(2026, 7)
        val today = ed(2026, 7, 1)
        val weeksMon = CalendarModel.buildWeeks(ym, emptyList(), emptyList(), today, DayOfWeek.MONDAY)
        val weeksSun = CalendarModel.buildWeeks(ym, emptyList(), emptyList(), today, DayOfWeek.SUNDAY)

        val firstOfMonth = ym.atDay(1)
        val leadingMon = weeksMon.flatten().indexOfFirst { it != null }
        val leadingSun = weeksSun.flatten().indexOfFirst { it != null }
        assertEquals(((firstOfMonth.dayOfWeek.value - DayOfWeek.MONDAY.value) + 7) % 7, leadingMon)
        assertEquals((firstOfMonth.dayOfWeek.value % 7), leadingSun) // Sunday=7 → offset value%7
    }

    // ── Open-period bounding (regression) ───────────────────────────────────

    /** An un-closed period used to paint an ever-growing block of "bleeding" days up to today. */
    @Test
    fun coveredDays_openPeriodStopsAtTheStaleBound() {
        val covered = CalendarModel.coveredPeriodDays(listOf(period(100, null)), todayEpochDay = 200)
        assertEquals(16, covered.size) // OPEN_PERIOD_STALE_AFTER_DAYS
        assertTrue(covered.contains(100L))
        assertTrue(covered.contains(115L))
        assertFalse(covered.contains(116L))
    }

    /** A later period start bounds an earlier un-closed one. */
    @Test
    fun coveredDays_openPeriodIsClampedByTheNextStart() {
        val covered = CalendarModel.coveredPeriodDays(
            listOf(period(100, null, id = 1), period(105, 108, id = 2)),
            todayEpochDay = 200,
        )
        assertEquals(setOf(100L, 101L, 102L, 103L, 104L, 105L, 106L, 107L, 108L), covered)
    }

    /** A CLOSED period keeps its recorded end - staleness must never rewrite stated data. */
    @Test
    fun coveredDays_longButClosedPeriodIsRespected() {
        val covered = CalendarModel.coveredPeriodDays(listOf(period(100, 130)), todayEpochDay = 200)
        assertEquals(31, covered.size)
    }

}
