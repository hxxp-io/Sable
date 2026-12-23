package com.hxxp.sable.ui.calendar

import com.hxxp.sable.data.db.entity.PeriodEntity
import com.hxxp.sable.data.db.entity.TrackerOption
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The tapped-day detail decides whether the sheet offers "start", "edit dates", or neither. */
class BuildDayDetailTest {

    private val today = 500L

    private fun p(id: Long, start: Long, end: Long?) =
        PeriodEntity(id = id, startDate = start, endDate = end, createdAt = 0L, updatedAt = 0L)

    private val periods = listOf(p(1, 400, 404), p(2, 430, 434), p(3, 458, null))

    @Test
    fun aDayInsideAClosedPeriod_namesThatPeriod_withItsEditBounds() {
        val d = buildDayDetail(432, periods, emptyList(), today)
        val period = d.period!!
        assertEquals(2L, period.id)
        assertEquals(430L, period.startEpochDay)
        assertEquals(434L, period.endEpochDay)
        assertEquals(405L, period.bounds.earliestStartEpochDay) // day after the previous period
        assertEquals(457L, period.bounds.latestDayEpochDay) // day before the next one
        assertFalse(period.bounds.mayBeOngoing)
        assertFalse(d.isPeriodStart)
    }

    @Test
    fun whatWasLoggedThatDay_isCarriedToTheSheet() {
        val logged = setOf(TrackerOption.SYMPTOM_CRAMPS, TrackerOption.MOOD_CALM)
        assertEquals(logged, buildDayDetail(432, periods, emptyList(), today, logged).trackerSelections)
        assertTrue(buildDayDetail(432, periods, emptyList(), today).trackerSelections.isEmpty())
    }

    @Test
    fun thePeriodsStartDay_isBothAStartAndInsideIt() {
        val d = buildDayDetail(430, periods, emptyList(), today)
        assertTrue(d.isPeriodStart)
        assertEquals(2L, d.period?.id)
    }

    @Test
    fun aDayBetweenPeriods_hasNoPeriod_soStartingOneIsOffered() {
        val d = buildDayDetail(420, periods, emptyList(), today)
        assertNull(d.period)
        assertFalse(d.isPeriodStart)
    }

    @Test
    fun aDayJustBeforeAPeriod_offersToMoveItsStart_insteadOfANewPeriod() {
        val d = buildDayDetail(428, periods, emptyList(), today) // 2 days before period 2 starts
        assertNull(d.period)
        assertEquals(2L, d.movablePeriod?.id)
        assertEquals(434L, d.movablePeriod?.endEpochDay) // its end is kept
    }

    @Test
    fun theMoveOffer_reachesExactlyTheWindow() {
        val edge = buildDayDetail(430L - MOVE_START_OFFER_WINDOW_DAYS, periods, emptyList(), today)
        assertEquals(2L, edge.movablePeriod?.id)
        val beyond = buildDayDetail(430L - MOVE_START_OFFER_WINDOW_DAYS - 1, periods, emptyList(), today)
        assertNull(beyond.movablePeriod)
    }

    @Test
    fun noMoveOffer_onADayInsideThePreviousBleed() {
        // Previous period ends 404; a period starting 407 can't move to 404 (that's inside the bleed).
        // This holds because the day is COVERED by the previous period (covered days never get a move
        // offer); buildDayDetail's extra `date >= earliestStart` check is defensive and, by the way
        // coverage and bounds are defined, not separately reachable.
        val tight = listOf(p(1, 400, 404), p(2, 407, 410))
        val d = buildDayDetail(404, tight, emptyList(), today)
        assertEquals(1L, d.period?.id)
        assertNull(d.movablePeriod)
    }

    @Test
    fun datePickerMillis_roundTripEpochDays_includingBefore1970() {
        listOf(0L, 1L, 20_000L, -1L, -400L).forEach { day ->
            assertEquals(day, day.epochDayToUtcMillis().utcMillisToEpochDay())
            assertEquals(day, (day.epochDayToUtcMillis() + 86_399_999L).utcMillisToEpochDay()) // any time that day
        }
    }

    @Test
    fun theOpenLatestPeriod_mayBeLeftOngoing_andIsEndable() {
        val d = buildDayDetail(460, periods, emptyList(), today)
        assertEquals(3L, d.period?.id)
        assertTrue(d.period!!.bounds.mayBeOngoing)
        assertEquals(3L, d.endablePeriodId)
    }

    @Test
    fun thePeriodCarriesItsOwnFlowDays_andCountsWhatAnEditWouldClear() {
        val flows = listOf(420L, 430L, 433L, 434L).map {
            com.hxxp.sable.data.db.entity.FlowLogEntity(date = it, intensityCode = 3, createdAt = 0L, updatedAt = 0L)
        }
        val period = buildDayDetail(432, periods, flows, today).period!!
        assertEquals(listOf(430L, 433L, 434L), period.flowDays) // 420 is between periods, not this one's
        assertEquals(2, period.flowDaysClearedBy(430, 432)) // gives up 433–434
        assertEquals(1, period.flowDaysClearedBy(431, 434)) // gives up 430
        assertEquals(0, period.flowDaysClearedBy(430, 434)) // unchanged
        assertEquals(0, period.flowDaysClearedBy(428, 436)) // only widened
    }

    @Test
    fun theEndablePeriod_carriesItsFlowDays_soTheSheetCanCountWhatEndingHereRemoves() {
        // Period 3 (458, open) is painted to 458 + 15 = 473 (today is 500). Flow on 460, 465, 470.
        val flows = listOf(460L, 465L, 470L).map {
            com.hxxp.sable.data.db.entity.FlowLogEntity(date = it, intensityCode = 3, createdAt = 0L, updatedAt = 0L)
        }
        val endable = buildDayDetail(462, periods, flows, today).endablePeriod!!
        assertEquals(3L, endable.id)
        assertEquals(2, endable.flowDaysClearedBy(endable.startEpochDay, 462)) // 465 and 470
        assertEquals(0, endable.flowDaysClearedBy(endable.startEpochDay, 473)) // the painted end itself
        assertEquals(0, endable.flowDaysClearedBy(endable.startEpochDay, 480)) // past it: widened
    }
}
