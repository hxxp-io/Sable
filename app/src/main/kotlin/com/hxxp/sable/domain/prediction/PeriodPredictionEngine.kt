package com.hxxp.sable.domain.prediction

/**
 * SCAFFOLDING for the period-prediction engine (implemented in Phase 3). This file exists in the
 * Phase-1 foundation to lock the OUTPUT CONTRACT that enforces the honesty rule at the type level.
 *
 * Confidence tiers for a prediction. LOW is used when data is sparse or the user is irregular —
 * the band widens and the UI explains why (SCIENCE-FRAMEWORK.md §1.3).
 */
enum class PredictionConfidence { LOW, MODERATE, HIGH }

/**
 * Why the prediction looks the way it does — a STABLE reason CODE, not English prose, so the UI maps
 * it to a localized string resource (guardrail: user-facing copy lives in resources, never hardcoded).
 * The reason is the honesty rule made visible: it always explains WHY the band is tight or wide.
 */
enum class PredictionReason {
    /**
     * Fewer than [ClinicalConstants.PREDICTION_MIN_CYCLES_FOR_CONFIDENCE] cycles — the BAND stays wide
     * (population-SD prior) and confidence LOW. The centre already leans on the user's own cycles
     * (EB-derived κ_mean: 80% personal weight from n=1), so "still learning" describes width, not the
     * centre being population-dominated.
     */
    STILL_LEARNING,
    /** Low personal SD → the user's cycles are very regular → a tight band. */
    REGULAR,
    /** Moderate personal SD → cycles vary by a few days → a medium band. */
    SOMEWHAT_VARIABLE,
    /** High personal SD → cycles vary a lot → a deliberately wide band. */
    IRREGULAR,
    /** Age extreme (early post-menarche / perimenopause): variability is life-stage-normal → band widened, confidence capped. */
    LIFESTAGE_VARIABLE,
    /** On a combined pill, patch or ring: the timing comes from the pack, not from past cycles. */
    PACK_SCHEDULE,
    /** Fewer than three full cycles since a hormonal method was stopped; the first ones can run longer. */
    AFTER_STOPPING,
    /** An emergency pill was taken this cycle, which can move the next period either way. */
    EMERGENCY_PILL,
    /** An ovulation test or temperature rise this cycle says more about timing than past cycles do. */
    OVULATION_SIGN,
    /** The first window came and went, so the window now moves on with each day that passes. */
    RUNNING_LONG,
}

/**
 * The result of predicting the next period. Encodes the HONESTY RULE (CLAUDE.md §B.3,
 * SCIENCE-FRAMEWORK.md §1) structurally: a prediction is ALWAYS a RANGE + confidence + plain
 * reason, never a single false-precise date.
 *
 * Dates are epoch-days. [likelyStartEpochDay] is the robust central estimate; the band
 * [earliestStartEpochDay]..[latestStartEpochDay] is the honest uncertainty window, whose width is
 * derived from the user's OWN cycle-length variability (wider when data is sparse/irregular).
 * [expectedCycleLengthDays] is the adaptive (shrinkage-blended) expected length used, exposed so a
 * phase/ovulation estimate can back-count from the same number (DATA-INTERCONNECTIONS backward-dated-phase).
 */
data class NextPeriodPrediction(
    val likelyStartEpochDay: Long,
    val earliestStartEpochDay: Long,
    val latestStartEpochDay: Long,
    val confidence: PredictionConfidence,
    val basedOnCycleCount: Int,
    val expectedCycleLengthDays: Int,
    val reason: PredictionReason,
    /** The central estimate before any day was ruled out; [likelyStartEpochDay] moves on once days pass. */
    val expectedStartEpochDay: Long = likelyStartEpochDay,
    /** The end of the first window, or of the one from past cycles alone if that is earlier. Test advice goes by this. */
    val firstExpectedByEpochDay: Long = latestStartEpochDay,
    /** An ovulation test or temperature rise was logged this cycle, whether or not it moved this estimate. */
    val ovulationSignLogged: Boolean = false,
) {
    init {
        require(earliestStartEpochDay <= likelyStartEpochDay) {
            "earliest ($earliestStartEpochDay) must be <= likely ($likelyStartEpochDay)"
        }
        require(likelyStartEpochDay <= latestStartEpochDay) {
            "likely ($likelyStartEpochDay) must be <= latest ($latestStartEpochDay)"
        }
    }
}

/**
 * Period-prediction engine contract. The Phase-3 implementation must follow SCIENCE-FRAMEWORK.md §1:
 *   • robust central estimate (median / Huber mean — resistant to outlier cycles),
 *   • confidence band width derived from the user's own cycle-length SD,
 *   • resistant to one disrupted cycle through the median; leaving out cycles with a logged event was tried and
 *     dropped because it didn't make estimates better (DATA-INTERCONNECTIONS F1),
 *   • widen the band for the first ~3 cycles or high variability (say "still learning your pattern"),
 *   • target ~1.5–2 day RMSE for regular users — the UI must NOT imply better.
 *
 * Deterministic and pure: callers pass the reference "today" as an epoch-day, so the engine stays
 * fully unit-testable and offline (CLAUDE.md §B.1). Returns null when there is not enough data to
 * make any honest prediction.
 *
 * Screens go through [CycleForecaster], which decides from birth control which cycles belong here at all;
 * the ones that don't are passed as `leaveOutCycleStarts` (by the day each cycle started).
 */
interface PeriodPredictionEngine {
    fun predictNextPeriod(
        periodStartEpochDays: List<Long>,
        ageYears: Int?,
        todayEpochDay: Long,
        leaveOutCycleStarts: Set<Long> = emptySet(),
        signs: CycleSigns = CycleSigns.NONE,
    ): NextPeriodPrediction?
}
