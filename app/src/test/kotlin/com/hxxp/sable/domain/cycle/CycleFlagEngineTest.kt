package com.hxxp.sable.domain.cycle

import com.hxxp.sable.data.db.entity.PeriodEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Unit tests for [CycleFlagEngine] (Insights Phase 2.2, SCIENCE-FRAMEWORK.md §4).
 *
 * The load-bearing guarantees under test are the HONESTY guards, not the happy path: a single odd cycle
 * never flags ON ANY AXIS (including the default, age-unknown path); exactly-half is not a majority; a
 * probable un-logged period is never treated as pathology; ages outside the validated FIGO band are left
 * to the life-stage cards; a hormonal method suppresses the timing axes; and out-of-window cycles are
 * ignored — while genuinely infrequent cycles, whose whole point is that few of them fit in the window,
 * remain reachable.
 */
class CycleFlagEngineTest {

    private fun p(start: Long, end: Long? = null) =
        PeriodEntity(startDate = start, endDate = end, createdAt = 0L, updatedAt = 0L)

    /** Builds periods from a list of cycle lengths, so each test reads as the lengths it means to test. */
    private fun periodsOfLengths(lengths: List<Int>, endOffset: Int? = null): List<PeriodEntity> {
        var day = 0L
        val out = mutableListOf<PeriodEntity>()
        out += p(0, endOffset?.let { 0L + it })
        for (l in lengths) {
            day += l
            out += p(day, endOffset?.let { day + it })
        }
        return out
    }

    private fun evaluate(
        periods: List<PeriodEntity>,
        windowStart: Long = 0L,
        age: Int? = null,
        masking: Boolean = false,
    ): List<CycleFlag> = CycleFlagEngine.evaluate(
        history = CycleHistoryCalculator.compute(periods, todayEpochDay = 10_000L, ageYears = age),
        windowStartEpochDay = windowStart,
        ageYears = age,
        maskingActive = masking,
    )

    private fun codes(flags: List<CycleFlag>) = flags.map { it.code }

    @Test
    fun noData_noFlags() {
        assertTrue(evaluate(emptyList()).isEmpty())
    }

    @Test
    fun healthyRegularUser_noFlags() {
        assertTrue(evaluate(periodsOfLengths(listOf(28, 28, 28)), age = 30).isEmpty())
    }

    // ── The §4.1 core rule: a single odd cycle must never trip ANY axis ─────────────────────────────

    @Test
    fun singleOddCycle_neverTripsAnyFlag_onTheDefaultAgeUnknownPath() {
        // Lengths 28,28,28,28,28,38 — every cycle inside FIGO 24–38, so FREQUENCY is silent, but the
        // spread is 10 (> the default ≤7 band). Only ONE cycle causes it, so REGULARITY must stay quiet.
        // age = null is the DEFAULT path (birth year is optional), which is what most users are on.
        val flags = evaluate(periodsOfLengths(listOf(28, 28, 28, 28, 28, 38)), age = null)
        assertTrue("one odd cycle must not trip any flag on the default path, got $flags", flags.isEmpty())
    }

    @Test
    fun singleOddCycle_neverTripsAnyFlag_atAKnownAdultAge() {
        val flags = evaluate(periodsOfLengths(listOf(28, 28, 28, 28, 28, 38)), age = 30)
        assertTrue("one odd cycle must not trip any flag, got $flags", flags.isEmpty())
    }

    @Test
    fun singleOddCycle_neverTripsFrequencyFlag() {
        // Lengths 28, 28, 20 → one short cycle of three: not a majority.
        assertTrue(evaluate(periodsOfLengths(listOf(28, 28, 20)), age = 20).isEmpty())
    }

    @Test
    fun exactlyHalfOutOfRange_isNotAMajority() {
        // Lengths 20, 20, 28, 28 → 2 of 4 short. A majority is STRICTLY more than half.
        val flags = evaluate(periodsOfLengths(listOf(20, 20, 28, 28)), age = 20)
        assertEquals("exactly half must not trip FREQUENCY", emptyList<CycleFlagCode>(), codes(flags).filter {
            it.axis == CycleFlagAxis.FREQUENCY
        })
    }

