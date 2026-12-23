package com.hxxp.sable.domain.calendar

import com.hxxp.sable.data.db.entity.FlowLogEntity
import com.hxxp.sable.data.db.entity.PeriodEntity
import com.hxxp.sable.domain.cycle.CycleCalculations
import java.time.DayOfWeek
import java.time.YearMonth

/**
 * One cell in the month grid. [epochDay] uniquely identifies the calendar day; the flags drive
 * rendering (period highlight, today ring, flow dot, entry mark). A cell is never null here — grid PADDING for
 * days outside the month is represented as a null entry in the week list, not a [DayCell].
 */
data class DayCell(
    val epochDay: Long,
    val dayOfMonth: Int,
    val isToday: Boolean,
    val inPeriod: Boolean,
    val isPeriodStart: Boolean,
    val flowIntensityCode: Int?,
    val isFuture: Boolean,
    /** True when the day has any tracker entry (mood, symptom, event, flow appearance…). */
    val hasTrackerLog: Boolean = false,
)

/**
 * Pure, deterministic calendar math (no Android, no clock, no Locale nondeterminism — [firstDayOfWeek]
 * is passed in). Fully unit-testable. Used by the Calendar screen (UX-UI-GUIDE.md §1 destination 2)
 * to render logged history.
 */
object CalendarModel {

    /**
     * The set of epoch-days that fall inside any logged period.
     *
     * Coverage is bounded by [CycleCalculations.coverageEndEpochDay], which clamps at today, at the
     * next period's start, and — for an un-ended period — at a staleness cap. Without the last two, a
     * period the user forgot to close painted every day from its start to today as bleeding and kept
     * growing daily, even when later periods had already been logged after it.
     *
     * Invalid rows (end < start) are skipped defensively.
     */
    fun coveredPeriodDays(periods: List<PeriodEntity>, todayEpochDay: Long): Set<Long> {
        val days = HashSet<Long>()
        val sortedStarts = periods.map { it.startDate }.sorted()
        for (p in periods) {
            val end = CycleCalculations.coverageEndEpochDay(
                startEpochDay = p.startDate,
                endEpochDay = p.endDate,
                nextPeriodStartEpochDay = sortedStarts.firstOrNull { it > p.startDate },
                todayEpochDay = todayEpochDay,
            ) ?: continue
            var day = p.startDate
            while (day <= end) {
                days.add(day)
                day++
            }
        }
        return days
    }

    /**
     * Build the weeks grid for [yearMonth]. Each inner list has exactly 7 entries; a null entry is
     * padding (a day belonging to the previous/next month). Weeks start on [firstDayOfWeek].
     */
    fun buildWeeks(
        yearMonth: YearMonth,
        periods: List<PeriodEntity>,
        flowLogs: List<FlowLogEntity>,
        todayEpochDay: Long,
        firstDayOfWeek: DayOfWeek,
        trackerDays: Set<Long> = emptySet(),
    ): List<List<DayCell?>> {
        val covered = coveredPeriodDays(periods, todayEpochDay)
        val startDays = periods.mapTo(HashSet()) { it.startDate }
        val flowByDay = flowLogs.associate { it.date to it.intensityCode }

        val firstOfMonth = yearMonth.atDay(1)
        val length = yearMonth.lengthOfMonth()

        // Leading blanks: how far the 1st sits after the week's first day.
        val leadingBlanks = ((firstOfMonth.dayOfWeek.value - firstDayOfWeek.value) + 7) % 7

        val cells = ArrayList<DayCell?>(leadingBlanks + length)
        repeat(leadingBlanks) { cells.add(null) }
        for (d in 1..length) {
            val epochDay = firstOfMonth.plusDays((d - 1).toLong()).toEpochDay()
            cells.add(
                DayCell(
                    epochDay = epochDay,
                    dayOfMonth = d,
                    isToday = epochDay == todayEpochDay,
                    inPeriod = covered.contains(epochDay),
                    isPeriodStart = startDays.contains(epochDay),
                    flowIntensityCode = flowByDay[epochDay],
                    isFuture = epochDay > todayEpochDay,
                    hasTrackerLog = epochDay in trackerDays,
                ),
            )
        }
        // Trailing blanks so the last week is complete (multiple of 7).
        while (cells.size % DAYS_PER_WEEK != 0) cells.add(null)

        return cells.chunked(DAYS_PER_WEEK)
    }

    private const val DAYS_PER_WEEK = 7
}
