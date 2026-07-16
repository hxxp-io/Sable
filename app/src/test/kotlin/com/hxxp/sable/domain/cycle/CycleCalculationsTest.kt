package com.hxxp.sable.domain.cycle

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Exercises the four FIGO vital-sign computations across the edge cases the project calls out:
 * empty data, a single cycle, irregular cycles, and boundary values. Pure-JVM (no Android).
 */
class CycleCalculationsTest {

    // ── cycleLengthsDays ──────────────────────────────────────────────────────
    @Test
    fun cycleLengths_emptyOrSingle_returnsEmpty() {
        assertEquals(emptyList<Int>(), CycleCalculations.cycleLengthsDays(emptyList()))
        assertEquals(emptyList<Int>(), CycleCalculations.cycleLengthsDays(listOf(1000L)))
    }

    @Test
    fun cycleLengths_computesConsecutiveDifferences() {
        // starts at epoch-days 0, 28, 56 -> two 28-day cycles.
        assertEquals(listOf(28, 28), CycleCalculations.cycleLengthsDays(listOf(0L, 28L, 56L)))
        // 0, 30, 58 -> 30 then 28.
        assertEquals(listOf(30, 28), CycleCalculations.cycleLengthsDays(listOf(0L, 30L, 58L)))
    }

    @Test
    fun cycleLengths_sortsUnorderedInput() {
        assertEquals(listOf(28, 28), CycleCalculations.cycleLengthsDays(listOf(56L, 0L, 28L)))
    }

    // ── bleedingDurationDays ─────────────────────────────────────────────────
    @Test
    fun bleedingDuration_inclusiveOfBothEnds() {
        assertEquals(5, CycleCalculations.bleedingDurationDays(0L, 4L)) // days 0..4 inclusive
        assertEquals(1, CycleCalculations.bleedingDurationDays(10L, 10L)) // single-day period
    }

    @Test
    fun bleedingDuration_ongoingOrInvalid_returnsNull() {
        assertNull(CycleCalculations.bleedingDurationDays(0L, null)) // ongoing
        assertNull(CycleCalculations.bleedingDurationDays(5L, 3L)) // end before start (invalid)
    }

    // ── FREQUENCY: isCycleLengthNormal ───────────────────────────────────────
    @Test
    fun cycleLengthNormal_boundaries() {
        assertTrue(CycleCalculations.isCycleLengthNormal(24)) // lower bound inclusive
        assertTrue(CycleCalculations.isCycleLengthNormal(38)) // upper bound inclusive
        assertTrue(CycleCalculations.isCycleLengthNormal(28))
        assertFalse(CycleCalculations.isCycleLengthNormal(23)) // too frequent
        assertFalse(CycleCalculations.isCycleLengthNormal(39)) // too infrequent
    }

    // ── DURATION: isDurationNormal ───────────────────────────────────────────
    @Test
    fun durationNormal_boundary() {
        assertTrue(CycleCalculations.isDurationNormal(1))
        assertTrue(CycleCalculations.isDurationNormal(8)) // upper bound inclusive
        assertFalse(CycleCalculations.isDurationNormal(9)) // prolonged
    }

    // ── REGULARITY: variation + isRegular ────────────────────────────────────
    @Test
    fun variation_needsAtLeastTwoCycleLengths() {
        assertNull(CycleCalculations.cycleLengthVariationDays(emptyList()))
        assertNull(CycleCalculations.cycleLengthVariationDays(listOf(28)))
    }

    @Test
    fun variation_isRangeOfCycleLengths() {
        assertEquals(2, CycleCalculations.cycleLengthVariationDays(listOf(28, 30)))
        assertEquals(14, CycleCalculations.cycleLengthVariationDays(listOf(24, 38, 30)))
    }

    @Test
    fun isRegular_respectsAgeBands() {
        // Unknown age -> stricter default (<= 7).
        assertTrue(CycleCalculations.isRegular(7, null))
        assertFalse(CycleCalculations.isRegular(8, null))
        // Younger band (18-25) allows <= 9.
        assertTrue(CycleCalculations.isRegular(9, 20))
        assertFalse(CycleCalculations.isRegular(10, 20))
        // Older band (26-41) is <= 7 — so a variation of 9 is irregular here even though it would be
        // regular for a 20-year-old. This is the whole point of age-banding.
        assertFalse(CycleCalculations.isRegular(9, 30))
        assertTrue(CycleCalculations.isRegular(7, 30))
    }

    // ── VOLUME ───────────────────────────────────────────────────────────────
    @Test
    fun flowVolumeNormal_boundaries() {
        assertTrue(CycleCalculations.isFlowVolumeNormalMl(5))
        assertTrue(CycleCalculations.isFlowVolumeNormalMl(80))
        assertFalse(CycleCalculations.isFlowVolumeNormalMl(4))
        assertFalse(CycleCalculations.isFlowVolumeNormalMl(81)) // HMB territory
    }