    @Test
    fun belowMinimumCyclesInWindow_neverFlags() {
        // A single completed cycle (2 starts), even at 20 days, is below every floor.
        assertTrue(evaluate(periodsOfLengths(listOf(20)), age = 30).isEmpty())
    }

    @Test
    fun twoShortCyclesOnly_doesNotFlag_theShortAxisKeepsTheConservativeFloor() {
        // A brand-new user, three periods logged ever. Short cycles cannot be structurally starved of
        // data — ~7 fit a 6-month window — so the short axis gains nothing from a lower floor and must
        // not reach into thin data. (Contrast infrequentCycles_remainReachable, where 2 is all there is.)
        assertTrue(evaluate(periodsOfLengths(listOf(22, 22)), age = 30).isEmpty())
    }

    // ── FREQUENCY ──────────────────────────────────────────────────────────────────────────────────

    @Test
    fun majorityShortCycles_flagsCycleShort() {
        val flags = evaluate(periodsOfLengths(listOf(20, 20, 20)), age = 30)
        assertEquals(listOf(CycleFlagCode.CYCLE_SHORT), codes(flags))
        val f = flags.single()
        assertEquals(24, f.thresholdDays)
        assertEquals(3, f.affectedCount)
        assertEquals(3, f.consideredCount)
        assertEquals(CycleFlagAxis.FREQUENCY, f.code.axis)
    }

    @Test
    fun majorityLongCycles_flagsCycleLong() {
        val flags = evaluate(periodsOfLengths(listOf(40, 40, 40)), age = 30)
        assertEquals(listOf(CycleFlagCode.CYCLE_LONG), codes(flags))
        assertEquals(38, flags.single().thresholdDays)
    }

    @Test
    fun infrequentCycles_remainReachable_evenThoughFewFitTheWindow() {
        // Built against a REAL ~182-day window rather than a windowStart = 0 proxy, so this genuinely
        // guards the oligomenorrhoea blind spot: at 90-day cycles only TWO ever complete inside the
        // window, so the axis that exists to catch this must not be silenced by its own floor.
        val today = 1_000L
        val windowStart = today - 182L
        val periods = listOf(p(today - 180), p(today - 90), p(today)) // two 90-day cycles
        val flags = CycleFlagEngine.evaluate(
            history = CycleHistoryCalculator.compute(periods, todayEpochDay = today, ageYears = 30),
            windowStartEpochDay = windowStart,
            ageYears = 30,
            maskingActive = false,
        )
        assertEquals(listOf(CycleFlagCode.CYCLE_LONG), codes(flags))
        val f = flags.single()
        assertEquals(2, f.affectedCount) // a majority of 2 needs BOTH → still never a single odd cycle
        assertEquals(2, f.consideredCount)
    }

    @Test
    fun mixedShortAndLong_neitherHoldsAMajority_noFrequencyFlag() {
        val flags = evaluate(periodsOfLengths(listOf(20, 40, 20, 40)), age = 30)
        assertTrue(CycleFlagCode.CYCLE_SHORT !in codes(flags))
        assertTrue(CycleFlagCode.CYCLE_LONG !in codes(flags))
        assertEquals(listOf(CycleFlagCode.IRREGULAR), codes(flags)) // the spread is the honest read
    }

    // ── Missing data is not evidence ───────────────────────────────────────────────────────────────

    @Test
    fun probableUnloggedPeriods_areExcluded_notTreatedAsPathology() {
        // TWO missed logs (56 ≈ 2× the median of 28) — deliberately two, so the one-outlier robustness
        // guard CANNOT be what silences this and the skip filter has to do the work itself.
        val skips = evaluate(periodsOfLengths(listOf(28, 28, 28, 56, 56)), age = 30)
        assertTrue("missed logs must not be read as pathology, got $skips", skips.isEmpty())

        // CONTROL: same shape, but 50 is NOT a skip (|50 − 2×28| = 6 exceeds the ±4 tolerance), so the
        // filter leaves it in and the spread speaks. Without this pair the test above would still pass
        // with the skip filter deleted — i.e. it would prove nothing.
        val notSkips = evaluate(periodsOfLengths(listOf(28, 28, 28, 50, 50)), age = 30)
        assertEquals(listOf(CycleFlagCode.IRREGULAR), codes(notSkips))
    }

