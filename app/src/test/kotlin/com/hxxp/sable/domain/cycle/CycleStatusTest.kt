package com.hxxp.sable.domain.cycle

import com.hxxp.sable.data.db.entity.PeriodEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for the Home status derivation (pure, offline). "Today" is a fixed epoch-day so the tests
 * are deterministic and timezone-independent.
 */
class CycleStatusTest {

    private val today = 20_000L

    private fun period(start: Long, end: Long?, id: Long = start): PeriodEntity =
        PeriodEntity(id = id, startDate = start, endDate = end, createdAt = 0L, updatedAt = 0L)

    @Test
    fun emptyData_firstRun() {
        val s = CycleStatus.compute(emptyList(), today)
        assertFalse(s.hasAnyData)
        assertNull(s.cycleDay)
        assertEquals(BleedingToday.NONE, s.bleedingToday)
        assertFalse(s.todayIsBleedingDay)
        assertFalse(s.bleedingInProgress)
        assertNull(s.currentPeriodId)
        assertNull(s.currentAnchorStartEpochDay)
    }

    @Test
    fun ongoingPeriodStartedToday_isDay1AndBleeding() {
        val s = CycleStatus.compute(listOf(period(start = today, end = null, id = 7)), today)
        assertTrue(s.hasAnyData)
        assertEquals(1, s.cycleDay)
        assertEquals(BleedingToday.IN_PROGRESS, s.bleedingToday)
        assertTrue(s.todayIsBleedingDay)
        assertTrue(s.bleedingInProgress)
        assertEquals(7L, s.currentPeriodId)
        assertEquals(today, s.currentAnchorStartEpochDay)
    }

    @Test
    fun endedYesterday_notBleeding_cycleDayCountsFromStart() {
        // start 3 days ago, ended yesterday → cycle day = today - (today-3) + 1 = 4, not bleeding.
        val s = CycleStatus.compute(listOf(period(start = today - 3, end = today - 1)), today)
        assertEquals(4, s.cycleDay)
        assertEquals(BleedingToday.NONE, s.bleedingToday)
        assertFalse(s.todayIsBleedingDay)
        assertNull(s.currentPeriodId)
        assertEquals(today - 3, s.currentAnchorStartEpochDay)
    }

    @Test
    fun ongoingPeriodStarted5DaysAgo_bleedingAndDay6() {
        val s = CycleStatus.compute(listOf(period(start = today - 5, end = null, id = 3)), today)
        assertEquals(6, s.cycleDay)
        assertEquals(BleedingToday.IN_PROGRESS, s.bleedingToday)
        assertEquals(3L, s.currentPeriodId)
    }

    @Test
    fun endedToday_isEndedTodayState_stillABleedingDayButNotInProgress() {
        // THE REPORTED DEFECT. end_date is INCLUSIVE, so today is still a logged bleeding day — the
        // calendar must keep tinting it and the duration must keep counting it. But bleeding is NOT in
        // progress any more, so no surface may claim in the present tense that she is on her period.
        val s = CycleStatus.compute(listOf(period(start = today - 2, end = today, id = 9)), today)
        assertEquals(3, s.cycleDay)
        assertEquals(BleedingToday.ENDED_TODAY, s.bleedingToday)
        assertTrue("today is inclusive of end → still a bleeding DAY", s.todayIsBleedingDay)
        assertFalse("bleeding is finished → nothing may say 'you are on your period'", s.bleedingInProgress)
        assertEquals("the mistaken-end escape hatch (Still going) keys off this state", BleedingToday.ENDED_TODAY, s.bleedingToday)
        assertEquals(9L, s.currentPeriodId)
    }

    @Test
    fun endedTodayForAOneDayPeriod_isEndedToday() {
        // Started and ended the same day: cycle day 1, duration 1 (end − start + 1). Must not be
        // mistaken for "no period" — the reopen affordance is exactly as necessary here.
        val s = CycleStatus.compute(listOf(period(start = today, end = today, id = 4)), today)
        assertEquals(1, s.cycleDay)
        assertEquals(BleedingToday.ENDED_TODAY, s.bleedingToday)
        assertEquals(4L, s.currentPeriodId)
    }

    @Test
    fun endDateInTheFuture_readsAsInProgress_notAsEndedToday() {
        // Reachable WITHOUT any import: "today" is the device's local calendar day (TimeProvider), so
        // travelling west across the date line — or correcting a fast clock — moves it BACKWARDS past an
        // end already written. Keying the ended state on "has an end date" would then announce "ended
        // today" every day until the end came round; it is keyed on `end == today` precisely so this
        // reads as bleeding still in progress, and Today keeps offering "Period ended today".
        val s = CycleStatus.compute(listOf(period(start = today - 1, end = today + 2, id = 5)), today)
        assertEquals(BleedingToday.IN_PROGRESS, s.bleedingToday)
        assertTrue(s.todayIsBleedingDay)
        assertEquals(5L, s.currentPeriodId)
    }

