package com.hxxp.sable.domain.prediction

import com.hxxp.sable.data.clinical.ClinicalConstants
import com.hxxp.sable.domain.cycle.CycleCalculations
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min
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
 *     weight-blend of the user's own estimate and the population prior (29.3 d), with the personal
 *     weight w = n/(n+κ_mean) where κ_mean = σ²within/σ²between (EB-derived, 0.25). Because women differ
 *     from each other far more than a woman's own cycles differ from themselves, even ONE logged cycle
 *     earns 80% weight — the prediction leans on HER from the start, and the honest uncertainty lives in
 *     the BAND, not in dragging the centre toward the population mean.
 *  4. **Personal-SD calibrated band** (`calibrated-confidence-tiers-coverage`) — the band width comes
 *     from the user's OWN SD, shrunk toward a population SD prior on a deliberately SLOWER schedule
 *     (κ_sd): a variance estimated from 2–3 cycles is mostly noise, so early bands stay honestly wide.
 *     Never tighter than ±[ClinicalConstants.PREDICTION_BAND_MIN_HALF_WIDTH_DAYS] days (honesty rule).
 *  5. **Age widening** (`lifestage-gynage-band-widening`) — teens / perimenopause (U-shaped variability)
 *     get a wider band + confidence capped at MODERATE; this is life-stage-normal, not "irregular".
 *
 *  6. **This cycle's own signs** — a positive ovulation test or temperature rise moves the estimate, because
 *     the time from ovulation to the next period varies less than the time before it ([OvulationSigns]).
 *  7. **Days that pass** — each day without a period rules that day out ([OnsetWindow]).
 *
 * Returns null when there isn't enough data to make ANY honest prediction (< 1 completed cycle).
 */
class PeriodPredictionEngineImpl : PeriodPredictionEngine {

