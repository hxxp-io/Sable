package com.hxxp.sable.domain.prediction

import com.hxxp.sable.data.clinical.ClinicalConstants
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for the self-correcting period-prediction engine (SCIENCE-FRAMEWORK.md §1,
 * DATA-INTERCONNECTIONS.md §3A). Pure/deterministic — no Android, no clock.
 *
 * Covers the honesty invariants (always a range; band never tighter than the PREDICTION_BAND_MIN_HALF_WIDTH_DAYS
 * floor, which is what keeps it from implying better accuracy than §1.3 allows; wider when sparse/
 * irregular/age-extreme; never HIGH before enough data) AND the adaptive mechanisms (shrinkage
 * personalizes as data grows; skip-detection excludes un-logged periods; recency window tracks drift).
 */
class PeriodPredictionEngineImplTest {

    private val engine = PeriodPredictionEngineImpl()
    private val anchor = 20_000L

    /** Build period-start epoch-days from an anchor + a sequence of cycle lengths. */
    private fun starts(vararg cycleLengths: Int): List<Long> {
        val list = mutableListOf(anchor)
        var cur = anchor
        for (c in cycleLengths) { cur += c; list.add(cur) }
        return list
    }

    private fun predict(starts: List<Long>, age: Int? = null): NextPeriodPrediction? =
        engine.predictNextPeriod(starts, age, todayEpochDay = starts.last() + 1)

    private fun assertBandInvariants(p: NextPeriodPrediction) {
        assertTrue("earliest ≤ likely", p.earliestStartEpochDay <= p.likelyStartEpochDay)
        assertTrue("likely ≤ latest", p.likelyStartEpochDay <= p.latestStartEpochDay)
        // Bound to the constant, not a literal, so the invariant can't silently stop tracking the floor
        // if it moves again (it went ±1 → ±2 once already).
        assertTrue(
            "band never tighter than ±${ClinicalConstants.PREDICTION_BAND_MIN_HALF_WIDTH_DAYS} days (honesty rule)",
            p.latestStartEpochDay - p.earliestStartEpochDay >= 2 * ClinicalConstants.PREDICTION_BAND_MIN_HALF_WIDTH_DAYS,
        )
    }

    // ── Data sufficiency ───────────────────────────────────────────────────────

    @Test fun noData_returnsNull() {
        assertNull(engine.predictNextPeriod(emptyList(), null, 20_000L))
    }

    @Test fun singleStart_zeroCycles_returnsNull() {
        assertNull(predict(listOf(anchor))) // one period start = 0 completed cycles
    }

    @Test fun oneCycle_leansOnHerOwnCycle_notThePopulation_yetStaysWideAndLow() {
        // One 40-day cycle. κ_mean is EB-derived (σ²within/σ²between = 0.25), so even a single cycle
        // earns 80% weight: 0.8×40 + 0.2×29.3 ≈ 38 — the estimate leans on HER, not on 29.3. (The old
        // κ=4.0 predicted 31 here, which is how a consistently long-cycled user ended up with confident
        // windows that never contained her date.) The honest uncertainty lives in the BAND instead:
        // cold-start width comes from the between-woman SD prior, and confidence stays LOW.
        val p = predict(starts(40))!!
        assertBandInvariants(p)
        assertEquals(PredictionConfidence.LOW, p.confidence)
        assertEquals(PredictionReason.STILL_LEARNING, p.reason)
        assertEquals(1, p.basedOnCycleCount)
        assertEquals(38, p.expectedCycleLengthDays)
        assertTrue("wide cold-start band", p.latestStartEpochDay - p.earliestStartEpochDay >= 10)
    }

    @Test fun consistentLongCycledUser_windowContainsHerActualDate() {
        // THE case that motivated the κ_mean fix: 12 flawless 40-day cycles. Her true next start is
        // lastStart + 40; the window must contain it (it previously centred on 37 and missed, forever).
        val s = starts(*IntArray(12) { 40 })
        val p = predict(s)!!
        val trueNext = s.last() + 40
        assertTrue(
            "window [${p.earliestStartEpochDay}..${p.latestStartEpochDay}] must contain her real date $trueNext",
            trueNext in p.earliestStartEpochDay..p.latestStartEpochDay,
        )
    }

    // ── Regular user: adapts + earns confidence ────────────────────────────────