    @Test
    fun genuinelyLongCycles_areNotMistakenForSkips() {
        // When the median IS ~90, a 90-day cycle is not 1.5× the median → real data, not a skip.
        assertEquals(listOf(CycleFlagCode.CYCLE_LONG), codes(evaluate(periodsOfLengths(listOf(90, 90, 90)), age = 30)))
    }

    // ── REGULARITY ─────────────────────────────────────────────────────────────────────────────────

    @Test
    fun robustSpreadBeyondAgeBand_flagsIrregular_andIsAgeBanded() {
        // Lengths 28, 29, 36, 37 → spread 9, and it SURVIVES removing either extreme (28,29,36 → 8;
        // 29,36,37 → 8), so it is a genuine spread, not one outlier. All lengths sit inside 24–38.
        val periods = periodsOfLengths(listOf(28, 29, 36, 37))

        // Ages 26–41 band is ≤7 → 9 exceeds it → flag.
        val older = evaluate(periods, age = 30)
        assertEquals(listOf(CycleFlagCode.IRREGULAR), codes(older))
        val f = older.single()
        assertEquals(7, f.thresholdDays)
        assertEquals(9, f.observedVariationDays)
        assertEquals(f.consideredCount, f.affectedCount)
        assertEquals(CycleFlagAxis.REGULARITY, f.code.axis)

        // Ages 18–25 band is ≤9 → the same spread is normal → no flag.
        assertTrue(evaluate(periods, age = 20).isEmpty())
    }

    @Test
    fun spreadDrivenByOneOutlier_neverFlagsIrregular() {
        // Spread 12 (> the ≤7 band) but removing the single 40 leaves 28,28,28 → spread 0. One cycle
        // owns the whole spread, so this must stay quiet even though max − min exceeds the band.
        assertTrue(evaluate(periodsOfLengths(listOf(28, 28, 28, 40)), age = 30).isEmpty())
    }

    @Test
    fun twoCyclesOnly_neverFlagsIrregular_thereIsNoOddOneToIdentify() {
        // Spread 12 across exactly two cycles: with only two, neither can be called the odd one.
        val flags = evaluate(periodsOfLengths(listOf(28, 40)), age = 30)
        assertTrue(CycleFlagCode.IRREGULAR !in codes(flags))
    }

    // ── Life stage ─────────────────────────────────────────────────────────────────────────────────

    @Test
    fun ageBelowValidatedBand_suppressesTimingFlags_teenVariabilityIsExpected() {
        // A 15-year-old with 21-day cycles is normal for her gynaecological age (E5 teen norms 21–45 d);
        // the adult FIGO band would tell her to see a clinician. Timing axes must stay quiet.
        val flags = evaluate(periodsOfLengths(listOf(21, 21, 21)), age = 15)
        assertTrue("teen timing flags must be suppressed, got $flags", flags.isEmpty())
    }

    @Test
    fun ageAboveValidatedBand_suppressesTimingFlags_periVariabilityIsExpected() {
        // A 46-year-old's swings belong on a life-stage card, not a "worth mentioning" referral (E4).
        val flags = evaluate(periodsOfLengths(listOf(20, 20, 20)), age = 46)
        assertTrue("perimenopausal timing flags must be suppressed, got $flags", flags.isEmpty())
    }

    @Test
    fun ageOutsideBand_stillFlagsProlongedBleeding() {
        // Duration is directly observed and is not age-banded — it must survive the life-stage gate.
        val flags = evaluate(periodsOfLengths(listOf(28, 28), endOffset = 9), age = 15)
        assertEquals(listOf(CycleFlagCode.PROLONGED_BLEEDING), codes(flags))
    }

