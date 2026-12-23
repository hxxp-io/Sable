package com.hxxp.sable.data.clinical

/**
 * ClinicalConstants — the SINGLE SOURCE OF TRUTH for every clinical threshold and
 * population-calibration value used anywhere in Sable.
 *
 * GUARDRAIL (CLAUDE.md §D.8 / §B.7): No clinical number may be written as a magic
 * literal anywhere else in the codebase. Prediction, flagging, and scoring features
 * reference these named constants only. If a value must change, it changes HERE, with
 * updated provenance — never inline.
 *
 * Provenance & evidence grades follow SCIENCE-FRAMEWORK.md. Grade key:
 *   🟢 well-established (multiple independent [T1], or [T1]+[T2] agreement)
 *   🟡 moderate (some [T1], mixed or limited)
 *   🔴 thin / contested (implement conservatively or not at all)
 * Tier key: [T1] peer-reviewed primary study/meta-analysis · [T2] clinical-society guideline/consensus.
 *
 * These constants are population PRIORS and normal-range BOUNDS. Per SCIENCE-FRAMEWORK.md
 * §0 and §8, every predictive feature must PERSONALIZE to the user's own logged history and
 * express uncertainty as a RANGE — never present a population mean as the user's truth.
 *
 * IMPORTANT — the honesty rule (CLAUDE.md §B.3): the app NEVER diagnoses. Constants here
 * define non-diagnostic "worth mentioning to a clinician" thresholds only.
 */
object ClinicalConstants {

    // ─────────────────────────────────────────────────────────────────────────
    // Cycle length (start-to-start), the "menstrual vital sign" — FREQUENCY axis.
    // FIGO System 1 normal frequency 24–38 days.
    // Provenance: FIGO Systems 1 & 2 (Munro et al., Int J Gynecol Obstet 2018) [T2];
    //             StatPearls "Abnormal Uterine Bleeding" 2025 [T2]. Grade: 🟢
    // ─────────────────────────────────────────────────────────────────────────
    const val CYCLE_LENGTH_NORMAL_MIN_DAYS: Int = 24
    const val CYCLE_LENGTH_NORMAL_MAX_DAYS: Int = 38

    // ─────────────────────────────────────────────────────────────────────────
    // Bleeding duration — DURATION axis. Normal upper bound; "prolonged" if exceeded.
    // Source variance noted (SCIENCE-FRAMEWORK.md §9): StatPearls cites "2–7 days";
    // FIGO/others cite ≤8. We keep ≤8 as the flag threshold and document the 7-day alternate.
    // Provenance: FIGO 2018 [T2]; StatPearls 2025 [T2]. Grade: 🟢
    // ─────────────────────────────────────────────────────────────────────────
    const val BLEEDING_DURATION_NORMAL_MAX_DAYS: Int = 8
    /** Documented alternate lower bound from StatPearls ("2–7 days"). Not the active threshold. */
    const val BLEEDING_DURATION_ALTERNATE_MAX_DAYS: Int = 7
    /**
     * How long an OPEN period (one the user never closed) keeps counting as bleeding.
     *
     * [JUDGMENT] — not a clinical threshold. Nothing in the app ever reminds the user to close a
     * period (Phase 7 reminders do not exist), so an un-ended period previously covered every day from
     * its start to today, forever: the calendar painted a growing month-long bleed, Home asserted in
     * the present tense that she was still bleeding on cycle day 40, and the phase calculator held her
     * in MENSTRUAL indefinitely.
     *
     * Set to twice [BLEEDING_DURATION_NORMAL_MAX_DAYS]: comfortably beyond any genuine period (FIGO
     * calls >8 days prolonged, so 16 never truncates a real bleed a user is still living through),
     * while short enough that a forgotten one stops masquerading as current. This bounds DISPLAY and
     * LIVE STATE only — the stored row is untouched, so the user can still close it accurately later
     * and the true duration is preserved.
     */
    const val OPEN_PERIOD_STALE_AFTER_DAYS: Int = BLEEDING_DURATION_NORMAL_MAX_DAYS * 2
    /**
     * Fallback period (bleeding) length in days for DISPLAY only (the cycle graphic's "period" range),
     * used when the user hasn't logged enough period end-dates to estimate their own. Average menstrual
     * bleeding is ~5 days (normal 2–7). Provenance: StatPearls/FIGO 2018 [T2]. Grade: 🟢
     */
    const val PERIOD_LENGTH_DEFAULT_DAYS: Int = 5
    /**
     * The "pre-period" (premenstrual) DISPLAY window in days, shown on the cycle graphic as the run-up
     * to the next period. Aligned with the premenstrual symptom window (C-PASS days −7..−1); a 5-day
     * window keeps the graphic legible. Provenance: C-PASS (Eisenlohr-Moul 2017) [T1]. Grade: 🟡 (display)
     */
    const val PREMENSTRUAL_WINDOW_DAYS: Int = 5