    @Test
    fun futureDatedStart_isIgnoredForCurrentCycle() {
        val periods = listOf(
            period(start = today - 10, end = today - 6, id = 1),
            period(start = today + 3, end = null, id = 2), // future
        )
        val s = CycleStatus.compute(periods, today)
        assertEquals(today - 10, s.currentAnchorStartEpochDay) // latest start ≤ today
        assertEquals(11, s.cycleDay)
        assertEquals(BleedingToday.NONE, s.bleedingToday)
        assertNull(s.currentPeriodId)
    }

    @Test
    fun overlappingOpenPeriods_coveringAlignsWithAnchor() {
        // Two open (null-end) periods → the covering period and the cycle-day anchor must be the SAME
        // (latest-starting) period, so Home's "ended today"/"reopen" act on what it shows.
        val periods = listOf(
            period(start = today - 3, end = null, id = 1),
            period(start = today - 1, end = null, id = 2),
        )
        val s = CycleStatus.compute(periods, today)
        assertEquals(today - 1, s.currentAnchorStartEpochDay)
        assertEquals(2, s.cycleDay)
        assertEquals(BleedingToday.IN_PROGRESS, s.bleedingToday)
        assertEquals(2L, s.currentPeriodId) // the anchor period, not the older open one
    }

    @Test
    fun endedTodayThenANewPeriodStartedToday_theOpenOneWins() {
        // The tie-break must still follow the latest START, so a fresh open period logged on the same
        // day as an older one ended reads as IN_PROGRESS and Today offers "Period ended today" for it.
        val periods = listOf(
            period(start = today - 4, end = today, id = 1),
            period(start = today, end = null, id = 2),
        )
        val s = CycleStatus.compute(periods, today)
        assertEquals(BleedingToday.IN_PROGRESS, s.bleedingToday)
        assertEquals(2L, s.currentPeriodId)
    }

    @Test
    fun multiplePeriods_usesMostRecentAnchor() {
        val periods = listOf(
            period(start = today - 40, end = today - 36, id = 1),
            period(start = today - 5, end = today - 1, id = 2),
        )
        val s = CycleStatus.compute(periods, today)
        assertEquals(today - 5, s.currentAnchorStartEpochDay)
        assertEquals(6, s.cycleDay)
        assertEquals(BleedingToday.NONE, s.bleedingToday)
    }

    // ── Open-period bounding (regression) ───────────────────────────────────

    /**
     * A period the user started and never closed used to cover EVERY day from its start to today,
     * forever: Home asserted in the present tense that she was still bleeding on cycle day 26, and the
     * phase calculator held her in MENSTRUAL indefinitely. Nothing in the app reminds her to close one.
     */
    @Test
    fun openPeriod_goesStale_andStopsCountingAsBleeding() {
        val start = today - 25
        val s = CycleStatus.compute(listOf(period(start = start, end = null, id = 7)), today)
        assertEquals(BleedingToday.NONE, s.bleedingToday)
        assertFalse(s.todayIsBleedingDay)
        assertNull(s.currentPeriodId)
        // The cycle-day anchor is unaffected: the period genuinely started 25 days ago.
        assertEquals(26, s.cycleDay)
    }

    /** Inside the staleness bound an open period still reads as in-progress. */
    @Test
    fun openPeriod_withinStaleBound_isStillInProgress() {
        val s = CycleStatus.compute(listOf(period(start = today - 3, end = null, id = 7)), today)
        assertEquals(BleedingToday.IN_PROGRESS, s.bleedingToday)
        assertTrue(s.todayIsBleedingDay)
    }

    /**
     * A newer period starting is proof the older one finished, whatever the old row says - so an
     * un-closed earlier period must not keep covering today once a later one exists.
     */
    @Test
    fun openPeriod_isClampedByALaterPeriodStart() {
        val periods = listOf(
            period(start = today - 10, end = null, id = 1), // forgotten, still open
            period(start = today - 2, end = null, id = 2),  // the real current one
        )
        val s = CycleStatus.compute(periods, today)
        assertEquals(BleedingToday.IN_PROGRESS, s.bleedingToday)
        assertEquals(2L, s.currentPeriodId) // the later row, not the stale open one
    }

}
