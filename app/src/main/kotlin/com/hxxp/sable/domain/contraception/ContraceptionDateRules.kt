package com.hxxp.sable.domain.contraception

import com.hxxp.sable.data.db.entity.ContraceptionType

/**
 * The one definition of which dates a method may have, shared by the repository (which enforces it) and the
 * screen (which explains a refusal). One method at a time: with an overlap there would be no single answer
 * to "what was this bleed?".
 */
object ContraceptionDateRules {

    enum class Verdict { OK, IN_FUTURE, END_BEFORE_START, OVERLAPS_ANOTHER, NEEDS_START, NEEDS_LAST_INJECTION }

    /** [others] must not include the entry being changed. */
    fun validate(
        startEpochDay: Long?,
        endEpochDay: Long?,
        others: List<ContraceptionUse>,
        todayEpochDay: Long,
    ): Verdict {
        if ((startEpochDay ?: 0) > todayEpochDay || (endEpochDay ?: 0) > todayEpochDay) return Verdict.IN_FUTURE
        if (startEpochDay != null && endEpochDay != null && endEpochDay < startEpochDay) return Verdict.END_BEFORE_START
        val from = startEpochDay ?: Long.MIN_VALUE
        val to = endEpochDay ?: Long.MAX_VALUE
        val overlapping = others.filter { (it.startEpochDay ?: Long.MIN_VALUE) <= to && (it.endEpochDay ?: Long.MAX_VALUE) >= from }
        return when {
            overlapping.isEmpty() -> Verdict.OK
            // "Don't remember" claims all earlier days, so an earlier method means the start has to be known.
            startEpochDay == null && overlapping.all { it.endEpochDay != null && it.endEpochDay < to } -> Verdict.NEEDS_START
            else -> Verdict.OVERLAPS_ANOTHER
        }
    }

    /**
     * True when [old] ended the very day the new method starts. An injection's end is the day it was given, so
     * that is a fact to keep, not a day to give up.
     */
    fun handsOverOn(old: ContraceptionUse, newStartEpochDay: Long?): Boolean =
        newStartEpochDay != null && old.endEpochDay == newStartEpochDay && old.method != ContraceptionType.INJECTION &&
            (old.startEpochDay == null || old.startEpochDay < newStartEpochDay)

    /** The same switch entered the other way round: [use] ended the day a method already added began. */
    fun givesUpLastDay(use: ContraceptionUse, others: List<ContraceptionUse>): Boolean =
        others.any { handsOverOn(use, it.startEpochDay) }

    /**
     * The last day of [current] when a new method starts on [newStartEpochDay]: the day before. Null when
     * the new one would start on or before the current one's first day, which is a correction, not a switch.
     */
    fun endWhenReplacedOn(current: ContraceptionUse, newStartEpochDay: Long): Long? =
        (newStartEpochDay - 1).takeIf { current.startEpochDay == null || it >= current.startEpochDay }
}
