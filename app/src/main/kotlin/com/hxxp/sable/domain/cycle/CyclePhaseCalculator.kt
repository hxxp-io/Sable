package com.hxxp.sable.domain.cycle

import com.hxxp.sable.data.clinical.ClinicalConstants
import kotlin.math.roundToInt

/**
 * Where in the cycle the user is — BROAD, honest phases for the glanceable cycle graphic. The three
 * named RANGES shown on the wheel are PERIOD (days 1..periodLength), FERTILE_WINDOW (a rough estimate),
 * and PRE_PERIOD (the premenstrual run-up to the next period). [FERTILE_WINDOW] and the ovulation marker
 * are ROUGH calendar estimates (calendar-only ovulation error ≈ 3.44 d); the UI must frame them as
 * estimates and NEVER as contraception (CLAUDE.md §B.3 honesty rule / never-contraception).
 */
enum class CyclePhase { MENSTRUAL, FOLLICULAR, FERTILE_WINDOW, LUTEAL, PRE_PERIOD, LATE }

/**
 * @property periodLengthDays the PERIOD range on the wheel = cycle-days 1..[periodLengthDays].
 * @property prePeriodStartDay the PRE_PERIOD range on the wheel = [prePeriodStartDay]..[expectedCycleLengthDays].
 * @property estimatedOvulationDay back-counted from the expected cycle length (NOT a fixed day 14); the
 *           marker the UI labels "ovulation".
 * @property fertileWindowStartDay/[fertileWindowEndDay] the ~6-day fertile estimate (rough; never contraception).
 * @property cycleProgress fraction [0,1] around the ring = cycleDay / expectedLength (clamped) — the "you" marker.
 */
data class CyclePhaseInfo(
    val phase: CyclePhase,
    val cycleDay: Int,
    val expectedCycleLengthDays: Int,
    val periodLengthDays: Int,
    val prePeriodStartDay: Int,
    val estimatedOvulationDay: Int,
    val fertileWindowStartDay: Int,
    val fertileWindowEndDay: Int,
    val cycleProgress: Float,
)

/**
 * Estimates the current cycle phase + the wheel's ranges. Ovulation is BACK-COUNTED from the expected
 * cycle length (lower-variance luteal phase), not a fixed "day 14" (DATA-INTERCONNECTIONS.md
 * `backward-dated-phase-from-prediction`; SCIENCE-FRAMEWORK.md §2). Pure/deterministic — no clock, no
 * Android. All thresholds from [ClinicalConstants] — no magic numbers.
 *
 * @param periodLengthDays the user's own median bleeding duration if known, else
 *        [ClinicalConstants.PERIOD_LENGTH_DEFAULT_DAYS]; clamped into 1..expected for display.
 * @param todayIsBleedingDay whether the day IS a logged bleeding day — the RECORD, deliberately not
 *        "is bleeding still in progress". The last day of a period is a bleeding day, so it is still
 *        the menstrual phase; feeding the live state in here would place the "you" marker inside the
 *        drawn PERIOD band while captioning it a non-menstrual phase. Named explicitly because the
 *        earlier ambiguous `isBleeding` is what led a consumer to conflate the two.
 */
object CyclePhaseCalculator {

    fun estimate(
        cycleDay: Int,
        todayIsBleedingDay: Boolean,
        expectedCycleLengthDays: Int,
        periodLengthDays: Int = ClinicalConstants.PERIOD_LENGTH_DEFAULT_DAYS,
    ): CyclePhaseInfo {
        val expected = expectedCycleLengthDays.coerceAtLeast(1)
        val day = cycleDay.coerceAtLeast(1)
        val periodLen = periodLengthDays.coerceIn(1, expected)

        // Ovulation ≈ expected − luteal length (population mean 12.4 d — round for display, NOT a fixed 14).
        val luteal = ClinicalConstants.POP_MEAN_LUTEAL_DAYS.roundToInt()
        val ovulationDay = (expected - luteal).coerceIn(1, expected)
        val fertileEnd = ovulationDay
        val fertileStart = (ovulationDay - (ClinicalConstants.FERTILE_WINDOW_LENGTH_DAYS - 1)).coerceAtLeast(1)

        // Pre-period (premenstrual) run-up to the next period.
        val prePeriodStart = (expected - ClinicalConstants.PREMENSTRUAL_WINDOW_DAYS + 1).coerceIn(1, expected)

        val phase = when {
            todayIsBleedingDay -> CyclePhase.MENSTRUAL
            day > expected -> CyclePhase.LATE
            day in fertileStart..fertileEnd -> CyclePhase.FERTILE_WINDOW
            day >= prePeriodStart -> CyclePhase.PRE_PERIOD
            day < fertileStart -> CyclePhase.FOLLICULAR
            else -> CyclePhase.LUTEAL
        }

        return CyclePhaseInfo(
            phase = phase,
            cycleDay = day,
            expectedCycleLengthDays = expected,
            periodLengthDays = periodLen,
            prePeriodStartDay = prePeriodStart,
            estimatedOvulationDay = ovulationDay,
            fertileWindowStartDay = fertileStart,
            fertileWindowEndDay = fertileEnd,
            cycleProgress = (day.toFloat() / expected.toFloat()).coerceIn(0f, 1f),
        )
    }
}
