package com.hxxp.sable.domain.prediction

import com.hxxp.sable.data.clinical.ClinicalConstants
import com.hxxp.sable.domain.cycle.CycleCalculations
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * On-device, deterministic, SELF-CORRECTING period-prediction engine (SCIENCE-FRAMEWORK.md §1,
 * DATA-INTERCONNECTIONS.md §3A). No clock, no network, no ML service — pure statistics over the
 * user's own logged history, so it is fully unit-testable, offline, and auditable (CLAUDE.md §B.1).
 *
 * How it ADAPTS to new data (the "learns as you log" contract, DATA-INTERCONNECTIONS §3A / Task 3):
 *  1. **Recency-weighted robust median** (drift-tracking, `recency-weighted-drift-tracking`) — only the
 *     most recent [ClinicalConstants.PREDICTION_RECENCY_WINDOW_CYCLES] cycles feed the estimate, and the
 *     MEDIAN (not the mean) is used, so genuine life-stage drift is tracked without lurching on noise.
 *  2. **Skip-detection** (`robust-central-plus-skip-detection`) — a near-doubling cycle (a probable
 *     un-logged period) is excluded from the estimate, so one missed log can't inflate the forecast;
 *     a genuine long cycle (not near a 2×/3× multiple) is kept.
 *  3. **Empirical-Bayes shrinkage** (`empirical-bayes-shrinkage-cold-start`) — the expected length is a
 *     weight-blend of the user's own estimate and the population prior (29.3 d), where the personal
 *     weight w = n/(n+κ) GROWS with the number of cycles. New users get an honest wide prior-dominated
 *     estimate; the model personalizes itself automatically as data accumulates.
 *  4. **Personal-SD calibrated band** (`calibrated-confidence-tiers-coverage`) — the band width comes
 *     from the user's OWN SD (shrunk toward a population SD prior when data is thin), so it tightens as
 *     the user proves regular and widens when they're irregular. Never tighter than ±1 day (honesty rule).
 *  5. **Age widening** (`lifestage-gynage-band-widening`) — teens / perimenopause (U-shaped variability)
 *     get a wider band + confidence capped at MODERATE; this is life-stage-normal, not "irregular".
 *
 * Returns null when there isn't enough data to make ANY honest prediction (< 1 completed cycle).
 */
class PeriodPredictionEngineImpl : PeriodPredictionEngine {

    override fun predictNextPeriod(
        periodStartEpochDays: List<Long>,
        ageYears: Int?,
        todayEpochDay: Long,
    ): NextPeriodPrediction? {
        val starts = periodStartEpochDays.distinct().sorted()
        val lastStart = starts.lastOrNull() ?: return null
        val allCycleLengths = CycleCalculations.cycleLengthsDays(starts)
        if (allCycleLengths.size < ClinicalConstants.PREDICTION_MIN_CYCLES_TO_PREDICT) return null

        // (1) Recency window — only the most recent N cycles feed the estimate (drift tracking).
        val recent = allCycleLengths.takeLast(ClinicalConstants.PREDICTION_RECENCY_WINDOW_CYCLES)

        // (2) Skip-detection — drop near-doubling probable un-logged periods from the estimate.
        val windowMedian = median(recent)
        val used = recent.filterNot { isSkipCandidate(it, windowMedian) }.ifEmpty { recent }
        val n = used.size

        val personalCenter = median(used)
        val personalSd = if (used.size >= 2) sampleSd(used) else null

        // (3) Empirical-Bayes shrinkage — blend personal ↔ population prior, weighted by n.
        val w = n / (n + ClinicalConstants.PREDICTION_SHRINKAGE_KAPPA)
        val expectedLength = w * personalCenter + (1 - w) * ClinicalConstants.POP_MEAN_CYCLE_LENGTH_DAYS
        val expectedLengthDays = expectedLength.roundToInt()

        // (4) Band width from the user's OWN SD, shrunk toward an SD prior. Age extremes (teens /
        // perimenopause, U-shaped variability) use the WIDER between-woman prior — but the personal SD
        // still dominates as data grows (w→1), so a genuinely regular teen/peri user is NOT force-widened
        // (A4: gate the widening on observed SD too). Cold-start (n<3) also uses the wider prior.
        val ageAtypical = isAgeAtypical(ageYears)
        val priorSd = when {
            ageAtypical -> ClinicalConstants.POP_BETWEEN_WOMAN_SD_DAYS
            n >= ClinicalConstants.PREDICTION_MIN_CYCLES_FOR_CONFIDENCE -> ClinicalConstants.POP_WITHIN_WOMAN_SD_DAYS
            else -> ClinicalConstants.POP_BETWEEN_WOMAN_SD_DAYS
        }
        val effectiveSd = w * (personalSd ?: priorSd) + (1 - w) * priorSd

        val halfWidth = max(
            (ClinicalConstants.PREDICTION_BAND_COVERAGE_MULTIPLIER * effectiveSd).roundToInt(),
            ClinicalConstants.PREDICTION_BAND_MIN_HALF_WIDTH_DAYS,
        )

        val likely = lastStart + expectedLengthDays
        val confidence = confidenceTier(n, effectiveSd, ageAtypical)

        return NextPeriodPrediction(
            likelyStartEpochDay = likely,
            earliestStartEpochDay = likely - halfWidth,
            latestStartEpochDay = likely + halfWidth,
            confidence = confidence,
            basedOnCycleCount = n,
            expectedCycleLengthDays = expectedLengthDays,
            reason = reasonFor(n, effectiveSd, ageAtypical),
        )
    }

