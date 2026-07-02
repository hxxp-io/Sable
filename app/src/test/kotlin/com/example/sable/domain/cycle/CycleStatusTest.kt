package com.example.sable.domain.cycle

import com.example.sable.data.db.entity.PeriodEntity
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
        assertFalse(s.isCurrentlyBleeding)
        assertNull(s.currentPeriodId)
        assertFalse(s.currentPeriodIsOngoing)
        assertNull(s.currentAnchorStartEpochDay)
    }

    @Test
    fun ongoingPeriodStartedToday_isDay1AndBleeding() {
        val s = CycleStatus.compute(listOf(period(start = today, end = null, id = 7)), today)
        assertTrue(s.hasAnyData)
        assertEquals(1, s.cycleDay)
        assertTrue(s.isCurrentlyBleeding)
        assertTrue(s.currentPeriodIsOngoing)
        assertEquals(7L, s.currentPeriodId)
        assertEquals(today, s.currentAnchorStartEpochDay)
    }

    @Test
    fun endedYesterday_notBleeding_cycleDayCountsFromStart() {
        // start 3 days ago, ended yesterday → cycle day = today - (today-3) + 1 = 4, not bleeding.
        val s = CycleStatus.compute(listOf(period(start = today - 3, end = today - 1)), today)
        assertEquals(4, s.cycleDay)
        assertFalse(s.isCurrentlyBleeding)
        assertNull(s.currentPeriodId)
        assertFalse(s.currentPeriodIsOngoing)
        assertEquals(today - 3, s.currentAnchorStartEpochDay)
    }

    @Test
    fun ongoingPeriodStarted5DaysAgo_bleedingAndDay6() {
        val s = CycleStatus.compute(listOf(period(start = today - 5, end = null, id = 3)), today)
        assertEquals(6, s.cycleDay)
        assertTrue(s.isCurrentlyBleeding)
        assertTrue(s.currentPeriodIsOngoing)
        assertEquals(3L, s.currentPeriodId)
    }

    @Test
    fun endedToday_stillBleedingButNotOngoing() {
        val s = CycleStatus.compute(listOf(period(start = today - 2, end = today, id = 9)), today)
        assertEquals(3, s.cycleDay)
        assertTrue(s.isCurrentlyBleeding) // today is inclusive of end
        assertFalse(s.currentPeriodIsOngoing)
        assertEquals(9L, s.currentPeriodId)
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
        assertFalse(s.isCurrentlyBleeding)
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
        assertTrue(s.isCurrentlyBleeding)
        assertTrue(s.currentPeriodIsOngoing)
        assertEquals(2L, s.currentPeriodId) // the anchor period, not the older open one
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
        assertFalse(s.isCurrentlyBleeding)
    }
}
