package com.hxxp.sable.domain.cycle

import com.hxxp.sable.data.clinical.ClinicalConstants

/**
 * Which FIGO axis a flag concerns, and in which direction. Stable codes — the UI maps these to warm,
 * non-diagnostic copy; never persist or renumber them casually.
 */
enum class CycleFlagAxis { FREQUENCY, REGULARITY, DURATION }

/** The specific non-diagnostic pattern observed. One code per distinct user-facing message. */
enum class CycleFlagCode(val axis: CycleFlagAxis) {
    /** Cycles arriving closer together than the FIGO normal band for the majority of the window. */
    CYCLE_SHORT(CycleFlagAxis.FREQUENCY),
    /** Cycles arriving further apart than the FIGO normal band for the majority of the window. */
    CYCLE_LONG(CycleFlagAxis.FREQUENCY),
    /** Cycle-to-cycle variation beyond the age-banded threshold across the window. */
    IRREGULAR(CycleFlagAxis.REGULARITY),
    /** Bleeding lasting beyond the FIGO "prolonged" bound for the majority of the window. */
    PROLONGED_BLEEDING(CycleFlagAxis.DURATION),
}

/**
 * One observed, NON-DIAGNOSTIC pattern plus the numbers behind it, so the UI can always explain the
 * "why" from the same values that tripped it (they can never drift apart).
 */
data class CycleFlag(
    val code: CycleFlagCode,
    /** The clinical threshold this axis crossed, in days — always sourced from [ClinicalConstants]. */
    val thresholdDays: Int,
    /**
     * How many of [consideredCount] showed the pattern. For [CycleFlagCode.IRREGULAR] the spread is a
     * property of the whole set, so this equals [consideredCount].
     */
    val affectedCount: Int,
    /** How many cycles / end-dated periods fell inside the reference window and were judged. */
    val consideredCount: Int,
    /** [CycleFlagCode.IRREGULAR] only: the observed shortest→longest variation in days. Null otherwise. */
    val observedVariationDays: Int? = null,
) {
    init {
        // Enforce the invariant at construction so the UI can never be handed an IRREGULAR flag with no
        // spread to report (which would render "…about 0 days apart", a sentence contradicting its own
        // heading on the honesty-critical surface). Only this engine constructs flags, and its tests
        // lock every path, so this can only fire on a future coding error — never on user data.
        require((code == CycleFlagCode.IRREGULAR) == (observedVariationDays != null)) {
            "IRREGULAR must carry observedVariationDays; every other code must leave it null"
        }
    }
}