    // ── DURATION ───────────────────────────────────────────────────────────────────────────────────

    @Test
    fun majorityProlongedBleeding_flagsProlonged() {
        // Durations 10 each (end − start + 1) — beyond the 8-day bound.
        val flags = evaluate(periodsOfLengths(listOf(28, 28), endOffset = 9), age = 30)
        assertEquals(listOf(CycleFlagCode.PROLONGED_BLEEDING), codes(flags))
        val f = flags.single()
        assertEquals(8, f.thresholdDays)
        assertEquals(3, f.affectedCount)
        assertEquals(3, f.consideredCount)
        assertEquals(CycleFlagAxis.DURATION, f.code.axis)
    }

    @Test
    fun exactlyHalfProlonged_isNotAMajority() {
        // Durations 10, 10, 5, 5 → 2 of 4 prolonged.
        val periods = listOf(p(0, 9), p(28, 37), p(56, 60), p(84, 88))
        assertTrue(CycleFlagCode.PROLONGED_BLEEDING !in codes(evaluate(periods, age = 30)))
    }

    @Test
    fun prolongedBleedingOutsideTheWindow_isIgnored() {
        // The DURATION filter is a separate code path from the cycle-length one — cover it explicitly.
        val periods = listOf(p(0, 9), p(28, 37), p(56, 65)) // all prolonged, all before the window
        assertTrue(evaluate(periods, windowStart = 500L, age = 30).isEmpty())
    }

    // ── Contraception gate ─────────────────────────────────────────────────────────────────────────

    @Test
    fun hormonalMethod_suppressesFrequency_butKeepsDuration() {
        val periods = periodsOfLengths(listOf(20, 20, 20), endOffset = 9) // short cycles + prolonged bleeds
        assertEquals(
            listOf(CycleFlagCode.CYCLE_SHORT, CycleFlagCode.PROLONGED_BLEEDING),
            codes(evaluate(periods, age = 30, masking = false)),
        )
        assertEquals(
            listOf(CycleFlagCode.PROLONGED_BLEEDING),
            codes(evaluate(periods, age = 30, masking = true)),
        )
    }

    @Test
    fun hormonalMethod_suppressesIrregular() {
        // A genuine, one-outlier-robust spread that WOULD flag off a method must be suppressed on one.
        val periods = periodsOfLengths(listOf(28, 29, 36, 37))
        assertEquals(listOf(CycleFlagCode.IRREGULAR), codes(evaluate(periods, age = 30, masking = false)))
        assertTrue(evaluate(periods, age = 30, masking = true).isEmpty())
    }

    // ── Window ─────────────────────────────────────────────────────────────────────────────────────

    @Test
    fun cyclesOutsideTheWindow_areIgnored() {
        val periods = listOf(
            p(0), p(20), p(40), p(60), // old, short
            p(500), p(528), p(556), p(584), // recent, healthy
        )
        assertTrue(evaluate(periods, windowStart = 500L, age = 30).isEmpty())
        // Control: with the window open the old data DOES speak — proving the window silenced it above.
        // (Only IRREGULAR: short is 3/7 and long is 1/7, so neither FREQUENCY direction is a majority.)
        assertEquals(listOf(CycleFlagCode.IRREGULAR), codes(evaluate(periods, windowStart = 0L, age = 30)))
    }

    // ── Invariants ─────────────────────────────────────────────────────────────────────────────────

    @Test
    fun everyIrregularFlagCarriesItsSpread_andNoOtherFlagDoes() {
        val all = evaluate(periodsOfLengths(listOf(28, 29, 36, 37)), age = 30) +
            evaluate(periodsOfLengths(listOf(20, 20, 20)), age = 30) +
            evaluate(periodsOfLengths(listOf(28, 28), endOffset = 9), age = 30)
        assertTrue(all.isNotEmpty())
        all.forEach { f ->
            assertEquals(
                "observedVariationDays must be present iff IRREGULAR (${f.code})",
                f.code == CycleFlagCode.IRREGULAR,
                f.observedVariationDays != null,
            )
        }
    }
}
