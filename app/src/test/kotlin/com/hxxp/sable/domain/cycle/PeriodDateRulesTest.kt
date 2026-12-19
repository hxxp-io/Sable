package com.hxxp.sable.domain.cycle

import com.hxxp.sable.data.clinical.ClinicalConstants
import com.hxxp.sable.data.db.entity.PeriodEntity
import com.hxxp.sable.domain.cycle.PeriodDateRules.Verdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PeriodDateRulesTest {

    private val today = 1_000L

    private fun p(id: Long, start: Long, end: Long?) =
        PeriodEntity(id = id, startDate = start, endDate = end, createdAt = 0L, updatedAt = 0L)

    // Three closed periods and an open current one: 900–904, 930–935, 958–962, 986–(open).
    private val a = p(1, 900, 904)
    private val b = p(2, 930, 935)
    private val c = p(3, 958, 962)
    private val d = p(4, 986, null)
    private val all = listOf(c, a, d, b) // deliberately unordered: rules must not depend on row order

    private fun verdict(period: PeriodEntity, start: Long, end: Long?) =
        PeriodDateRules.validate(period, start, end, all, today)

    // ── validate ─────────────────────────────────────────────────────────────────────────────

    @Test
    fun ordinaryEdits_areAccepted() {
        assertEquals(Verdict.OK, verdict(b, 928, 934)) // move start earlier and end earlier
        assertEquals(Verdict.OK, verdict(b, 932, 940)) // move start later, lengthen
        assertEquals(Verdict.OK, verdict(b, 930, 930)) // one-day period
        assertEquals(Verdict.OK, verdict(a, 850, 904)) // the first period has no lower neighbour
    }

    @Test
    fun futureDates_areRefused() {
        assertEquals(Verdict.IN_FUTURE, verdict(d, today + 1, null))
        assertEquals(Verdict.IN_FUTURE, verdict(d, 986, today + 1))
        assertEquals(Verdict.OK, verdict(d, 986, today)) // today itself is fine
    }

    @Test
    fun endBeforeStart_isRefused() {
        assertEquals(Verdict.END_BEFORE_START, verdict(b, 932, 931))
    }

    @Test
    fun startOnOrBeforeThePreviousPeriodsEnd_isRefused() {
        assertEquals(Verdict.OVERLAPS_PREVIOUS, verdict(b, 904, 935)) // a's last day
        assertEquals(Verdict.OK, verdict(b, 905, 935)) // the day after is fine
        assertEquals(Verdict.OVERLAPS_PREVIOUS, verdict(b, 890, 935)) // jumping past a entirely
    }

    @Test
    fun runningIntoTheNextPeriod_isRefused() {
        assertEquals(Verdict.OVERLAPS_NEXT, verdict(b, 930, 958)) // end ON c's start
        assertEquals(Verdict.OK, verdict(b, 930, 957)) // the day before is fine
        assertEquals(Verdict.OVERLAPS_NEXT, verdict(b, 960, 961)) // start moved past c's start
    }

    @Test
    fun onlyTheMostRecentPeriod_mayBeLeftOngoing() {
        assertEquals(Verdict.MUST_HAVE_END, verdict(b, 930, null))
        assertEquals(Verdict.OK, verdict(d, 984, null))
    }

    @Test
    fun afterAnOpenPreviousPeriod_theStaleBoundLimitsHowEarlyAStartMayMove() {
        // An un-ended period covers at most OPEN_PERIOD_STALE_AFTER_DAYS from its start (the same bound
        // the calendar paints), so a following start can't move inside that span.
        val open = p(10, 900, null)
        val next = p(11, 940, 944)
        val periods = listOf(open, next)
        val firstFree = 900 + ClinicalConstants.OPEN_PERIOD_STALE_AFTER_DAYS.toLong()
        assertEquals(Verdict.OVERLAPS_PREVIOUS, PeriodDateRules.validate(next, firstFree - 1, 944, periods, today))
        assertEquals(Verdict.OK, PeriodDateRules.validate(next, firstFree, 944, periods, today))
    }

    // ── Rows that predate the rules ──────────────────────────────────────────────────────────

    @Test
    fun aLegacyOverlap_doesNotBlockEditingTheOtherDate() {
        // Logged before the start guard existed: q starts inside p's recorded bleed.
        val p1 = p(30, 100, 106)
        val q = p(31, 104, 108)
        val rows = listOf(p1, q)
        assertEquals("end-only edit", Verdict.OK, PeriodDateRules.validate(q, 104, 109, rows, today))
        // ...but MOVING the start still has to clear the previous period.
        assertEquals(Verdict.OVERLAPS_PREVIOUS, PeriodDateRules.validate(q, 105, 108, rows, today))
        assertEquals(Verdict.OK, PeriodDateRules.validate(q, 107, 108, rows, today))
    }

    @Test
    fun anUnchangedFutureEnd_fromAClockChange_doesNotBlockMovingTheStart() {
        val skewed = p(40, today - 3, today + 2)
        val rows = listOf(skewed)
        assertEquals(Verdict.OK, PeriodDateRules.validate(skewed, today - 4, today + 2, rows, today))
        assertEquals(Verdict.IN_FUTURE, PeriodDateRules.validate(skewed, today - 4, today + 3, rows, today))
    }

    @Test
    fun anUnchangedMissingEnd_onAnOlderPeriod_isNotForcedToChange() {
        val olderOpen = p(50, 900, null)
        val later = p(51, 930, 934)
        val rows = listOf(olderOpen, later)
        assertEquals(Verdict.OK, PeriodDateRules.validate(olderOpen, 899, null, rows, today))
    }

    @Test
    fun isPickable_coversTheRange_andTheCurrentDate() {
        assertTrue(PeriodDateRules.isPickable(10, earliest = 5, latest = 20, current = null))
        assertTrue(PeriodDateRules.isPickable(5, 5, 20, null))
        assertTrue(PeriodDateRules.isPickable(20, 5, 20, null))
        assertFalse(PeriodDateRules.isPickable(4, 5, 20, null))
        assertFalse(PeriodDateRules.isPickable(21, 5, 20, null))
        assertTrue("no lower limit", PeriodDateRules.isPickable(-10_000, null, 20, null))
        assertTrue("current stays pickable", PeriodDateRules.isPickable(3, 5, 20, current = 3))
    }

    // ── boundsFor ────────────────────────────────────────────────────────────────────────────

    @Test
    fun bounds_matchWhatValidateAccepts() {
        val bounds = PeriodDateRules.boundsFor(b, all, today)
        assertEquals(905L, bounds.earliestStartEpochDay)
        assertEquals(957L, bounds.latestDayEpochDay)
        assertFalse(bounds.mayBeOngoing)
        assertEquals(958L, bounds.nextStartEpochDay)
    }

    @Test
    fun bounds_forFirstAndLatestPeriods() {
        val first = PeriodDateRules.boundsFor(a, all, today)
        assertNull(first.earliestStartEpochDay)
        assertEquals(929L, first.latestDayEpochDay)

        val latest = PeriodDateRules.boundsFor(d, all, today)
        assertEquals(963L, latest.earliestStartEpochDay)
        assertEquals(today, latest.latestDayEpochDay)
        assertTrue(latest.mayBeOngoing)
        assertNull(latest.nextStartEpochDay)
    }

    // ── periodCovering ───────────────────────────────────────────────────────────────────────

    @Test
    fun covering_findsTheClosedPeriodAroundADay() {
        assertEquals(b, PeriodDateRules.periodCovering(933, all, today))
        assertEquals(b, PeriodDateRules.periodCovering(935, all, today)) // last day inclusive
        assertNull(PeriodDateRules.periodCovering(936, all, today))
        assertNull(PeriodDateRules.periodCovering(920, all, today))
    }

    @Test
    fun covering_anOpenPeriod_stopsAtTheStaleBound() {
        val later = today + 100 // far enough on that "today" isn't the binding bound
        val lastCovered = 986 + ClinicalConstants.OPEN_PERIOD_STALE_AFTER_DAYS - 1L
        assertEquals(d, PeriodDateRules.periodCovering(lastCovered, all, later))
        assertNull(PeriodDateRules.periodCovering(lastCovered + 1, all, later))
    }

    @Test
    fun covering_neverReachesTheFuture() {
        val recent = p(20, today - 2, null)
        assertEquals(recent, PeriodDateRules.periodCovering(today, listOf(recent), today))
        assertNull(PeriodDateRules.periodCovering(today + 1, listOf(recent), today))
    }
}
