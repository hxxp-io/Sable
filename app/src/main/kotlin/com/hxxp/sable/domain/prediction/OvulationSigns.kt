package com.hxxp.sable.domain.prediction

import com.hxxp.sable.data.clinical.ClinicalConstants
import com.hxxp.sable.data.db.entity.TrackerOption
import kotlin.math.abs

/** What the user logged that says something about this cycle's timing. All on-device, all optional. */
data class CycleSigns(
    /** Days with a positive or peak ovulation test. "High" is left out: it can come days earlier. */
    val positiveTestDays: Set<Long> = emptySet(),
    /** Waking temperature by day, in thousandths of a degree Celsius. */
    val temperatures: Map<Long, Int> = emptyMap(),
) {
    companion object {
        val NONE = CycleSigns()

        private val POSITIVE_TESTS = setOf(TrackerOption.OVULATION_POSITIVE, TrackerOption.OVULATION_PEAK)

        /** Mornings after these can read high or low by themselves (DATA-INTERCONNECTIONS F5). */
        private val TEMPERATURE_CONFOUNDERS = setOf(
            TrackerOption.ACTIVITY_TRAVEL, TrackerOption.ACTIVITY_ILLNESS, TrackerOption.ACTIVITY_ALCOHOL,
            TrackerOption.ACTIVITY_POOR_SLEEP, TrackerOption.ACTIVITY_VACCINATION,
        )

        fun from(selectionsByDay: Map<Long, Set<TrackerOption>>, temperatures: Map<Long, Int>): CycleSigns {
            fun daysWithAny(options: Set<TrackerOption>) = selectionsByDay.filterValues { it.any(options::contains) }.keys
            return CycleSigns(
                positiveTestDays = daysWithAny(POSITIVE_TESTS),
                temperatures = temperatures - daysWithAny(TEMPERATURE_CONFOUNDERS),
            )
        }
    }
}

enum class OvulationSource(val usualDaysToPeriod: Int) {
    TEST(ClinicalConstants.DAYS_FROM_POSITIVE_TEST_TO_PERIOD),
    TEMPERATURE(ClinicalConstants.DAYS_FROM_TEMPERATURE_RISE_TO_PERIOD),
}

data class OvulationSign(val epochDay: Long, val source: OvulationSource)

/** Finds the sign of ovulation in one cycle. It only moves the period estimate: never proof of a safe day. */
object OvulationSigns {

    /** @param endExclusive the next period's start, or tomorrow for the cycle in progress. */
    fun inCycle(start: Long, endExclusive: Long, signs: CycleSigns): OvulationSign? {
        val earliest = start + ClinicalConstants.OVULATION_SIGN_MIN_CYCLE_DAY - 1
        val test = signs.positiveTestDays.filter { it in earliest until endExclusive }.maxOrNull()
        val rise = temperatureRise(earliest, endExclusive, signs.temperatures.filterKeys { it in start until endExclusive })
        return when {
            // Two signs that disagree tell us less than none: go back to the calendar.
            test != null && rise != null &&
                abs(rise - test - (OvulationSource.TEST.usualDaysToPeriod - OvulationSource.TEMPERATURE.usualDaysToPeriod)) >
                ClinicalConstants.OVULATION_SIGNS_MAX_DISAGREEMENT_DAYS -> null
            test != null -> OvulationSign(test, OvulationSource.TEST)
            rise != null -> OvulationSign(rise, OvulationSource.TEMPERATURE)
            else -> null
        }
    }

    /** Whether anything at all points to ovulation in this cycle, including signs too early or at odds to use. */
    fun anyInCycle(start: Long, endExclusive: Long, signs: CycleSigns): Boolean =
        signs.positiveTestDays.any { it in start until endExclusive } ||
            temperatureRise(start, endExclusive, signs.temperatures.filterKeys { it in start until endExclusive }) != null

    /** First of three raised readings after six lower ones ("three over six"). */
    private fun temperatureRise(earliest: Long, endExclusive: Long, temperatures: Map<Long, Int>): Long? {
        val days = temperatures.keys.sorted()
        for (i in ClinicalConstants.BBT_BASELINE_READINGS..days.size - ClinicalConstants.BBT_RAISED_READINGS) {
            val before = days.subList(i - ClinicalConstants.BBT_BASELINE_READINGS, i)
            val raised = days.subList(i, i + ClinicalConstants.BBT_RAISED_READINGS)
            // Too many missed mornings and the rise can't be placed on a day.
            if (raised.last() - before.first() >= ClinicalConstants.BBT_MAX_SPAN_DAYS) continue
            val limit = before.maxOf { temperatures.getValue(it) } + ClinicalConstants.BBT_SHIFT_MILLI_C
            if (raised.first() in earliest until endExclusive && raised.all { temperatures.getValue(it) >= limit }) {
                return raised.first()
            }
        }
        return null
    }
}
