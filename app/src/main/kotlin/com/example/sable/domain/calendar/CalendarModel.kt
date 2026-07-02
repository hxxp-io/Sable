package com.example.sable.domain.calendar

import com.example.sable.data.db.entity.FlowLogEntity
import com.example.sable.data.db.entity.PeriodEntity
import java.time.DayOfWeek
import java.time.YearMonth

/**
 * One cell in the month grid. [epochDay] uniquely identifies the calendar day; the flags drive
 * rendering (period highlight, today ring, flow dot). A cell is never null here — grid PADDING for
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
)

/**
 * Pure, deterministic calendar math (no Android, no clock, no Locale nondeterminism — [firstDayOfWeek]
 * is passed in). Fully unit-testable. Used by the Calendar screen (UX-UI-GUIDE.md §1 destination 2)
 * to render logged history.
 */
object CalendarModel {

    /**
     * The set of epoch-days that fall inside any logged period. An ONGOING period (null end) is
     * covered from its start up to [todayEpochDay] only — we never paint the future as "period".
     * Invalid rows (end < start) are skipped defensively.
     */
    fun coveredPeriodDays(periods: List<PeriodEntity>, todayEpochDay: Long): Set<Long> {
        val days = HashSet<Long>()
        for (p in periods) {
            // Clamp the covered range to today for BOTH ongoing (null end) and explicitly-ended
            // periods: we never paint the future, and this bounds the loop even if a future/garbage
            // end date is ever introduced (e.g. via a future import). Valid ends (≤ today) are unaffected.
            val end = minOf(p.endDate ?: todayEpochDay, todayEpochDay)
            if (end < p.startDate) continue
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
                ),
            )
        }
        // Trailing blanks so the last week is complete (multiple of 7).
        while (cells.size % DAYS_PER_WEEK != 0) cells.add(null)

        return cells.chunked(DAYS_PER_WEEK)
    }

    private const val DAYS_PER_WEEK = 7
}
