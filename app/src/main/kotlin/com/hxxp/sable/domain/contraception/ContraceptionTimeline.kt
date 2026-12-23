package com.hxxp.sable.domain.contraception

import com.hxxp.sable.data.clinical.ClinicalConstants
import com.hxxp.sable.data.db.entity.ContraceptionType
import com.hxxp.sable.data.db.entity.ContraceptionUseEntity
import com.hxxp.sable.data.db.entity.PackSchedule

/** One stretch on one method. A null start reaches back before anything logged; a null end is "still using". */
data class ContraceptionUse(
    val id: Long,
    val method: ContraceptionType,
    val schedule: PackSchedule?,
    val startEpochDay: Long?,
    val endEpochDay: Long?,
) {
    /**
     * The last day the method still shapes bleeding. One injection is given to last about 13 weeks, and
     * stopping a combined method brings on one more withdrawal bleed a few days later.
     */
    val effectEndEpochDay: Long?
        get() = endEpochDay?.let {
            it + when {
                method == ContraceptionType.INJECTION -> ClinicalConstants.INJECTION_INTERVAL_DAYS
                method.hasPackSchedule -> ClinicalConstants.WITHDRAWAL_BLEED_AFTER_STOPPING_DAYS
                else -> 0
            }
        }

    fun covers(epochDay: Long): Boolean =
        (startEpochDay == null || startEpochDay <= epochDay) && (endEpochDay == null || epochDay <= endEpochDay)

    /** Did the method shape bleeding on any day of [from]..[to]? */
    fun affects(from: Long, to: Long = from): Boolean {
        val effectEnd = effectEndEpochDay
        return (startEpochDay == null || startEpochDay <= to) && (effectEnd == null || effectEnd >= from)
    }

    /** Bleeding that starts on the method's first day is still the period from before it. */
    fun shapesBleedStarting(epochDay: Long): Boolean = startEpochDay != epochDay && affects(epochDay)

    companion object {
        /** Null for a code this version doesn't know, so an unknown method is ignored rather than misread. */
        fun from(row: ContraceptionUseEntity): ContraceptionUse? =
            ContraceptionType.fromCode(row.methodCode)?.takeIf { it != ContraceptionType.NONE }?.let {
                ContraceptionUse(row.id, it, PackSchedule.fromCode(row.scheduleCode), row.startDate, row.endDate)
            }
    }
}

/**
 * Which method was in use when, and so which cycles say something about the user's cycle NOW.
 *
 * Bleeding on a hormonal method follows the method, not a natural cycle, so the two must never be averaged
 * together: a year of 28-day pill bleeds would otherwise make a naturally 35-day cycle look "late".
 *  • On a hormonal method, only cycles on that same method count.
 *  • Otherwise, only cycles with no hormonal method on any of their days count.
 *  • A cycle with an emergency pill in it never counts: the pill can shift the next period by itself. Nor does
 *    one that began soon after the pill, because that bleeding may not have been a period.
 * Charts still show every cycle. Pure and clock-free.
 */
class ContraceptionTimeline(
    val uses: List<ContraceptionUse>,
    val emergencyPillDays: Set<Long>,
    private val todayEpochDay: Long,
) {

    /** The method shaping bleeding today: a hormonal one in use or not worn off yet, else whatever is in use. */
    val current: ContraceptionUse? =
        uses.lastOrNull { it.method.masksMenstruation && it.covers(todayEpochDay) }
            ?: uses.lastOrNull { it.method.masksMenstruation && it.affects(todayEpochDay) }
            ?: uses.lastOrNull { it.covers(todayEpochDay) }

    /** True when today's bleeding follows a hormonal method. */
    val maskingNow: Boolean = current?.method?.masksMenstruation == true

    /** The last day a hormonal method had an effect, when none has one now. Null if there never was one. */
    val lastMaskedEpochDay: Long? =
        if (maskingNow) null
        else uses.filter { it.method.masksMenstruation }.mapNotNull { it.effectEndEpochDay }.maxOrNull()

    /** Does the cycle from [startEpochDay] until the day before [nextStartEpochDay] count towards today's picture? */
    fun cycleCounts(startEpochDay: Long, nextStartEpochDay: Long): Boolean =
        periodCounts(startEpochDay, nextStartEpochDay - 1) &&
            !emergencyPillIn(startEpochDay - ClinicalConstants.EMERGENCY_PILL_BLEED_DAYS, nextStartEpochDay - 1)

    fun emergencyPillIn(from: Long, to: Long): Boolean = emergencyPillDays.any { it in from..to }

    /** An emergency pill was taken recently enough for its test and pain advice to matter, bleeding or not. */
    val emergencyPillRecent: Boolean =
        emergencyPillIn(todayEpochDay - ClinicalConstants.EMERGENCY_PILL_ADVICE_DAYS, todayEpochDay)

    /** The same for bleeding that started on [startEpochDay], which an emergency pill doesn't disqualify. */
    fun periodCounts(startEpochDay: Long, lastEpochDay: Long = startEpochDay): Boolean {
        val now = current
        return if (maskingNow && now != null) now.shapesBleedStarting(startEpochDay) else !masked(startEpochDay, lastEpochDay)
    }

    /** Does a whole stretch of days (say, the week before a period) count? */
    fun daysCount(from: Long, to: Long): Boolean {
        val now = current
        return if (maskingNow && now != null) now.affects(from) && now.affects(to) else !masked(from, to)
    }

    /**
     * How many months longer or unexpected bleeding is common for, while a new method is still in them. Null
     * unless every bleed in [bleedStarts] came after the method began: it can't explain earlier ones.
     */
    fun settlingMonthsFor(bleedStarts: Collection<Long>): Int? =
        settlingMonths?.takeIf { bleedStarts.isNotEmpty() && bleedStarts.all { day -> current?.shapesBleedStarting(day) == true } }

    private val settlingMonths: Int? = current?.let { use ->
        val months = settlingMonths(use)
        val start = use.startEpochDay
        months?.takeIf { start != null && todayEpochDay < start + it * ClinicalConstants.DAYS_PER_MONTH }
    }

    private fun masked(from: Long, to: Long) = uses.any { it.method.masksMenstruation && it.affects(from, to) }

    companion object {
        fun of(rows: List<ContraceptionUseEntity>, emergencyPillDays: Set<Long>, todayEpochDay: Long) =
            ContraceptionTimeline(rows.mapNotNull(ContraceptionUse::from), emergencyPillDays, todayEpochDay)

        val EMPTY = ContraceptionTimeline(emptyList(), emptySet(), 0L)

        /**
         * Null where longer bleeding isn't known to settle by some point (implant, injection, progestin-only
         * pill), or isn't usual even at first (hormonal IUD, US SPR 2024).
         */
        fun settlingMonths(use: ContraceptionUse): Int? = when (use.method) {
            ContraceptionType.COMBINED_PILL, ContraceptionType.PATCH, ContraceptionType.RING ->
                if (use.schedule == PackSchedule.EXTENDED_84_7 || use.schedule == PackSchedule.CONTINUOUS) {
                    ClinicalConstants.SETTLING_MONTHS_EXTENDED_OR_IUD
                } else {
                    ClinicalConstants.SETTLING_MONTHS_COMBINED
                }
            ContraceptionType.COPPER_IUD -> ClinicalConstants.SETTLING_MONTHS_EXTENDED_OR_IUD
            else -> null
        }
    }
}
