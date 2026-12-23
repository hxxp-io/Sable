package com.hxxp.sable.domain.cycle

import com.hxxp.sable.data.db.entity.ClotSize
import com.hxxp.sable.data.db.entity.FlowIntensity
import com.hxxp.sable.data.db.entity.FlowLogEntity
import com.hxxp.sable.data.db.entity.PeriodEntity
import com.hxxp.sable.data.db.entity.ProductType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** PBAC-style scoring (SCIENCE §5): Higham weights, day-intensity as saturation, honest lower bounds. */
class PbacCalculatorTest {

    private fun p(start: Long) = PeriodEntity(startDate = start, endDate = null, createdAt = 0L, updatedAt = 0L)

    private fun f(
        date: Long,
        intensity: FlowIntensity,
        product: ProductType? = null,
        count: Int? = null,
        clot: ClotSize? = null,
        flooding: Int? = null,
    ) = FlowLogEntity(
        date = date, intensityCode = intensity.code, clotSizeCode = clot?.code,
        productTypeCode = product?.code, productCount = count, floodingCount = flooding,
        createdAt = 0L, updatedAt = 0L,
    )

    private val twoCycles = listOf(p(0), p(28), p(56))

    @Test
    fun highamWeights_padVsTampon_byDayIntensity() {
        // Day 1: 4 fully-soaked pads (HEAVY → 20 each) = 80. Day 2: 3 moderate tampons (MEDIUM → 5) = 15.
        // Day 3: 2 light pads (LIGHT → 1) = 2. Total 97.
        val flow = listOf(
            f(1, FlowIntensity.HEAVY, ProductType.PAD, 4),
            f(2, FlowIntensity.MEDIUM, ProductType.TAMPON, 3),
            f(3, FlowIntensity.LIGHT, ProductType.PAD, 2),
        )
        val s = PbacCalculator.compute(flow, twoCycles).single()
        assertEquals(97, s.score)
        assertFalse(s.isLowerBound)
        assertEquals(HmbTier.BELOW_SCREEN, s.tier) // 97 ≤ 100: the screen is strictly > 100
    }

    @Test
    fun clotsAndFlooding_addTheirWeights() {
        // 5 soaked pads (100) + large clots day (5) + 2 flooding episodes (10) = 115 → SCREEN_POSITIVE.
        val flow = listOf(
            f(1, FlowIntensity.HEAVY, ProductType.PAD, 5, clot = ClotSize.LARGE, flooding = 2),
        )
        val s = PbacCalculator.compute(flow, twoCycles).single()
        assertEquals(115, s.score)
        assertEquals(HmbTier.SCREEN_POSITIVE, s.tier)
    }

    @Test
    fun anemiaTier_atOrAbove150() {
        val flow = listOf(f(1, FlowIntensity.HEAVY, ProductType.PAD, 8)) // 160
        assertEquals(HmbTier.ANEMIA_ASSOCIATED, PbacCalculator.compute(flow, twoCycles).single().tier)
    }

    @Test
    fun unweightedProducts_makeTheScoreAnHonestLowerBound_neverAGuess() {
        // Cup days carry no validated weight: they contribute clots/flooding only, and mark the score a
        // lower bound. 3 soaked pads (60) + cup day with large clots (5) = "at least 65".
        val flow = listOf(
            f(1, FlowIntensity.HEAVY, ProductType.PAD, 3),
            f(2, FlowIntensity.HEAVY, ProductType.CUP, 2, clot = ClotSize.LARGE),
        )
        val s = PbacCalculator.compute(flow, twoCycles).single()
        assertEquals(65, s.score)
        assertTrue(s.isLowerBound)
    }

    @Test
    fun cycleWithoutProductDetail_isNotScored_absenceIsNeverZero() {
        // Intensity-only logging (the one-tap path) must not produce a misleading low score.
        val flow = listOf(f(1, FlowIntensity.HEAVY), f(2, FlowIntensity.HEAVY, clot = ClotSize.LARGE))
        assertTrue(PbacCalculator.compute(flow, twoCycles).isEmpty())
    }

    @Test
    fun ongoingCycle_isNotScored_andWindowsMatchTheFlowChart() {
        // Detail in the OPEN cycle (after the last start) is excluded, same as FlowHistoryCalculator.
        val flow = listOf(f(57, FlowIntensity.HEAVY, ProductType.PAD, 6))
        assertTrue(PbacCalculator.compute(flow, twoCycles).isEmpty())
    }

    @Test
    fun boundary_screenIsStrictlyGreaterThan100_anemiaAtExactly150() {
        val at100 = listOf(f(1, FlowIntensity.HEAVY, ProductType.PAD, 5)) // 100
        assertEquals(HmbTier.BELOW_SCREEN, PbacCalculator.compute(at100, twoCycles).single().tier)
        val at150 = listOf(
            f(1, FlowIntensity.HEAVY, ProductType.PAD, 7), // 140
            f(2, FlowIntensity.HEAVY, ProductType.TAMPON, 1), // +10 = 150
        )
        assertEquals(HmbTier.ANEMIA_ASSOCIATED, PbacCalculator.compute(at150, twoCycles).single().tier)
    }

    // ── Episode window (regression) ─────────────────────────────────────────

    /**
     * PBAC is a MENSTRUAL blood-loss chart and its ~100 threshold is calibrated for menstruation
     * alone. Scoring the whole start-to-start cycle swept mid-cycle spotting three weeks later into
     * the score, which could push a normal period over the HMB screen threshold.
     */
    @Test
    fun midCycleSpotting_afterTheLoggedEnd_isNotScored() {
        val periods = listOf(
            PeriodEntity(startDate = 0L, endDate = 4L, createdAt = 0L, updatedAt = 0L),
            PeriodEntity(startDate = 28L, endDate = null, createdAt = 0L, updatedAt = 0L),
        )
        val flow = listOf(
            f(0, FlowIntensity.HEAVY, ProductType.PAD, 4),   // 80, inside the bleed
            f(18, FlowIntensity.HEAVY, ProductType.PAD, 3),  // 60, mid-cycle spotting - excluded
        )
        val s = PbacCalculator.compute(flow, periods).single()
        assertEquals(80, s.score)
        assertEquals(HmbTier.BELOW_SCREEN, s.tier) // would have been 140 = ANEMIA_ASSOCIATED before
    }

    /** Days inside the logged bleed still all count. */
    @Test
    fun daysInsideTheLoggedEpisode_areAllScored() {
        val periods = listOf(
            PeriodEntity(startDate = 0L, endDate = 4L, createdAt = 0L, updatedAt = 0L),
            PeriodEntity(startDate = 28L, endDate = null, createdAt = 0L, updatedAt = 0L),
        )
        val flow = listOf(
            f(0, FlowIntensity.HEAVY, ProductType.PAD, 4),
            f(4, FlowIntensity.MEDIUM, ProductType.PAD, 2),
        )
        assertEquals(90, PbacCalculator.compute(flow, periods).single().score)
    }

}