    @Test fun regularUser_predictsNearPersonalLength() {
        val s = starts(28, 28, 28, 28, 28, 28)
        val p = predict(s)!!
        assertBandInvariants(p)
        // Between the personal median (28) and the prior (29.3), inclusive of rounding.
        assertTrue("expected in 28..30", p.expectedCycleLengthDays in 28..30)
        assertEquals(s.last() + p.expectedCycleLengthDays, p.likelyStartEpochDay)
    }

    @Test fun regular_manyCycles_earnsHighConfidence_tightBand() {
        val p = predict(starts(*IntArray(12) { 28 }))!!
        assertEquals(PredictionConfidence.HIGH, p.confidence)
        assertEquals(PredictionReason.REGULAR, p.reason)
        assertBandInvariants(p)
    }

    @Test fun fewCycles_stillLearning_widerThanManyCycles() {
        val few = predict(starts(28, 28))!! // n=2 → still learning
        val many = predict(starts(*IntArray(12) { 28 }))!!
        assertEquals(PredictionConfidence.LOW, few.confidence)
        assertEquals(PredictionReason.STILL_LEARNING, few.reason)
        val fewWidth = few.latestStartEpochDay - few.earliestStartEpochDay
        val manyWidth = many.latestStartEpochDay - many.earliestStartEpochDay
        assertTrue("sparse data → wider band than rich data", fewWidth > manyWidth)
    }

    // ── Irregular user: honest wide band ───────────────────────────────────────

    @Test fun irregularUser_wideBand_notHighConfidence() {
        val p = predict(starts(24, 38, 26, 40, 22, 45))!!
        assertTrue("not HIGH for irregular", p.confidence != PredictionConfidence.HIGH)
        assertEquals(PredictionReason.IRREGULAR, p.reason)
        assertBandInvariants(p)
        // Wider than a regular user's band.
        val regular = predict(starts(*IntArray(6) { 28 }))!!
        assertTrue(
            "irregular band wider than regular",
            (p.latestStartEpochDay - p.earliestStartEpochDay) >
                (regular.latestStartEpochDay - regular.earliestStartEpochDay),
        )
    }

    // ── Skip-detection (self-correction against a missed log) ──────────────────

    @Test fun skippedLog_excludedFromEstimate() {
        val withSkip = predict(starts(28, 28, 56, 28, 28))!! // 56 ≈ 2×28 = a probable un-logged period
        val without = predict(starts(28, 28, 28, 28))!!
        assertEquals("skip excluded → same expected length", without.expectedCycleLengthDays, withSkip.expectedCycleLengthDays)
        assertEquals("skip not counted", 4, withSkip.basedOnCycleCount)
    }

    @Test fun genuineLongCycle_notNearMultiple_isKept_wideningTheBand() {
        // 44 d is long but NOT near 2×28(=56); it must be KEPT (real variation), widening the band.
        val withLong = predict(starts(28, 44, 28, 28, 28, 28))!!
        val allRegular = predict(starts(*IntArray(6) { 28 }))!!
        assertTrue(
            "genuine long cycle kept → wider band than all-regular",
            (withLong.latestStartEpochDay - withLong.earliestStartEpochDay) >
                (allRegular.latestStartEpochDay - allRegular.earliestStartEpochDay),
        )
        assertEquals("long cycle counted (not excluded)", 6, withLong.basedOnCycleCount)
    }

    // ── Age extremes (U-shaped variability) ────────────────────────────────────

    @Test fun teen_capsConfidence_andWidensBand() {
        // Cycles with REAL variation (26/30 alternating, SD ≈ 2.1), deliberately not a flat 28. With
        // flawless cycles both bands fall below PREDICTION_BAND_MIN_HALF_WIDTH_DAYS and are clamped to
        // it — correctly, since a difference beneath the model's own ~1.5–2 d accuracy floor is precision
        // the engine cannot honestly claim. The life-stage widening (A4) is real, so it must be asserted
        // where it is actually observable: above that floor.
        val varied = IntArray(12) { if (it % 2 == 0) 26 else 30 }
        val teen = predict(starts(*varied), age = 16)!!
        val adult = predict(starts(*varied), age = 30)!!
        assertTrue("teen never HIGH", teen.confidence != PredictionConfidence.HIGH)
        assertEquals(PredictionReason.LIFESTAGE_VARIABLE, teen.reason)
        assertTrue(
            "teen band wider than adult",
            (teen.latestStartEpochDay - teen.earliestStartEpochDay) >
                (adult.latestStartEpochDay - adult.earliestStartEpochDay),
        )
    }

