package com.example.sable.domain.prediction

/**
 * SCAFFOLDING for the period-prediction engine (implemented in Phase 3). This file exists in the
 * Phase-1 foundation to lock the OUTPUT CONTRACT that enforces the honesty rule at the type level.
 *
 * Confidence tiers for a prediction. LOW is used when data is sparse or the user is irregular —
 * the band widens and the UI explains why (SCIENCE-FRAMEWORK.md §1.3).
 */
enum class PredictionConfidence { LOW, MODERATE, HIGH }

/**
 * The result of predicting the next period. Encodes the HONESTY RULE (CLAUDE.md §B.3,
 * SCIENCE-FRAMEWORK.md §1) structurally: a prediction is ALWAYS a RANGE + confidence + plain
 * reason, never a single false-precise date.
 *
 * Dates are epoch-days. [likelyStartEpochDay] is the robust central estimate; the band
 * [earliestStartEpochDay]..[latestStartEpochDay] is the honest uncertainty window, whose width is
 * derived from the user's OWN cycle-length variability (wider when data is sparse/irregular).
 */
data class NextPeriodPrediction(
    val likelyStartEpochDay: Long,
    val earliestStartEpochDay: Long,
    val latestStartEpochDay: Long,
    val confidence: PredictionConfidence,
    val basedOnCycleCount: Int,
    val reason: String,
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
 *   • downweight/exclude cycles the user annotated as disrupted (ties to Tier 2 #8),
 *   • widen the band for the first ~3 cycles or high variability (say "still learning your pattern"),
 *   • target ~1.5–2 day RMSE for regular users — the UI must NOT imply better.
 *
 * Deterministic and pure: callers pass the reference "today" as an epoch-day, so the engine stays
 * fully unit-testable and offline (CLAUDE.md §B.1). Returns null when there is not enough data to
 * make any honest prediction.
 */
interface PeriodPredictionEngine {
    fun predictNextPeriod(
        periodStartEpochDays: List<Long>,
        ageYears: Int?,
        todayEpochDay: Long,
    ): NextPeriodPrediction?
}