    // ─────────────────────────────────────────────────────────────────────────
    // Regularity — REGULARITY axis. AGE-BANDED per FIGO 2018 (SCIENCE-FRAMEWORK.md §3/§9),
    // refining the old single "~7–9 day" figure in CLAUDE.md §B.7.
    // Cycle-to-cycle variation (shortest→longest over the reference window) at or below the
    // band is "regular"; beyond it is "irregular".
    //   ages 18–25: ≤ 9 days ;  ages 26–41: ≤ 7 days ;  age unknown → default to ≤ 7 (stricter/adult).
    // Provenance: FIGO 2018 revision (Munro et al. 2018) [T2]. Grade: 🟢
    // ─────────────────────────────────────────────────────────────────────────
    const val REGULARITY_VARIATION_MAX_DAYS_AGE_18_25: Int = 9
    const val REGULARITY_VARIATION_MAX_DAYS_AGE_26_41: Int = 7
    /** Fallback used when the user's age is unknown — the stricter adult band. */
    const val REGULARITY_VARIATION_MAX_DAYS_DEFAULT: Int = 7
    const val REGULARITY_BAND_YOUNGER_MIN_AGE: Int = 18
    const val REGULARITY_BAND_YOUNGER_MAX_AGE: Int = 25
    const val REGULARITY_BAND_OLDER_MIN_AGE: Int = 26
    const val REGULARITY_BAND_OLDER_MAX_AGE: Int = 41

