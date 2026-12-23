package com.hxxp.sable.domain.cycle

import com.hxxp.sable.data.clinical.ClinicalConstants
import com.hxxp.sable.data.db.entity.ClotSize
import com.hxxp.sable.data.db.entity.FlowIntensity
import com.hxxp.sable.data.db.entity.FlowLogEntity
import com.hxxp.sable.data.db.entity.PeriodEntity
import com.hxxp.sable.data.db.entity.ProductType

/** The screen's two-tier outcome for one cycle (SCIENCE-FRAMEWORK.md §5 / DATA-INTERCONNECTIONS C1). */
enum class HmbTier {
    /** Score at or under the screen threshold — nothing to raise (the common, healthy outcome). */
    BELOW_SCREEN,
    /** Score above [ClinicalConstants.PBAC_HMB_SCREEN_THRESHOLD] — the gentle "worth mentioning" tier. */
    SCREEN_POSITIVE,
    /** Score at/above [ClinicalConstants.PBAC_ANEMIA_ASSOCIATED_THRESHOLD] — the stronger iron nudge. */
    ANEMIA_ASSOCIATED,
}

/**
 * One cycle's PBAC-style score. [isLowerBound] is true when any flow-day in the cycle used a product
 * without validated PBAC weights (cup/disc/underwear/other) — those days contribute only their clots
 * and flooding, so the true score can only be HIGHER. A lower bound crossing a threshold is therefore
 * still conclusive; the copy says "at least".
 */
data class PbacCycleScore(
    val startEpochDay: Long,
    val score: Int,
    val isLowerBound: Boolean,
) {
    val tier: HmbTier
        get() = when {
            score >= ClinicalConstants.PBAC_ANEMIA_ASSOCIATED_THRESHOLD -> HmbTier.ANEMIA_ASSOCIATED
            score > ClinicalConstants.PBAC_HMB_SCREEN_THRESHOLD -> HmbTier.SCREEN_POSITIVE
            else -> HmbTier.BELOW_SCREEN
        }
}

/**
 * PBAC-style per-cycle scoring (SCIENCE-FRAMEWORK.md §5) — a SCREEN, never a diagnosis or a
 * millilitre estimate. Pure/deterministic; start-to-start cycle windows exactly like
 * [FlowHistoryCalculator], so the VOLUME surfaces all agree on what a cycle is.
 *
 * Standard PBAC counts each pad/tampon BY ITS OWN saturation; Sable logs one intensity per DAY plus a
 * product count, so the day's [FlowIntensity] stands in as the saturation of that day's products
 * ([JUDGMENT] — the honest simplification of the validated instrument, disclosed in the UI as "a rough
 * screen from what you logged"). Mapping: SPOTTING/LIGHT → light weight, MEDIUM → moderate,
 * HEAVY/FLOODING → fully-soaked weight. Clots score once per day by size (no per-clot count is logged);
 * flooding scores per episode. A day needs a product COUNT to contribute product points — an intensity
 * alone scores only its clots/flooding.
 *
 * Sufficiency (DATA-INTERCONNECTIONS §8): a cycle is scorable only if ≥1 of its days carries product
 * detail (type + count). Cycles without that stay un-scored — absence of detail is never scored as 0.
 *
 * SCORING WINDOW: the BLEEDING EPISODE, not the whole start-to-start cycle. PBAC (Higham) is a
 * menstrual blood-loss chart administered over a period, and its ~100 threshold is calibrated for
 * menstruation alone — so mid-cycle spotting logged three weeks later must not count toward it. Where
 * the user logged a period END, that bounds the episode; where she did not, the window falls back to
 * the next period's start capped at [ClinicalConstants.OPEN_PERIOD_STALE_AFTER_DAYS], which is the same
 * bound the calendar and Home use for an un-closed period.
 *
 * This is a DELIBERATE divergence from [FlowHistoryCalculator]'s start-to-start window: that measures a
 * cycle's PEAK flow (a property of the cycle), while this measures blood lost during a bleed (a property
 * of the episode). Different questions, so different windows.
 */