    // ── helpers ───────────────────────────────────────────────────────────────

    /** A cycle ≥ 1.5× the median AND near an integer multiple (2×/3×) of it → a probable un-logged period. */
    private fun isSkipCandidate(length: Int, median: Double): Boolean {
        if (median <= 0) return false
        if (length < ClinicalConstants.PREDICTION_SKIP_MIN_FACTOR * median) return false
        val tol = ClinicalConstants.PREDICTION_SKIP_MULTIPLE_TOLERANCE_DAYS
        val multiples = ClinicalConstants.PREDICTION_SKIP_MULTIPLE_MIN..ClinicalConstants.PREDICTION_SKIP_MULTIPLE_MAX
        return multiples.any { m -> abs(length - m * median) <= tol }
    }

    private fun isAgeAtypical(ageYears: Int?): Boolean = ageYears != null &&
        (ageYears < ClinicalConstants.PREDICTION_AGE_YOUNG_MAX_YEARS ||
            ageYears > ClinicalConstants.PREDICTION_AGE_OLDER_MIN_YEARS)

    private fun confidenceTier(n: Int, sd: Double, ageAtypical: Boolean): PredictionConfidence {
        if (n < ClinicalConstants.PREDICTION_MIN_CYCLES_FOR_CONFIDENCE) return PredictionConfidence.LOW
        val base = when {
            sd <= ClinicalConstants.PREDICTION_SD_HIGH_CONFIDENCE_MAX_DAYS &&
                n >= ClinicalConstants.PREDICTION_MIN_CYCLES_FOR_FULL_CONFIDENCE -> PredictionConfidence.HIGH
            sd <= ClinicalConstants.PREDICTION_SD_MODERATE_CONFIDENCE_MAX_DAYS -> PredictionConfidence.MODERATE
            else -> PredictionConfidence.LOW
        }
        // Age extremes cap confidence at MODERATE (A4): never claim HIGH where variability is life-stage-normal.
        return if (ageAtypical && base == PredictionConfidence.HIGH) PredictionConfidence.MODERATE else base
    }

    private fun reasonFor(n: Int, sd: Double, ageAtypical: Boolean): PredictionReason = when {
        n < ClinicalConstants.PREDICTION_MIN_CYCLES_FOR_CONFIDENCE -> PredictionReason.STILL_LEARNING
        ageAtypical -> PredictionReason.LIFESTAGE_VARIABLE
        sd <= ClinicalConstants.PREDICTION_SD_HIGH_CONFIDENCE_MAX_DAYS -> PredictionReason.REGULAR
        sd <= ClinicalConstants.PREDICTION_SD_MODERATE_CONFIDENCE_MAX_DAYS -> PredictionReason.SOMEWHAT_VARIABLE
        else -> PredictionReason.IRREGULAR
    }

    private fun median(values: List<Int>): Double {
        val s = values.sorted()
        val mid = s.size / 2
        return if (s.size % 2 == 1) s[mid].toDouble() else (s[mid - 1] + s[mid]) / 2.0
    }

    /** Sample (n−1) standard deviation. Caller guarantees size ≥ 2. */
    private fun sampleSd(values: List<Int>): Double {
        val mean = values.average()
        val variance = values.sumOf { (it - mean) * (it - mean) } / (values.size - 1)
        return sqrt(variance)
    }
}