/**
 * The non-diagnostic "worth mentioning to a clinician" flag engine (SCIENCE-FRAMEWORK.md §4).
 *
 * WHAT THIS IS NOT: it never diagnoses and never attributes a CAUSE. FIGO's PALM-COEIN classifies the
 * causes of abnormal uterine bleeding (polyp, adenomyosis, coagulopathy, …); §4.3/§4.80 is explicit that
 * "Sable must not attempt cause attribution — only flag the pattern and refer." This emits a PATTERN and
 * the numbers behind it; the clinician does the diagnosis.
 *
 * THE WINDOW RULE (§4.1, the core honesty guard): FIGO defines chronic AUB as an axis being out of range
 * for the **majority of the preceding ~6 months** ([ClinicalConstants.AUB_REFERENCE_WINDOW_MONTHS]), so a
 * SINGLE ODD CYCLE MUST NEVER TRIP A FLAG. That guarantee is enforced per axis, and the enforcement is
 * NOT uniform — each axis needs its own guard:
 *  - FREQUENCY / DURATION are per-cycle counts, so a strict majority (> half) of the in-window cycles is
 *    required. A majority of 2 needs BOTH, and of 3 needs 2 — either way ≥2 affected cycles, never one.
 *    The floor differs by axis on purpose ([ClinicalConstants.AUB_MIN_CYCLES_IN_WINDOW] vs
 *    [ClinicalConstants.AUB_MIN_INFREQUENT_CYCLES_IN_WINDOW]): where the pattern itself caps how much
 *    data can exist in a 6-month window (long cycles, an infrequent bleeder's periods) the floor is 2,
 *    because demanding 3 would silence the axis precisely for the users it exists to serve. Where the
 *    pattern implies plenty of data (short cycles — ~7 fit a window) the conservative default stands, so
 *    a lower floor can't reach into thin data for no gain.
 *  - REGULARITY is a SPREAD (max − min), which a single outlier can define entirely: a count-based
 *    majority is meaningless for it. It therefore gets an explicit leave-one-out robustness test
 *    ([isSpreadRobustToOneOutlier]) — the spread must survive removing the single most extreme cycle.
 *    Without this, one stressful 38-day month among 28-day cycles would trip a clinician referral.
 *
 * MISSING DATA IS NOT EVIDENCE: a forgotten period fuses two ~28-day cycles into one ~56-day cycle.
 * Such probable skips are EXCLUDED (not counted) from the timing axes via the shared
 * [CycleCalculations.isLikelyUnloggedSkip] — the same rule the prediction engine uses, so the two can
 * never disagree about whether a long cycle is a missed log or a real signal.
 *
 * LIFE STAGE: FIGO's frequency/regularity norms are validated for ages ~18–41 only. Adolescent and
 * perimenopausal variability is EXPECTED, not a finding (DATA-INTERCONNECTIONS E4/E5: teen norms run
 * 21–45 d, and peri swings belong on a life-stage card, "not a scary irregular alarm"). Note the
 * age-band fallback is conservative for a LABEL but anti-conservative for a FLAG — it would make
 * IRREGULAR *more* likely for exactly those users. So when the user has TOLD us an age outside the
 * validated band, the timing axes are suppressed and left to the (later) life-stage cards. An unknown
 * age falls back to the adult norms, matching the app-wide convention.
 *
 * CONTRACEPTION GATE (E6's principle — refuse to output a pattern the data can't support) [JUDGMENT]:
 * on a hormonal method the bleed is a withdrawal bleed whose TIMING is driven by the method, not the
 * ovary, so FREQUENCY and REGULARITY are suppressed — inferring an ovarian cycle from method-driven
 * bleeding would be reading a pattern the data cannot support. DURATION is NOT suppressed: how long
 * bleeding actually lasted is directly observed, and DATA-INTERCONNECTIONS E2 preserves exactly this
 * exception ("newly heavy/prolonged bleeding … still routes to a gentle 'worth mentioning'"). The UI
 * relabels it as "bleeding" rather than "periods" in that case (E1).
 *
 * KNOWN LIMITS (documented, not overlooked): cycles beyond ~120 days can leave <2 completed cycles in a
 * 6-month window, so infrequent-bleeding flags go quiet at that extreme — the proper cover is a dedicated
 * absent/infrequent-bleeding flag (§4 lists it), which needs a design that can distinguish "no periods"
 * from "stopped logging" and is deliberately deferred. A consistently under-logging user whose data is
 * *self-consistently* sparse cannot be detected by skip-exclusion either; the UI's "patterns Sable
 * noticed in what you've logged" framing is what keeps that honest.
 *
 * VOLUME is deliberately ABSENT here, not overlooked: §5 requires a validated PBAC score (product ×
 * saturation + clots + flooding) to screen for heavy menstrual bleeding, and Sable's ordinal flow tier is
 * not that. The HMB/anemia screen is its own later feature; flagging HMB from tier peaks would overclaim.
 * Intermenstrual bleeding (also §4-flag-worthy) likewise awaits a design that can't be fooled by
 * incompletely-logged periods.
 *
 * Pure and deterministic: no clock, DB, or Android — the caller passes [windowStartEpochDay] (calendar
 * month arithmetic belongs to the caller), so this is fully unit-testable and timezone-safe.
 */
object CycleFlagEngine {

