package com.hxxp.sable.domain.cycle

import com.hxxp.sable.data.clinical.ClinicalConstants
import kotlin.math.roundToInt

/**
 * Where in the cycle the user is — BROAD, honest phases for the glanceable cycle graphic (Task 4).
 * [FERTILE_WINDOW] is a ROUGH calendar estimate (calendar-only ovulation error ≈ 3.44 d); the UI must
 * frame it as an estimate and NEVER as contraception (CLAUDE.md §B.3 honesty rule / never-contraception).
 */
enum class CyclePhase { MENSTRUAL, FOLLICULAR, FERTILE_WINDOW, LUTEAL, LATE }

/**
 * @property cycleProgress fraction [0,1] around the cycle ring = cycleDay / expectedLength (clamped).
 * @property estimatedOvulationDay back-counted from the predicted next period (NOT a fixed day 14).
 * @property fertileWindowStartDay/[fertileWindowEndDay] the ~6-day estimate (rough; never contraception).
 */
data class CyclePhaseInfo(
    val phase: CyclePhase,
    val cycleDay: Int,
    val expectedCycleLengthDays: Int,
    val estimatedOvulationDay: Int,
    val fertileWindowStartDay: Int,
    val fertileWindowEndDay: Int,
    val cycleProgress: Float,
)

/**
 * Estimates the current cycle phase by BACK-COUNTING the (lower-variance) luteal length from the
 * expected cycle length, rather than forward-counting a fixed "day 14"
 * (DATA-INTERCONNECTIONS.md `backward-dated-phase-from-prediction`; SCIENCE-FRAMEWORK.md §2). Because
 * the luteal phase varies less than the follicular phase, positioning ovulation this way is more
 * honest than a fixed day. Pure/deterministic — no clock, no Android. All thresholds from
 * [ClinicalConstants] (luteal mean 12.4 d WITH spread, fertile window 6 d) — no magic numbers.
 */
object CyclePhaseCalculator {

    fun estimate(cycleDay: Int, isBleeding: Boolean, expectedCycleLengthDays: Int): CyclePhaseInfo {
        val expected = expectedCycleLengthDays.coerceAtLeast(1)
        val day = cycleDay.coerceAtLeast(1)

        // Ovulation ≈ expected − luteal length (population mean 12.4 d — round for display, NOT a fixed 14).
        val luteal = ClinicalConstants.POP_MEAN_LUTEAL_DAYS.roundToInt()
        val ovulationDay = (expected - luteal).coerceAtLeast(1)
        val fertileEnd = ovulationDay
        val fertileStart = (ovulationDay - (ClinicalConstants.FERTILE_WINDOW_LENGTH_DAYS - 1)).coerceAtLeast(1)

        val phase = when {
            isBleeding -> CyclePhase.MENSTRUAL
            day > expected -> CyclePhase.LATE
            day in fertileStart..fertileEnd -> CyclePhase.FERTILE_WINDOW
            day < fertileStart -> CyclePhase.FOLLICULAR
            else -> CyclePhase.LUTEAL
        }

        return CyclePhaseInfo(
            phase = phase,
            cycleDay = day,
            expectedCycleLengthDays = expected,
            estimatedOvulationDay = ovulationDay,
            fertileWindowStartDay = fertileStart,
            fertileWindowEndDay = fertileEnd,
            cycleProgress = (day.toFloat() / expected.toFloat()).coerceIn(0f, 1f),
        )
    }
}
