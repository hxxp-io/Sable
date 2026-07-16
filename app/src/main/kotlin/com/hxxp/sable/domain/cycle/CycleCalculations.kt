package com.hxxp.sable.domain.cycle

import com.hxxp.sable.data.clinical.ClinicalConstants
import kotlin.math.abs

/**
 * Pure, deterministic cycle math for the four FIGO "menstrual vital sign" axes — FREQUENCY,
 * REGULARITY, DURATION, VOLUME (Part D guardrail #6: these must ALWAYS be computable/chartable).
 *
 * No Android dependencies and NO clock access — every input is explicit (epoch-day Longs), so the
 * functions are fully unit-testable, offline, and timezone-safe.
 *
 * HONESTY RULE (CLAUDE.md §B.3): these compute VALUES and non-diagnostic in/out-of-normal-range
 * booleans only. They never diagnose. User-facing flag messaging (the "why" + "consider a
 * clinician" nudge, applied over the FIGO 6-month window) is a later phase built on top of these.
 *
 * All clinical thresholds come from [ClinicalConstants] — no magic numbers (guardrail #8).
 */
object CycleCalculations {

    /**
     * FREQUENCY input: cycle lengths in days (start-to-start), derived from period start dates.
     * Needs ≥ 2 starts; returns an empty list otherwise. Input need not be pre-sorted.
     */
    fun cycleLengthsDays(periodStartEpochDays: List<Long>): List<Int> {
        if (periodStartEpochDays.size < 2) return emptyList()
        return periodStartEpochDays.sorted().zipWithNext { earlier, later -> (later - earlier).toInt() }
    }

    /**
     * DURATION: inclusive bleeding duration in days, or null if the period is ongoing
     * ([endEpochDay] == null) or the dates are invalid ([endEpochDay] < [startEpochDay]).
     */
    fun bleedingDurationDays(startEpochDay: Long, endEpochDay: Long?): Int? {
        if (endEpochDay == null || endEpochDay < startEpochDay) return null
        return (endEpochDay - startEpochDay + 1).toInt()
    }

    /** FREQUENCY: is one cycle length within the FIGO normal band [24, 38] days? */
    fun isCycleLengthNormal(cycleLengthDays: Int): Boolean =
        cycleLengthDays in
            ClinicalConstants.CYCLE_LENGTH_NORMAL_MIN_DAYS..ClinicalConstants.CYCLE_LENGTH_NORMAL_MAX_DAYS

    /** DURATION: is bleeding duration within normal (≤ 8 days)? */
    fun isDurationNormal(durationDays: Int): Boolean =
        durationDays <= ClinicalConstants.BLEEDING_DURATION_NORMAL_MAX_DAYS

    /**
     * REGULARITY: cycle-to-cycle variation = (longest − shortest) cycle length over the window.
     * Needs ≥ 2 cycle lengths (≥ 3 periods); returns null when there isn't enough data to judge
     * regularity (FIGO regularity is defined over multiple cycles).
     */
    fun cycleLengthVariationDays(cycleLengthsDays: List<Int>): Int? {
        if (cycleLengthsDays.size < 2) return null
        return cycleLengthsDays.max() - cycleLengthsDays.min()
    }

    /**
     * REGULARITY: is the [variationDays] within the AGE-BANDED threshold?
     * (≤ 9 for ages 18–25, ≤ 7 for ages 26–41, stricter default ≤ 7 when age is unknown/out-of-band.)
     */
    fun isRegular(variationDays: Int, ageYears: Int?): Boolean =
        variationDays <= ClinicalConstants.regularityVariationMaxDays(ageYears)

    /**
     * Is [cycleLengthDays] more likely an UN-LOGGED PERIOD than a genuinely long cycle?
     *
     * A user who forgets to log one period turns two ~28-day cycles into a single ~56-day one. Such a
     * cycle is an artefact of missing data, not a signal: treating it as evidence would both skew
     * prediction and (worse) tell a healthy user her cycles are lengthening. A length counts as a
     * probable skip only if it is BOTH far above the user's own median ([ClinicalConstants.PREDICTION_SKIP_MIN_FACTOR])
     * AND lands near an integer multiple of it (2× = one missed log, 3× = two), within
     * [ClinicalConstants.PREDICTION_SKIP_MULTIPLE_TOLERANCE_DAYS].
     *
     * Note this deliberately does NOT catch a genuinely infrequent bleeder: if the median IS ~90 days,
     * a 90-day cycle is not 1.5× the median, so it is correctly treated as real data, not a skip.
     *
     * Shared by the prediction engine and the flag engine so the two can never disagree about whether a
     * given cycle is a missed log or pathology.
     */
    fun isLikelyUnloggedSkip(cycleLengthDays: Int, medianCycleLengthDays: Double): Boolean {
        if (medianCycleLengthDays <= 0) return false
        if (cycleLengthDays < ClinicalConstants.PREDICTION_SKIP_MIN_FACTOR * medianCycleLengthDays) return false
        val tolerance = ClinicalConstants.PREDICTION_SKIP_MULTIPLE_TOLERANCE_DAYS
        return (ClinicalConstants.PREDICTION_SKIP_MULTIPLE_MIN..ClinicalConstants.PREDICTION_SKIP_MULTIPLE_MAX)
            .any { multiple -> abs(cycleLengthDays - multiple * medianCycleLengthDays) <= tolerance }
    }

    /** VOLUME: is a per-cycle estimated volume (mL) within the normal band [5, 80]? */
    fun isFlowVolumeNormalMl(volumeMl: Int): Boolean =
        volumeMl in ClinicalConstants.FLOW_VOLUME_NORMAL_MIN_ML..ClinicalConstants.FLOW_VOLUME_NORMAL_MAX_ML

    /**
     * VOLUME (screen): does a PBAC score cross the HMB screen threshold (> 100)? This is a SCREEN,
     * not a diagnosis (SCIENCE-FRAMEWORK.md §5); the exact cutoff varies in the literature (50–185).
     */
    fun pbacIndicatesHmbScreen(pbacScore: Int): Boolean =
        pbacScore > ClinicalConstants.PBAC_HMB_SCREEN_THRESHOLD
}