    /**
     * @param history the user's aggregated cycle history (the single source the charts also draw from).
     * @param windowStartEpochDay first day of the ~6-month reference window; cycles/periods are anchored
     *   by their START day, so anything starting on/after this is judged.
     * @param ageYears drives the age-banded regularity threshold; null → the stricter adult default.
     * @param maskingActive true when the user records a hormonal method (see the contraception gate).
     * @return every tripped flag, or an empty list — the common, healthy, and honest outcome.
     */
    fun evaluate(
        history: CycleHistory,
        windowStartEpochDay: Long,
        ageYears: Int?,
        maskingActive: Boolean,
    ): List<CycleFlag> {
        val flags = mutableListOf<CycleFlag>()

        // The FIGO frequency/regularity norms are validated for ~18–41 only; outside it, variability is
        // expected physiology and belongs on a life-stage card, not a referral (E4/E5). Only suppress
        // when the user actually TOLD us — an unknown age falls back to the adult norms.
        val ageOutsideValidatedBand = ageYears != null &&
            (
                ageYears < ClinicalConstants.REGULARITY_BAND_YOUNGER_MIN_AGE ||
                    ageYears > ClinicalConstants.REGULARITY_BAND_OLDER_MAX_AGE
                )

        // FREQUENCY + REGULARITY read the ovarian cycle from bleeding TIMING → suppressed under a
        // hormonal method (which drives that timing itself) and outside the validated age band.
        if (!maskingActive && !ageOutsideValidatedBand) {
            val inWindow = history.cycleLengths
                .filter { it.counts && it.startEpochDay >= windowStartEpochDay }
                .map { it.lengthDays }
            // Drop probable un-logged periods BEFORE judging: absence of data is not evidence of a long
            // cycle. Median comes from the in-window set, matching the prediction engine's approach.
            val median = medianOf(inWindow)
            val lengths = inWindow.filterNot { CycleCalculations.isLikelyUnloggedSkip(it, median) }

            // FREQUENCY. At most one direction can hold a majority (both would need short+long > total),
            // so the two are mutually exclusive by construction — no contradictory pair. Their floors
            // differ deliberately (see the constants): SHORT keeps the conservative default because a
            // persistent short-cycler always has plenty of cycles in the window, so a lower floor would
            // buy no reach and only expose thin-data users; LONG needs the lower floor because the very
            // pattern it detects caps how many cycles can fit.
            val short = lengths.count { it < ClinicalConstants.CYCLE_LENGTH_NORMAL_MIN_DAYS }
            if (lengths.size >= ClinicalConstants.AUB_MIN_CYCLES_IN_WINDOW && isMajority(short, lengths.size)) {
                flags += CycleFlag(
                    code = CycleFlagCode.CYCLE_SHORT,
                    thresholdDays = ClinicalConstants.CYCLE_LENGTH_NORMAL_MIN_DAYS,
                    affectedCount = short,
                    consideredCount = lengths.size,
                )
            }
            val long = lengths.count { it > ClinicalConstants.CYCLE_LENGTH_NORMAL_MAX_DAYS }
            if (lengths.size >= ClinicalConstants.AUB_MIN_INFREQUENT_CYCLES_IN_WINDOW &&
                isMajority(long, lengths.size)
            ) {
                flags += CycleFlag(
                    code = CycleFlagCode.CYCLE_LONG,
                    thresholdDays = ClinicalConstants.CYCLE_LENGTH_NORMAL_MAX_DAYS,
                    affectedCount = long,
                    consideredCount = lengths.size,
                )
            }

            // REGULARITY is a property of the whole window (a spread), not a per-cycle count — so the
            // majority rule cannot express "not a one-off" here. The leave-one-out test does.
            val variation = CycleCalculations.cycleLengthVariationDays(lengths)
            if (lengths.size >= ClinicalConstants.AUB_MIN_CYCLES_IN_WINDOW &&
                variation != null &&
                !CycleCalculations.isRegular(variation, ageYears) &&
                isSpreadRobustToOneOutlier(lengths, ageYears)
            ) {
                flags += CycleFlag(
                    code = CycleFlagCode.IRREGULAR,
                    thresholdDays = ClinicalConstants.regularityVariationMaxDays(ageYears),
                    affectedCount = lengths.size,
                    consideredCount = lengths.size,
                    observedVariationDays = variation,
                )
            }
        }

        // DURATION is a DIRECT observation of how long bleeding lasted — meaningful (and worth raising)
        // whether or not a method is driving the cycle, so it is never suppressed. That includes bleeds from
        // before a change of birth control: they still happened, and still matter to a clinician.
        val durations = history.periodDurations
            .filter { it.startEpochDay >= windowStartEpochDay }
            .map { it.durationDays }
        // Shares the INFREQUENT floor: a user whose cycles run long also has few end-dated periods in the
        // window, so the default floor would silence prolonged bleeding for exactly those users.
        if (durations.size >= ClinicalConstants.AUB_MIN_INFREQUENT_CYCLES_IN_WINDOW) {
            val prolonged = durations.count { !CycleCalculations.isDurationNormal(it) }
            if (isMajority(prolonged, durations.size)) {
                flags += CycleFlag(
                    code = CycleFlagCode.PROLONGED_BLEEDING,
                    thresholdDays = ClinicalConstants.BLEEDING_DURATION_NORMAL_MAX_DAYS,
                    affectedCount = prolonged,
                    consideredCount = durations.size,
                )
            }
        }

        return flags
    }

    /** FIGO's "majority of the window" = STRICTLY more than half. Exactly half is not a majority. */
    private fun isMajority(count: Int, total: Int): Boolean = total > 0 && count * 2 > total

    /**
     * The REGULARITY guard against a one-off (SCIENCE-FRAMEWORK.md §4.1). The spread is max − min, so a
     * SINGLE unusual cycle defines it by itself — one stressful 38-day month among 28-day cycles yields
     * a 10-day spread and would otherwise trip a clinician referral. A spread only counts as a genuine
     * pattern if it SURVIVES removing the single most extreme cycle: since only the longest or the
     * shortest can move max − min, it is enough to re-test with each of those dropped. If either removal
     * brings the spread back inside the band, one cycle was responsible and we must stay quiet.
     *
     * Needs ≥3 cycles: with 2, dropping one leaves a single cycle and there is no spread left to judge —
     * and no way to say which of the two was the odd one. Staying quiet is the honest answer there.
     */
    private fun isSpreadRobustToOneOutlier(lengths: List<Int>, ageYears: Int?): Boolean {
        if (lengths.size < MIN_CYCLES_FOR_SPREAD) return false
        val sorted = lengths.sorted()
        val withoutLongest = CycleCalculations.cycleLengthVariationDays(sorted.dropLast(1))
        val withoutShortest = CycleCalculations.cycleLengthVariationDays(sorted.drop(1))
        return withoutLongest != null && withoutShortest != null &&
            !CycleCalculations.isRegular(withoutLongest, ageYears) &&
            !CycleCalculations.isRegular(withoutShortest, ageYears)
    }

    /** Median cycle length of the in-window set, for skip detection. 0.0 when empty (disables it). */
    private fun medianOf(lengths: List<Int>): Double {
        if (lengths.isEmpty()) return 0.0
        val sorted = lengths.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[mid].toDouble() else (sorted[mid - 1] + sorted[mid]) / 2.0
    }

    /** A spread can only be tested for one-outlier robustness once three cycles exist (see above). */
    private const val MIN_CYCLES_FOR_SPREAD = 3
}
