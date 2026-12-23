package com.hxxp.sable.data.time

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Supplies "now" as calendar values, injectable so all date-dependent logic (cycle day, calendar
 * grid, logging "today") is deterministic and unit-testable without touching the system clock.
 *
 * Calendar events in Sable are stored as EPOCH-DAY Longs (see [com.hxxp.sable.data.db.entity.PeriodEntity]),
 * which are timezone-independent. "Today" is the user's LOCAL calendar day — computed from
 * [LocalDate.now] in the device zone — because that is the day the user is actually living in.
 */
interface TimeProvider {
    /** The user's current local calendar day as an epoch-day (days since 1970-01-01). */
    fun todayEpochDay(): Long

    /** Current wall-clock instant as epoch millis — used only for audit createdAt/updatedAt. */
    fun nowEpochMillis(): Long

    /** The local calendar day (epoch-day) that [epochMillis] falls on. */
    fun epochDayOf(epochMillis: Long): Long =
        Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()
}

/** Real implementation backed by the system clock and the device's default time zone. */
class SystemTimeProvider(
    private val zone: ZoneId = ZoneId.systemDefault(),
) : TimeProvider {
    override fun todayEpochDay(): Long = LocalDate.now(zone).toEpochDay()
    override fun nowEpochMillis(): Long = System.currentTimeMillis()
    override fun epochDayOf(epochMillis: Long): Long =
        Instant.ofEpochMilli(epochMillis).atZone(zone).toLocalDate().toEpochDay()
}