    @Test fun teen_isCappedWhereAnIdenticalAdultEarnsHigh() {
        // The A4 confidence cap, isolated. teen_capsConfidence_andWidensBand can no longer prove it: its
        // varied fixture has an SD high enough to disqualify HIGH on its own, so that assertion passes
        // even with the cap deleted. Flawless cycles are the only fixture where the cap is load-bearing —
        // an identical adult earns HIGH, so a teen staying MODERATE can only be the cap firing.
        val flawless = IntArray(12) { 28 }
        assertEquals(PredictionConfidence.HIGH, predict(starts(*flawless), age = 30)!!.confidence)
        assertEquals(PredictionConfidence.MODERATE, predict(starts(*flawless), age = 16)!!.confidence)
    }

    @Test fun bandNeverImpliesBetterAccuracyThanTheModelHas() {
        // The honesty floor: even a user with 12 flawless 28-day cycles must not be shown a window
        // implying sub-day accuracy. SCIENCE-FRAMEWORK.md §1.3 caps the honest claim at ~1.5–2 d RMSE,
        // and a rendered ±h band implies SD = h / PREDICTION_BAND_COVERAGE_MULTIPLIER.
        val flawless = predict(starts(*IntArray(12) { 28 }), age = 30)!!
        val halfWidth = (flawless.latestStartEpochDay - flawless.likelyStartEpochDay).toInt()
        assertEquals(ClinicalConstants.PREDICTION_BAND_MIN_HALF_WIDTH_DAYS, halfWidth)
        val impliedSd = halfWidth / ClinicalConstants.PREDICTION_BAND_COVERAGE_MULTIPLIER
        assertTrue(
            "band implies SD $impliedSd d, better than SCIENCE §1.3's ~1.5 d floor",
            impliedSd >= ClinicalConstants.PREDICTION_TARGET_RMSE_DAYS_MIN - 0.01,
        )
    }

    @Test fun perimenopause_capsConfidence() {
        val peri = predict(starts(*IntArray(12) { 28 }), age = 48)!!
        assertTrue("perimenopause never HIGH", peri.confidence != PredictionConfidence.HIGH)
        assertEquals(PredictionReason.LIFESTAGE_VARIABLE, peri.reason)
    }

    // ── Recency-weighted drift ─────────────────────────────────────────────────

    @Test fun recencyWindow_tracksDrift_ignoringOldCycles() {
        // 8 old 35-day cycles then 12 recent 28-day cycles: the recency window sees only the 28s.
        val old = IntArray(8) { 35 }
        val recent = IntArray(12) { 28 }
        val p = predict(starts(*(old + recent)))!!
        // Expected tracks the recent 28s (≤30), not a full-history blend toward 31–32.
        assertTrue("drift tracked: expected near recent (≤30)", p.expectedCycleLengthDays <= 30)
    }

    @Test fun regular_nBetween3And6_isModerateNotHigh() {
        // Regular but only 4 cycles: HIGH requires n≥6, so this must cap at MODERATE (not enough data yet).
        val p = predict(starts(28, 28, 28, 28))!!
        assertEquals(PredictionConfidence.MODERATE, p.confidence)
        assertBandInvariants(p)
    }

    // ── Robustness to malformed input ──────────────────────────────────────────

    @Test fun duplicateAndUnsortedStarts_areNormalized() {
        val clean = predict(starts(28, 28, 28))!!
        // Same anchors, shuffled, with a duplicate — distinct()+sorted() must normalize to the same result.
        val messy = predict(listOf(anchor + 84, anchor, anchor + 56, anchor + 28, anchor + 56))!!
        assertEquals(clean, messy)
    }

    // ── Determinism ────────────────────────────────────────────────────────────

    @Test fun deterministic_sameInputsSameOutput() {
        val s = starts(27, 29, 28, 30, 26, 28)
        assertEquals(predict(s), predict(s))
    }

    // ── Property: band invariants always hold ──────────────────────────────────

    @Test fun bandInvariants_holdAcrossManyShapes() {
        val shapes = listOf(
            starts(30), starts(21, 45), starts(28, 28, 28),
            starts(24, 25, 26, 27, 28, 29, 30, 31), starts(*IntArray(20) { 28 }),
            starts(35, 20, 40, 22, 33, 27),
        )
        for (s in shapes) {
            val p = predict(s)
            assertNotNull("should predict from ≥1 cycle", p)
            assertBandInvariants(p!!)
        }
    }
}