    @Test
    fun pbacScreen_isStrictlyGreaterThan100() {
        assertFalse(CycleCalculations.pbacIndicatesHmbScreen(100)) // threshold is > 100, not >=
        assertTrue(CycleCalculations.pbacIndicatesHmbScreen(101))
        assertTrue(CycleCalculations.pbacIndicatesHmbScreen(150))
    }

    // ── isLikelyUnloggedSkip — the shared contract binding the prediction and flag engines ──────────
    // Both engines depend on this agreeing with itself: the prediction engine drops these from its
    // estimate, and the flag engine must not read the same cycle as pathology. Its boundaries are the
    // interesting part (1.5× factor, the 2×/3× multiples, the ±4-day tolerance), so they are tested
    // directly rather than only through the two callers.

    @Test
    fun skip_detectsAMissedPeriod_atTheDoubleMultiple() {
        assertTrue(CycleCalculations.isLikelyUnloggedSkip(56, 28.0)) // exactly 2× → one missed log
        assertTrue(CycleCalculations.isLikelyUnloggedSkip(84, 28.0)) // exactly 3× → two missed logs
    }

    @Test
    fun skip_honoursTheToleranceBand_aroundAMultiple() {
        assertTrue(CycleCalculations.isLikelyUnloggedSkip(60, 28.0)) // |60 − 56| = 4 → at tolerance
        assertTrue(CycleCalculations.isLikelyUnloggedSkip(52, 28.0)) // |52 − 56| = 4 → at tolerance
        assertFalse(CycleCalculations.isLikelyUnloggedSkip(61, 28.0)) // |61 − 56| = 5 → outside it
    }

    @Test
    fun skip_requiresBothFarFromMedian_andNearAMultiple() {
        // 42 is exactly 1.5× the median (passes the factor) but sits nowhere near 2× or 3× → not a skip.
        assertFalse(CycleCalculations.isLikelyUnloggedSkip(42, 28.0))
        // 41 is below the 1.5× factor entirely.
        assertFalse(CycleCalculations.isLikelyUnloggedSkip(41, 28.0))
    }

    @Test
    fun skip_ignoresMultiplesBeyondTheSupportedRange() {
        // 4× (112) is outside PREDICTION_SKIP_MULTIPLE_MIN..MAX — three missed logs is not inferred.
        assertFalse(CycleCalculations.isLikelyUnloggedSkip(112, 28.0))
    }

    @Test
    fun skip_doesNotMistakeAGenuinelyInfrequentBleederForAMissedLog() {
        // The honesty-critical case: when the median IS ~90, a 90-day cycle is real data, not a skip —
        // otherwise the infrequent-bleeding flag would be silenced for exactly the users it serves.
        assertFalse(CycleCalculations.isLikelyUnloggedSkip(90, 90.0))
        assertFalse(CycleCalculations.isLikelyUnloggedSkip(95, 90.0))
    }

    // ── tenthsOfCyclesStartedWithin — the honest late-state odds (F3a) ──────────────────────────────

    @Test
    fun tenths_boundarySemantics_nextStartIsExactlyLengthDaysAfterStart() {
        // A 28-day cycle begins its next period exactly 28 days after its own start: at 27 days none
        // have, at 28 all have. The off-by-one here would misstate her own odds, so it is pinned.
        assertEquals(0, CycleCalculations.tenthsOfCyclesStartedWithin(listOf(28, 28, 28), 27))
        assertEquals(10, CycleCalculations.tenthsOfCyclesStartedWithin(listOf(28, 28, 28), 28))
    }

    @Test
    fun tenths_mixedLengths_roundToNearest() {
        // lengths 26,28,30,32 at day 29 → 2 of 4 started → 5 in 10; at day 30 → 3 of 4 → 7.5 → 8 in 10.
        assertEquals(5, CycleCalculations.tenthsOfCyclesStartedWithin(listOf(26, 28, 30, 32), 29))
        assertEquals(8, CycleCalculations.tenthsOfCyclesStartedWithin(listOf(26, 28, 30, 32), 30))
    }

    @Test
    fun tenths_noMeasuredCycles_isNull() {
        assertNull(CycleCalculations.tenthsOfCyclesStartedWithin(emptyList(), 30))
    }

    @Test
    fun tenths_tenOfTen_isReservedForLiterallyAll() {
        // 19 of 20 started → 9.5 must NOT round up to 10: the UI renders 10 as "every time", a
        // categorical claim rounding may never manufacture (§B.3). Caps at 9 unless literally all.
        val nineteenOfTwenty = List(19) { 28 } + listOf(40)
        assertEquals(9, CycleCalculations.tenthsOfCyclesStartedWithin(nineteenOfTwenty, 28))
        assertEquals(10, CycleCalculations.tenthsOfCyclesStartedWithin(List(20) { 28 }, 28))
    }

    @Test
    fun skip_isDisabledWithoutAUsableMedian() {
        assertFalse(CycleCalculations.isLikelyUnloggedSkip(56, 0.0))
        assertFalse(CycleCalculations.isLikelyUnloggedSkip(56, -1.0))
    }
}
