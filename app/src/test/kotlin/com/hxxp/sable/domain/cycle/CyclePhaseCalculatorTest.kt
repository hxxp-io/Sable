package com.hxxp.sable.domain.cycle

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Unit tests for the backward-dated cycle-phase estimator (DATA-INTERCONNECTIONS backward-dated-phase). */
class CyclePhaseCalculatorTest {

    @Test fun bleeding_isMenstrual_regardlessOfDay() {
        assertEquals(CyclePhase.MENSTRUAL, CyclePhaseCalculator.estimate(cycleDay = 2, todayIsBleedingDay = true, expectedCycleLengthDays = 28).phase)
        assertEquals(CyclePhase.MENSTRUAL, CyclePhaseCalculator.estimate(cycleDay = 30, todayIsBleedingDay = true, expectedCycleLengthDays = 28).phase)
    }

    @Test fun onABleedingDay_theYouDotStaysInsideTheDrawnPeriodBand() {
        // Geometry, not wiring: the wheel draws the PERIOD band over days 1..periodLength and puts the
        // "you" dot at the current day, so a bleeding day must never return a phase that would caption
        // the ring non-menstrual while the dot sits inside that band (self-contradicting in ~56% of
        // realistic cycle-length × duration combinations). The wiring that feeds the RECORD rather than
        // the live state into this parameter is guarded by HomeUiStateBuilderTest instead.
        val info = CyclePhaseCalculator.estimate(
            cycleDay = 3,
            todayIsBleedingDay = true, // closed out today, but today WAS a bleeding day
            expectedCycleLengthDays = 29,
            periodLengthDays = 5,
        )
        assertEquals(CyclePhase.MENSTRUAL, info.phase)
        assertTrue("the you-dot must not fall outside the drawn period band", info.cycleProgress <= 5f / 29f)
    }

    @Test fun earlyNotBleeding_isFollicular() {
        // expected 28, luteal 12 → ovulation 16, fertile 11..16; day 4 is before it.
        assertEquals(CyclePhase.FOLLICULAR, CyclePhaseCalculator.estimate(4, false, 28).phase)
    }

    @Test fun aroundOvulation_isFertileWindow() {
        val info = CyclePhaseCalculator.estimate(14, false, 28)
        assertEquals(CyclePhase.FERTILE_WINDOW, info.phase)
        assertTrue(14 in info.fertileWindowStartDay..info.fertileWindowEndDay)
    }

    @Test fun afterOvulation_isLuteal() {
        assertEquals(CyclePhase.LUTEAL, CyclePhaseCalculator.estimate(22, false, 28).phase)
    }

    @Test fun lastDaysBeforeNextPeriod_isPrePeriod() {
        // expected 28, premenstrual window 5 → pre-period range = days 24..28.
        val info = CyclePhaseCalculator.estimate(26, false, 28)
        assertEquals(CyclePhase.PRE_PERIOD, info.phase)
        assertEquals(24, info.prePeriodStartDay)
    }

    @Test fun periodLength_usesUserValue_elseDefault_clampedToCycle() {
        assertEquals(6, CyclePhaseCalculator.estimate(3, true, 28, periodLengthDays = 6).periodLengthDays)
        assertEquals(5, CyclePhaseCalculator.estimate(3, true, 28).periodLengthDays) // default
        assertEquals(10, CyclePhaseCalculator.estimate(1, false, 10, periodLengthDays = 20).periodLengthDays) // clamped to cycle
    }

    @Test fun pastExpected_notBleeding_isLate() {
        assertEquals(CyclePhase.LATE, CyclePhaseCalculator.estimate(31, false, 28).phase)
    }

    @Test fun ovulation_isBackDatedFromLuteal_notFixedDay14() {
        // Honesty: ovulation = expected − luteal(≈12), so it MOVES with the user's own cycle length.
        assertEquals(16, CyclePhaseCalculator.estimate(1, false, 28).estimatedOvulationDay) // 28−12
        assertEquals(19, CyclePhaseCalculator.estimate(1, false, 31).estimatedOvulationDay) // 31−12
        assertEquals(12, CyclePhaseCalculator.estimate(1, false, 24).estimatedOvulationDay) // 24−12
    }

    @Test fun fertileWindow_isSixDays_endingAtOvulation() {
        val info = CyclePhaseCalculator.estimate(1, false, 28)
        assertEquals(info.estimatedOvulationDay, info.fertileWindowEndDay)
        assertEquals(6, info.fertileWindowEndDay - info.fertileWindowStartDay + 1)
    }

    @Test fun cycleProgress_isClampedFraction() {
        assertEquals(0.5f, CyclePhaseCalculator.estimate(14, false, 28).cycleProgress, 0.001f)
        assertEquals(1.0f, CyclePhaseCalculator.estimate(40, false, 28).cycleProgress, 0.001f) // clamped
    }

    @Test fun degenerateShortCycle_doesNotCrash_andClamps() {
        val info = CyclePhaseCalculator.estimate(1, false, expectedCycleLengthDays = 1)
        assertTrue(info.estimatedOvulationDay >= 1)
        assertTrue(info.fertileWindowStartDay >= 1)
        assertTrue(info.cycleProgress in 0f..1f)
    }
}