    /**
     * Age-banded regularity threshold. Returns the maximum cycle-to-cycle variation (days)
     * that still counts as "regular" for the given age. Null age → the stricter default.
     *
     * Deliberately branch-explicit (no magic numbers) so the clinical logic is auditable.
     */
    fun regularityVariationMaxDays(ageYears: Int?): Int = when {
        ageYears == null -> REGULARITY_VARIATION_MAX_DAYS_DEFAULT
        ageYears in REGULARITY_BAND_YOUNGER_MIN_AGE..REGULARITY_BAND_YOUNGER_MAX_AGE ->
            REGULARITY_VARIATION_MAX_DAYS_AGE_18_25
        ageYears in REGULARITY_BAND_OLDER_MIN_AGE..REGULARITY_BAND_OLDER_MAX_AGE ->
            REGULARITY_VARIATION_MAX_DAYS_AGE_26_41
        // Outside the studied 18–41 band (adolescents <18, ages >41 toward perimenopause) the
        // FIGO bands are not validated; fall back to the stricter default rather than overclaim.
        else -> REGULARITY_VARIATION_MAX_DAYS_DEFAULT
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Flow volume — VOLUME axis. Normal total ~5–80 mL. Above 80 mL (or if it interferes
    // with quality of life) = Heavy Menstrual Bleeding (HMB). HMB is the biggest menstrual
    // contributor to iron-deficiency anemia.
    // Provenance: StatPearls 2025 [T2]; FIGO 2018 [T2]. Grade: 🟢
    // ─────────────────────────────────────────────────────────────────────────
    const val FLOW_VOLUME_NORMAL_MIN_ML: Int = 5
    const val FLOW_VOLUME_NORMAL_MAX_ML: Int = 80

    // PBAC (Pictorial Blood Assessment Chart) screen thresholds (SCIENCE-FRAMEWORK.md §5).
    // PBAC is a SCREEN, not a diagnosis; exact cutoff varies by study (literature range 50–185).
    //   >100 → correlates with HMB (>80 mL) — primary screen threshold. Grade: 🟢 (as a screen) / 🟡 (exact cutoff)
    //   ≥150 → anemia-associated (OR 3.56) — stronger nudge. Grade: 🟢
    // Provenance: Higham 1990 / PMC11665629 [T1]; PMC11266725 [T1]; systematic review PMC7011238 [T1].
    const val PBAC_HMB_SCREEN_THRESHOLD: Int = 100
    const val PBAC_ANEMIA_ASSOCIATED_THRESHOLD: Int = 150
    /** Documented literature spread of proposed PBAC cutoffs — for comments/UI honesty, not a threshold. */
    const val PBAC_LITERATURE_CUTOFF_MIN: Int = 50
    const val PBAC_LITERATURE_CUTOFF_MAX: Int = 185

    // Standard PBAC item weights (Higham 1990): points per pad/tampon by saturation, per clot, per
    // flooding episode. Only PADS and TAMPONS carry validated weights — cups/discs/underwear have none
    // (DATA-INTERCONNECTIONS §4: never synthesise), so days using them make a cycle's score a stated
    // LOWER BOUND, never a guess. Provenance: Higham et al. 1990 (via PMC11665629) [T1] 🟢.
    const val PBAC_PAD_LIGHT: Int = 1
    const val PBAC_PAD_MODERATE: Int = 5
    const val PBAC_PAD_SOAKED: Int = 20
    const val PBAC_TAMPON_LIGHT: Int = 1
    const val PBAC_TAMPON_MODERATE: Int = 5
    const val PBAC_TAMPON_SOAKED: Int = 10
    const val PBAC_CLOT_SMALL: Int = 1
    const val PBAC_CLOT_LARGE: Int = 5
    const val PBAC_FLOODING_EACH: Int = 5

    // ─────────────────────────────────────────────────────────────────────────
    // Ovulation & fertile window. THE HONESTY RULE lives here (CLAUDE.md §B.3).
    // Ovulation is NOT fixed at day 14: Wilcox 2000 found ovulation spanned days 10–22,
    // only ~10% of regular-28-day women ovulated on day 14, and the clinically-predicted
    // window fell entirely within calendar-predicted days in only ~30% of women.
    // Fertile window ≈ 6 days = ovulation day + the 5 preceding days (sperm survival).
    // Provenance: Wilcox, Dunson & Baird, BMJ 2000 [T1]; FIGO [T2]. Grade: 🟢
    // ─────────────────────────────────────────────────────────────────────────
    const val OVULATION_DAY_IS_FIXED: Boolean = false
    const val FERTILE_WINDOW_LENGTH_DAYS: Int = 6
    const val OVULATION_OBSERVED_EARLIEST_CYCLE_DAY: Int = 10
    const val OVULATION_OBSERVED_LATEST_CYCLE_DAY: Int = 22
    const val EGG_VIABILITY_HOURS_MIN: Int = 12
    const val EGG_VIABILITY_HOURS_MAX: Int = 24
    const val SPERM_VIABILITY_DAYS_MAX: Int = 5
    /**
     * Average error of CALENDAR-ONLY ovulation prediction (days). The fertile-window band
     * must be at least this wide in calendar-only mode. [T1]-derived, Grade: 🟡
     * (pin the primary cite before overclaiming). Body-signal logging tightens this (SCIENCE §2).
     */
    const val CALENDAR_ONLY_OVULATION_AVG_ERROR_DAYS: Double = 3.44

    // ─────────────────────────────────────────────────────────────────────────
    // Population calibration values (PRIORS ONLY — never override the user's own history).
    // SCIENCE-FRAMEWORK.md §0/§3. DO NOT hardcode a 14-day luteal phase.
    // Provenance: Natural Cycles 612,613 cycles, npj Digital Medicine 2019 [T1] 🟢;
    //             Clearblue app dataset, Hum Reprod Open 2020 hoaa011 [T1] 🟢.
    // ─────────────────────────────────────────────────────────────────────────
    const val POP_MEAN_CYCLE_LENGTH_DAYS: Double = 29.3
    const val POP_MEAN_FOLLICULAR_DAYS: Double = 16.9
    const val POP_MEAN_LUTEAL_DAYS: Double = 12.4
    const val POP_LUTEAL_CI_LOW_DAYS: Int = 7
    const val POP_LUTEAL_CI_HIGH_DAYS: Int = 17
    /** Gentle age trend: cycle length shortens ~0.18 d/yr from age 25→45 (prior only, if enough history). */
    const val POP_CYCLE_SHORTENING_DAYS_PER_YEAR: Double = 0.18
    const val POP_CYCLE_SHORTENING_START_AGE: Int = 25
    const val POP_CYCLE_SHORTENING_END_AGE: Int = 45

    // ─────────────────────────────────────────────────────────────────────────
    // Prediction accuracy guardrail (SCIENCE-FRAMEWORK.md §1). Internal target RMSE for
    // regular users with sufficient history is ~1.5–2 days. The UI must NOT imply better.
    // Provenance: de Paula Oliveira et al., Sci Reports 2021 (RMSE ≈ 1.64 d, 16,524 cycles) [T1]. That was one model on
    // athletes' data, so for Sable's users it is a goal, not a measured result. Grade: 🟡
    // ─────────────────────────────────────────────────────────────────────────
    const val PREDICTION_TARGET_RMSE_DAYS_MIN: Double = 1.5
    const val PREDICTION_TARGET_RMSE_DAYS_MAX: Double = 2.0
    /**
     * Below this many logged cycles the model is "still learning your pattern": widen the band
     * and say why (SCIENCE §1.3). Judgment-set to 3 per §1.3's "first ~3 logged cycles".
     */
    const val PREDICTION_MIN_CYCLES_FOR_CONFIDENCE: Int = 3

    // ─────────────────────────────────────────────────────────────────────────
    // Adaptive / self-correcting prediction-engine parameters (DATA-INTERCONNECTIONS.md §3A,
    // SCIENCE-FRAMEWORK.md §0/§1). These make the engine PERSONALIZE and ADAPT as data grows:
    // empirical-Bayes shrinkage blends the user's own robust estimate with the population prior,
    // weighted by how many cycles they've logged; the band width comes from the user's OWN SD.
    // Provenance: Bull/Natural Cycles npj Digit Med 2019 (within-woman SD ~2.6 d, between-woman
    // ~5.2 d) [T1] 🟢; Li & Urteaga JAMIA 2022 (hierarchical borrowing / shrinkage) [T1] 🟢;
    // Efron–Morris / James–Stein empirical-Bayes (statistical canon). Multipliers are [JUDGMENT]
    // calibrated to the evidence (band coverage, skip tolerance), not themselves trial-validated.
    // ─────────────────────────────────────────────────────────────────────────
    /** Minimum completed cycles (= period starts − 1) before any prediction is offered at all. */
    const val PREDICTION_MIN_CYCLES_TO_PREDICT: Int = 1
    /** Cycles needed before the engine may claim HIGH confidence ("full personalization", SCIENCE §1). */
    const val PREDICTION_MIN_CYCLES_FOR_FULL_CONFIDENCE: Int = 6
    /**
     * Empirical-Bayes shrinkage for the expected-length (MEAN) estimate: personal weight = n / (n + κ).
     *
     * κ is NOT a free tuning knob. Under the standard normal–normal empirical-Bayes model the posterior
     * mean is (n·ȳ + (σ²/τ²)·μ)/(n + σ²/τ²), so κ ≡ σ²_within / σ²_between — computable directly from
     * the two SD priors declared below: 2.6² / 5.2² = 0.25. Because between-woman spread is TWICE
     * within-woman spread, a user's own cycles are highly informative about her own mean, and the weight
     * on her data should rise fast (n=1 → 80%). The previous value of 4.0 (n=1 → 20%) treated the
     * population as ~16× more homogeneous than the cited evidence and systematically dragged every
     * estimate toward 29.3 — a woman with twelve flawless 40-day cycles was predicted at 37, outside her
     * own band, while labelled "very consistent / high confidence". Verified independently three times
     * (two validators + a hand derivation) before changing; INSIGHTS-PLAN.md §5c F3-0 records the audit.
     * Provenance: Bull/Natural Cycles npj Digit Med 2019 (the SD priors) [T1] 🟢; Efron–Morris EB canon.
     */
    const val PREDICTION_SHRINKAGE_KAPPA_MEAN: Double = 0.25

    /**
     * Separate, deliberately SLOWER shrinkage schedule for the band-width (SD) estimate. The EB κ above
     * is optimal for the mean, but a sample SD from 2–3 cycles is far noisier than a sample mean (its
     * sampling error shrinks with degrees of freedom, and a 2-sample SD of two similar cycles can be ~0
     * by luck) — trusting it at the mean's schedule would collapse the band to the floor at n=2 and
     * under-cover exactly the users we know least about. Keeping the personal-SD weight slow means band
     * WIDTHS and confidence tiers are unchanged by the κ_mean correction; only the window's CENTRE moved.
     * [JUDGMENT] — retained pending a proper df-based weighting; conservative direction (wider early).
     */
    const val PREDICTION_SHRINKAGE_KAPPA_SD: Double = 4.0
    /** Within-woman cycle-length SD prior (days) — the cold-start band-width prior (NOT the between-woman SD). */
    const val POP_WITHIN_WOMAN_SD_DAYS: Double = 2.6
    /**
     * The wider first-cycle band floor before personal SD exists. Bull 2019's SD over all cycles pooled, so it
     * includes within-woman spread: κ above, worked out from it, is an approximation [JUDGMENT].
     */
    const val POP_BETWEEN_WOMAN_SD_DAYS: Double = 5.2
    /** Central-mass band multiplier: ±m·SD. ~1.28 ≈ 80% coverage under a normal (calibrated-confidence, A6). */
    const val PREDICTION_BAND_COVERAGE_MULTIPLIER: Double = 1.28
    /**
     * The band is never tighter than ±this many days — the honesty rule forbids implied exactness.
     *
     * Why 2: the floor has to be consistent with the accuracy the model can honestly claim. With
     * [PREDICTION_BAND_COVERAGE_MULTIPLIER] = 1.28 (~80% coverage), a rendered ±h band implies an SD of
     * h/1.28 — so ±1 implies SD ≈ 0.78 d, i.e. ~2× BETTER than SCIENCE-FRAMEWORK.md §1.3's "~1.5–2 day
     * RMSE for regular users with sufficient history; do not imply better than that". ±2 implies
     * SD ≈ 1.56 d, which sits at that floor. Raised from 1 after the forward-forecast surface began
     * rendering the band as absolute dates: a "between the 3rd and the 5th" window was quietly promising
     * accuracy the engine's own evidence base does not support. Prediction error is also not purely
     * cycle-length variance — model error is included in that RMSE — so the user's own SD alone must not
     * be allowed to drive the band below the model's demonstrated floor.
     * Provenance: de Paula Oliveira et al., Sci Reports 2021 (RMSE ≈ 1.64 d) [T1] 🟡; SCIENCE-FRAMEWORK.md §1.3.
     */
    const val PREDICTION_BAND_MIN_HALF_WIDTH_DAYS: Int = 2
    /** Only the most recent N cycles feed the robust estimate (recency-weighted drift tracking). */
    const val PREDICTION_RECENCY_WINDOW_CYCLES: Int = 12
    /** SD (days) at/below which regular users may earn HIGH confidence (SCIENCE §1: ~≤1.5 d). */
    const val PREDICTION_SD_HIGH_CONFIDENCE_MAX_DAYS: Double = 1.5
    /** SD (days) at/below which users get MODERATE (above this → LOW / "irregular"). */
    const val PREDICTION_SD_MODERATE_CONFIDENCE_MAX_DAYS: Double = 4.0
    /** Skip-detection: a cycle ≥ this × the personal median is a candidate un-logged period IF also near a multiple. */
    const val PREDICTION_SKIP_MIN_FACTOR: Double = 1.5
    /** Skip-detection tolerance (days) around an integer multiple (2×, 3×) of the median to call it a skip. */
    const val PREDICTION_SKIP_MULTIPLE_TOLERANCE_DAYS: Int = 4
    /** Skip-detection tests near these integer multiples of the personal median (2× = one missed log, 3× = two). */
    const val PREDICTION_SKIP_MULTIPLE_MIN: Int = 2
    const val PREDICTION_SKIP_MULTIPLE_MAX: Int = 3
    /** [JUDGMENT] Long cycles look commoner than short ones in Bull 2019's length table, so the late side is this much wider. */
    const val PREDICTION_LATE_TO_EARLY_SPREAD: Double = 1.3
    /** Once days have been ruled out, the window ends where this share of the remaining chance is reached. */
    const val PREDICTION_WINDOW_END_SHARE: Double = 0.9
    /** [JUDGMENT] Share of cycles that run much longer than the user's pattern, and by how many days on average. */
    const val PREDICTION_LONG_CYCLE_SHARE: Double = 0.05
    const val PREDICTION_LONG_CYCLE_EXTRA_DAYS: Double = 8.0

    // ── Ovulation signs → next period (DATA-INTERCONNECTIONS B1/B2). Moves the estimate only; never contraception.
    // [JUDGMENT] A period follows ovulation after about [POP_MEAN_LUTEAL_DAYS] (Bull 2019 [T1]). A positive test comes a
    // day or so before ovulation and a temperature rise shows about the day after, so the gaps are that much longer
    // and shorter, in whole days. Grade: 🟡
    const val DAYS_FROM_POSITIVE_TEST_TO_PERIOD: Int = 14
    const val DAYS_FROM_TEMPERATURE_RISE_TO_PERIOD: Int = 12
    /** Luteal spread in Bull 2019, about 2.4 days. How far a home test is off comes on top of it, so 🟡. */
    const val OVULATION_SIGN_TO_PERIOD_SD_DAYS: Double = 2.4
    /** [JUDGMENT] How fast the calendar loses weight, per day it disagrees with the sign. Chosen on simulated cycles. */
    const val OVULATION_SIGN_CALENDAR_DOUBT: Double = 0.5
    /** [JUDGMENT] How many of the user's own cycles the published gap counts for. */
    const val OVULATION_SIGN_PRIOR_CYCLES: Double = 1.5
    /** [JUDGMENT] Signs before this cycle day are ignored: follicular phases this short are rare. */
    const val OVULATION_SIGN_MIN_CYCLE_DAY: Int = 8
    /** [JUDGMENT] A test and a temperature rise further apart than this cancel out; past cycles this far off cap confidence. */
    const val OVULATION_SIGNS_MAX_DISAGREEMENT_DAYS: Int = 3
    /** The "three over six" rule from fertility awareness teaching [T2], made stricter: all three at least 0.2 °C above. */
    const val BBT_BASELINE_READINGS: Int = 6
    const val BBT_RAISED_READINGS: Int = 3
    const val BBT_SHIFT_MILLI_C: Int = 200
    /** [JUDGMENT] The nine readings must fall within this many days to place the rise on a day. */
    const val BBT_MAX_SPAN_DAYS: Int = 12

    /** [JUDGMENT] Past estimates are summed up from this many cycles, and over the most recent ones only. */
    const val TRACK_RECORD_MIN_CYCLES: Int = 3
    const val TRACK_RECORD_MAX_CYCLES: Int = 12

    /** Age extremes (U-shaped variability, A4): below this age the band widens + confidence caps at MODERATE. */
    const val PREDICTION_AGE_YOUNG_MAX_YEARS: Int = 20
    /** Age extremes (A4): above this age the band widens + confidence caps at MODERATE (perimenopause). */
    const val PREDICTION_AGE_OLDER_MIN_YEARS: Int = 45

    // ─────────────────────────────────────────────────────────────────────────
    // PMS / PMDD detection (SCIENCE-FRAMEWORK.md §6). Requires PROSPECTIVE daily ratings over
    // ≥2 cycles — retrospective recall is invalid. DRSP severity scale is 1–6.
    // Provenance: C-PASS (Eisenlohr-Moul, Am J Psychiatry 2016/2017; PMC5205545) [T1] 🟢;
    //             DRSP (Endicott 2006, PubMed 16172836) [T1] 🟢.
    // ─────────────────────────────────────────────────────────────────────────
    const val PMDD_DIAGNOSIS_MIN_CYCLES_LOGGED: Int = 2
    const val DRSP_SEVERITY_MIN: Int = 1
    const val DRSP_SEVERITY_MAX: Int = 6
    /** A DRSP symptom "counts" if scored ≥ this (moderate) on ≥2 premenstrual days (SCIENCE §6). */
    const val DRSP_SYMPTOM_MODERATE_THRESHOLD: Int = 4
    /** Prevalence context (for honest copy, not thresholds): DSM-5 PMDD ~3–8%; +~10–11% sub-threshold MRMD. */
    const val PMDD_PREVALENCE_MIN_PERCENT: Int = 3
    const val PMDD_PREVALENCE_MAX_PERCENT: Int = 8

    // ─────────────────────────────────────────────────────────────────────────
    // Symptoms logged around the period (DATA-INTERCONNECTIONS D2/D4/D5): a DESCRIPTION of the user's own
    // logs, not the PMS/PMDD read-out above. Adapted from C-PASS (PMC5205545) [T1] 🟢, which compares the 7
    // days before menses onset with days 4–10 after it (onset = day 1) and wants ≥3 of 7 days recorded in
    // each. The comparison week here starts one day later, on day 5 [JUDGMENT]: C-PASS weighs severity
    // scores, while a yes/no log cannot discount period symptoms that trail into day 4.
    // ─────────────────────────────────────────────────────────────────────────
    const val SYMPTOM_WINDOW_BEFORE_DAYS: Int = 7
    /** The comparison week runs from period start + this… (day 5 of the cycle, counting the start as day 1). */
    const val SYMPTOM_COMPARISON_START_OFFSET_DAYS: Int = 4
    /** …to period start + this, inclusive (day 11). */
    const val SYMPTOM_COMPARISON_END_OFFSET_DAYS: Int = 10
    const val SYMPTOM_PATTERN_MIN_DAYS_PER_WINDOW: Int = 3
    /**
     * [JUDGMENT] Symptoms filled in more than this many days later are left out of patterns. Memory makes
     * symptoms look more tied to the cycle than they are, which is why SCIENCE-FRAMEWORK §7 wants
     * same-time logging; a few days' grace covers a busy weekend.
     */
    const val SYMPTOM_PATTERN_MAX_LOG_DELAY_DAYS: Int = 3
    /** [JUDGMENT] Only the latest cycles, and none older than this, so a pattern that has stopped fades. */
    const val SYMPTOM_PATTERN_MAX_CYCLES: Int = 8
    const val SYMPTOM_PATTERN_MAX_AGE_DAYS: Int = 365
    /** Below this, no result can meet [SYMPTOM_PATTERN_MAX_CHANCE]: 3 of 3 happens by luck up to 1.6% of the time. */
    const val SYMPTOM_PATTERN_MIN_CYCLES: Int = 4
    /** Up to this many cycles, a pattern is shown as an early one (DATA-INTERCONNECTIONS D6) [JUDGMENT]. */
    const val SYMPTOM_PATTERN_EARLY_MAX_CYCLES: Int = 5
    /**
     * [JUDGMENT] The most often a symptom with NO link to the period may pass as a pattern, per symptom and
     * per stretch. Kept near 1% because a user can log ~28 different symptoms, and each is another chance to
     * be wrong. SymptomPatternEngine turns this into the number of cycles a symptom has to lead by.
     */
    const val SYMPTOM_PATTERN_MAX_CHANCE: Double = 0.011
    /** [JUDGMENT] Rounding room, in cycles, for the even-days check in SymptomPatternEngine. */
    const val SYMPTOM_PATTERN_EVEN_DAYS_SLACK: Double = 0.5

    // ─────────────────────────────────────────────────────────────────────────
    // Birth control: when bleeding comes on the combined pill, patch or ring, and how long a new method
    // takes to settle (DATA-INTERCONNECTIONS §3E). Timing: bleeding usually starts on day 2–4 of the
    // hormone-free days: 3–4 in ~80% of cycles (PMC7315546, 22 pill and 6 ring users [T1]), 4 on the patch
    // (Xulane label [T2]), 2–3 on the ring (NuvaRing label [T2]), within 3 on YAZ (label [T2]). Grade: 🟡
    // Settling: YAZ label 5.10 (3 months), US SPR 2024 (3–6 months for extended use and copper IUD) [T2]. Grade: 🟢
    // ─────────────────────────────────────────────────────────────────────────
    const val PACK_LENGTH_DAYS: Int = 28
    const val PACK_LENGTH_EXTENDED_DAYS: Int = 91
    /** Which hormone-free day bleeding usually starts on: the middle of the 2–4 above. */
    const val PACK_BLEED_BREAK_DAY: Int = 3
    /** [JUDGMENT] Bleeding this close to the pack's usual day counts as the planned bleed, not unexpected bleeding. */
    const val PACK_BLEED_TOLERANCE_DAYS: Int = 4
    /** [JUDGMENT] Extra day either side until the bleeds have shown they follow the pack. */
    const val PACK_BLEED_LOW_CONFIDENCE_HALF_WIDTH_DAYS: Int = 3
    /** [JUDGMENT] A planned bleed this much early or late means the pack moved; further off, it is taken as spotting. */
    const val PACK_SHIFT_MAX_DAYS: Int = 14
    /** [JUDGMENT] Bleeding within this many days of stopping a combined method is its last withdrawal bleed (usual: 2–4). */
    const val WITHDRAWAL_BLEED_AFTER_STOPPING_DAYS: Int = 7
    /** [JUDGMENT] How long a passed window stays on screen before Sable moves on to the next pack's. */
    const val PACK_BLEED_PASSED_GRACE_DAYS: Int = 7
    /** [JUDGMENT] After this many planned bleeds with nothing logged, stop estimating instead of guessing on. */
    const val PACK_BLEED_MAX_UNLOGGED: Int = 3
    const val DAYS_PER_MONTH: Int = 30
    const val SETTLING_MONTHS_COMBINED: Int = 3
    const val SETTLING_MONTHS_EXTENDED_OR_IUD: Int = 6
    /** DMPA is given every 13 weeks (Depo-Provera label [T2] 🟢). */
    const val INJECTION_INTERVAL_DAYS: Int = 91
    /** [JUDGMENT] Cycles from before a hormonal method inform an estimate only if this recent. */
    const val PRE_METHOD_CYCLE_MAX_AGE_DAYS: Int = 730
    /**
     * Cycles can be longer for up to this many cycles after stopping the pill (PMID 12396560 [T1], 🟡), so until
     * then confidence is never high.
     */
    const val UNSETTLED_CYCLES_AFTER_STOPPING: Int = 9
    /**
     * After an emergency pill the window is at least this wide each side. With ulipristal about 3 in 4 periods
     * came within 7 days of the expected date (ella label [T2] 🟢). [JUDGMENT] for levonorgestrel, which also
     * shifts the next period by days (PMC2853373 [T1]).
     */
    const val EMERGENCY_PILL_HALF_WIDTH_DAYS: Int = 7
    /** The ella label's window for a possible ectopic pregnancy ends 5 weeks after the pill [T2] 🟢. */
    const val EMERGENCY_PILL_ADVICE_DAYS: Int = 35
    /** [JUDGMENT] Bleeding this soon after an emergency pill may not be a period (9% bled between periods, ella label [T2]). */
    const val EMERGENCY_PILL_BLEED_DAYS: Int = 14

    // ─────────────────────────────────────────────────────────────────────────
    // Abnormal-bleeding flag window (SCIENCE-FRAMEWORK.md §4). A single odd cycle must NOT
    // trip a flag: FIGO defines chronic AUB as abnormal in ≥1 axis for the MAJORITY of the
    // preceding ~6 months. Every flag is non-diagnostic and ends in "consider a clinician".
    // Provenance: FIGO 2018 (Munro et al.) [T2]; StatPearls 2025 [T2]. Grade: 🟢
    // ─────────────────────────────────────────────────────────────────────────
    const val AUB_REFERENCE_WINDOW_MONTHS: Int = 6

    /**
     * DEFAULT minimum cycles that must fall inside the [AUB_REFERENCE_WINDOW_MONTHS] window before an
     * axis may raise a flag. Applies to the axes whose own pattern implies plenty of data: a user with
     * persistently SHORT cycles accumulates ~7 of them in a 6-month window (182 ÷ 24), so demanding 3
     * costs no reach and keeps brand-new / sparse loggers quiet — consistent with the app's thin-data
     * posture elsewhere ([PREDICTION_MIN_CYCLES_FOR_CONFIDENCE], the ≥3-cycle "still learning"
     * regularity read-out). Without it a user who had logged three periods ever could be told to see a
     * clinician on one screen while the next tile still said "still learning".
     *
     * [JUDGMENT] — FIGO specifies the 6-month/majority window but no minimum sample; this floor is ours.
     */
    const val AUB_MIN_CYCLES_IN_WINDOW: Int = 3

    /**
     * Minimum for the axes where the pattern being detected *itself caps* how much data can exist in the
     * window — INFREQUENT cycles (>38 d) and the periods of an infrequent bleeder. A 6-month window
     * physically cannot hold 3 completed cycles once they run ~65+ days (at 90 days only 2 fit), so
     * applying [AUB_MIN_CYCLES_IN_WINDOW] there would silence the >38-day flag precisely for the most
     * clinically consequential pattern — the further past the bound a user is, the less able the app
     * would be to say so.
     *
     * Lowering the floor here does NOT weaken SCIENCE-FRAMEWORK.md §4.1's "never a single odd cycle":
     * with the strict-majority rule (> half), a majority of 2 requires BOTH cycles (1×2 > 2 is false),
     * exactly as a majority of 3 requires 2. Both floors demand ≥2 affected cycles.
     *
     * [JUDGMENT] — the asymmetry with [AUB_MIN_CYCLES_IN_WINDOW] is deliberate: it buys real reach here
     * and none on the short-cycle axis, where it would only expose thin-data users.
     */
    const val AUB_MIN_INFREQUENT_CYCLES_IN_WINDOW: Int = 2

    // ─────────────────────────────────────────────────────────────────────────
    // General daily-symptom severity scale (Tier 1 #3, distinct from the DRSP 1–6 scale used
    // by the dedicated PMS/PMDD tracker). Stored as a plain Int; validated in the domain layer.
    // 1 = mild … 4 = severe. (Judgment: a compact scale keeps one-tap logging fast; the DRSP
    // path uses its own 1–6 scoring without a schema change since severity is stored as Int.)
    // ─────────────────────────────────────────────────────────────────────────
    const val GENERAL_SYMPTOM_SEVERITY_MIN: Int = 1
    const val GENERAL_SYMPTOM_SEVERITY_MAX: Int = 4
}