object PbacCalculator {

    /** Per-episode scores (chronological, completed start-to-start cycles only), scorable only. */
    fun compute(flowLogs: List<FlowLogEntity>, periods: List<PeriodEntity>): List<PbacCycleScore> {
        if (flowLogs.isEmpty()) return emptyList()
        val sorted = periods.sortedBy { it.startDate }
        val scores = mutableListOf<PbacCycleScore>()
        for (i in 0 until sorted.size - 1) {
            val period = sorted[i]
            val from = period.startDate
            val nextStart = sorted[i + 1].startDate
            // Bound the scoring window to the BLEEDING EPISODE (see the class KDoc). A logged end is
            // authoritative; without one, cap at the stale-open bound so a forgotten period does not
            // sweep three weeks of mid-cycle spotting into a menstrual blood-loss score.
            val episodeEnd = period.endDate?.coerceAtMost(nextStart - 1)
                ?: minOf(from + ClinicalConstants.OPEN_PERIOD_STALE_AFTER_DAYS - 1, nextStart - 1)
            if (episodeEnd < from) continue
            val days = flowLogs.filter { it.date >= from && it.date <= episodeEnd }
            if (days.none { it.productTypeCode != null && (it.productCount ?: 0) > 0 }) continue

            var score = 0
            var lowerBound = false
            for (day in days) {
                val intensity = FlowIntensity.fromCode(day.intensityCode)
                val count = day.productCount ?: 0
                if (count > 0) {
                    when (ProductType.fromCode(day.productTypeCode)) {
                        ProductType.PAD ->
                            if (intensity != null) score += count * padWeight(intensity)
                            else lowerBound = true // unknown saturation → un-scored, an honest floor
                        ProductType.TAMPON ->
                            if (intensity != null) score += count * tamponWeight(intensity)
                            else lowerBound = true
                        ProductType.CUP, ProductType.DISC, ProductType.PERIOD_UNDERWEAR,
                        ProductType.OTHER,
                        -> lowerBound = true // no validated weight — never synthesise (DI §4)
                        null -> Unit
                    }
                }
                // Clots and flooding score regardless of the day's intensity being decodable — dropping
                // them for an unknown intensity code would silently understate a scorable cycle.
                score += when (ClotSize.fromCode(day.clotSizeCode)) {
                    ClotSize.SMALL -> ClinicalConstants.PBAC_CLOT_SMALL
                    ClotSize.LARGE -> ClinicalConstants.PBAC_CLOT_LARGE
                    ClotSize.NONE, null -> 0
                }
                score += (day.floodingCount ?: 0) * ClinicalConstants.PBAC_FLOODING_EACH
            }
            scores += PbacCycleScore(startEpochDay = from, score = score, isLowerBound = lowerBound)
        }
        return scores
    }

    private fun padWeight(intensity: FlowIntensity): Int = when (intensity) {
        FlowIntensity.SPOTTING, FlowIntensity.LIGHT -> ClinicalConstants.PBAC_PAD_LIGHT
        FlowIntensity.MEDIUM -> ClinicalConstants.PBAC_PAD_MODERATE
        FlowIntensity.HEAVY, FlowIntensity.FLOODING -> ClinicalConstants.PBAC_PAD_SOAKED
    }

    private fun tamponWeight(intensity: FlowIntensity): Int = when (intensity) {
        FlowIntensity.SPOTTING, FlowIntensity.LIGHT -> ClinicalConstants.PBAC_TAMPON_LIGHT
        FlowIntensity.MEDIUM -> ClinicalConstants.PBAC_TAMPON_MODERATE
        FlowIntensity.HEAVY, FlowIntensity.FLOODING -> ClinicalConstants.PBAC_TAMPON_SOAKED
    }
}