    override fun predictNextPeriod(
        periodStartEpochDays: List<Long>,
        ageYears: Int?,
        todayEpochDay: Long,
        leaveOutCycleStarts: Set<Long>,
        signs: CycleSigns,
    ): NextPeriodPrediction? {
        val starts = periodStartEpochDays.distinct().sorted()
        val lastStart = starts.lastOrNull() ?: return null
        val allCycles = starts.zipWithNext { start, next -> Cycle(start, next) }
            .filterNot { it.start in leaveOutCycleStarts }
        if (allCycles.size < ClinicalConstants.PREDICTION_MIN_CYCLES_TO_PREDICT) return null

        // (1) Recency window — only the most recent N cycles feed the estimate (drift tracking).
        val recent = allCycles.takeLast(ClinicalConstants.PREDICTION_RECENCY_WINDOW_CYCLES)

        // (2) Skip-detection — drop near-doubling probable un-logged periods from the estimate.
        val windowMedian = median(recent.map { it.length })
        val logged = recent.filterNot { isSkipCandidate(it.length, windowMedian) }.ifEmpty { recent }
        val used = logged.map { it.length }
        val n = used.size

        val personalCenter = median(used)
        val personalSd = if (used.size >= 2) sampleSd(used) else null

        // (3) Empirical-Bayes shrinkage — blend personal ↔ population prior. The MEAN and the SD use
        // DIFFERENT schedules on purpose: κ_mean is the EB-derived σ²within/σ²between (a mean from even
        // one cycle is quite informative, because women differ from each other far more than a woman's
        // own cycles differ from themselves), while the SD keeps a slower schedule because a variance
        // estimated from 2–3 cycles is mostly noise (see the two constants' KDoc).
        val wMean = n / (n + ClinicalConstants.PREDICTION_SHRINKAGE_KAPPA_MEAN)
        val expectedLength =
            wMean * personalCenter + (1 - wMean) * ClinicalConstants.POP_MEAN_CYCLE_LENGTH_DAYS
        var expectedLengthDays = expectedLength.roundToInt()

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
        val wSd = n / (n + ClinicalConstants.PREDICTION_SHRINKAGE_KAPPA_SD)
        var effectiveSd = wSd * (personalSd ?: priorSd) + (1 - wSd) * priorSd

        var confidence = confidenceTier(n, effectiveSd, ageAtypical)
        var reason = reasonFor(n, effectiveSd, ageAtypical)

        val fromPastCycles = OnsetWindow(expectedLengthDays, effectiveSd).initial

        // (6) A sign of ovulation in this cycle, weighed against the calendar by how far each is usually off. The
        // further apart they are, the less this cycle is following the calendar, so the less the calendar counts.
        val sign = OvulationSigns.inCycle(lastStart, todayEpochDay + 1, signs)
        if (sign != null) {
            val signLength = sign.epochDay - lastStart + daysFromSignToPeriod(sign.source, allCycles, signs)
            val apart = abs(signLength - expectedLength)
            val calendarSd = hypot(effectiveSd, apart * ClinicalConstants.OVULATION_SIGN_CALENDAR_DOUBT)
            val signSd = ClinicalConstants.OVULATION_SIGN_TO_PERIOD_SD_DAYS
            val signWeight = 1 / (signSd * signSd)
            val calendarWeight = 1 / (calendarSd * calendarSd)
            expectedLengthDays =
                ((signLength * signWeight + expectedLength * calendarWeight) / (signWeight + calendarWeight)).roundToInt()
            effectiveSd = min(calendarSd, signSd)
            // A sign never raises confidence: one test can be wrong, and a few cycles stay few.
            if (apart > ClinicalConstants.OVULATION_SIGNS_MAX_DISAGREEMENT_DAYS) {
                confidence = minOf(confidence, PredictionConfidence.MODERATE)
            }
            reason = PredictionReason.OVULATION_SIGN
        }

        // (7) Rule out the days that have passed. Far past the estimate an unlogged period is likelier than a
        // very long cycle, so the first window is shown as passed instead of moving on forever.
        val day = (todayEpochDay - lastStart).toInt()
        val onset = OnsetWindow(expectedLengthDays, effectiveSd)
        val pastFirstWindow = day > onset.initial.latest
        val movesOn = !pastFirstWindow || day < ClinicalConstants.PREDICTION_SKIP_MIN_FACTOR * expectedLengthDays
        val window = if (movesOn) onset.on(day) else onset.initial
        if (pastFirstWindow) {
            confidence = PredictionConfidence.LOW
            if (movesOn) reason = PredictionReason.RUNNING_LONG
        }

        return NextPeriodPrediction(
            likelyStartEpochDay = lastStart + window.likely,
            earliestStartEpochDay = lastStart + window.earliest,
            latestStartEpochDay = lastStart + window.latest,
            confidence = confidence,
            basedOnCycleCount = n,
            expectedCycleLengthDays = expectedLengthDays,
            reason = reason,
            expectedStartEpochDay = lastStart + expectedLengthDays,
            firstExpectedByEpochDay = lastStart + min(fromPastCycles.latest, onset.initial.latest),
            ovulationSignLogged = OvulationSigns.anyInCycle(lastStart, todayEpochDay + 1, signs),
        )
    }

    private data class Cycle(val start: Long, val next: Long) {
        val length: Int get() = (next - start).toInt()
    }

    /** The user's own usual gap, leaning on the published one until there are a few cycles to learn from. */
    private fun daysFromSignToPeriod(source: OvulationSource, cycles: List<Cycle>, signs: CycleSigns): Double {
        val own = cycles.mapNotNull { cycle ->
            OvulationSigns.inCycle(cycle.start, cycle.next, signs)?.takeIf { it.source == source }?.let { cycle.next - it.epochDay }
        }.filter { it in ClinicalConstants.POP_LUTEAL_CI_LOW_DAYS..ClinicalConstants.POP_LUTEAL_CI_HIGH_DAYS + 1 }
        val prior = ClinicalConstants.OVULATION_SIGN_PRIOR_CYCLES
        return (own.sum() + prior * source.usualDaysToPeriod) / (own.size + prior)
    }

    // ── helpers ───────────────────────────────────────────────────────────────

    /**
     * A cycle ≥ 1.5× the median AND near an integer multiple (2×/3×) of it → a probable un-logged period.
     * Delegates to the shared [CycleCalculations.isLikelyUnloggedSkip] so this engine and the
     * non-diagnostic flag engine can never disagree about whether a long cycle is a missed log.
     */
    private fun isSkipCandidate(length: Int, median: Double): Boolean =
        CycleCalculations.isLikelyUnloggedSkip(length, median)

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
