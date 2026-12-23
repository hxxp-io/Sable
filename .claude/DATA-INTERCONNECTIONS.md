# DATA-INTERCONNECTIONS.md — Sable

> **Purpose.** This file is the **data-fusion specification** for Sable: how each data point the app collects **combines with others** to power tracking and prediction, and — for every high-confidence combination — *how, where, when, and why* Claude Code should use it. Where `SCIENCE-FRAMEWORK.md` grades each *feature's* accuracy, this file specifies the *data connections between features*: the rules that turn raw logged fields into honest, personalized insight.
>
> **Companion to** `CLAUDE.md` (product thesis, guardrails §D, clinical constants §B.7), `SCIENCE-FRAMEWORK.md` (per-feature accuracy math — this file reuses its constants and honesty grades), and `UX-UI-GUIDE.md` (how any surface must render — nav depth, accessibility floor, uncertainty display). Read those three before implementing against this one. Where a number here differs from `CLAUDE.md §B.7`, `SCIENCE-FRAMEWORK.md` is authoritative.
>
> **How this file was built (honesty note):** derived from a multi-agent deep-research pass (inventory → 6 evidence-streams → independent adversarial validation → per-connection disconfirmation → 3-persona deliberation → completeness critique). 65 candidate connections were researched; **28 survived to HIGH confidence**, 33 are MODERATE, 4 were adversarially downgraded from high→moderate. The deliberation/critique phases were completed in the single-agent lane after the research phase hit an account session limit — see **Appendix D**. Every connection carries its evidence tier + primary citations; **no citation is fabricated** (per `CLAUDE.md` A.5).

> **Evidence tiers:** **[T1]** peer-reviewed primary study / meta-analysis · **[T2]** clinical-society guideline / consensus (FIGO, ACOG, DSM-5-TR, STRAW+10, Rotterdam/PCOS, FSRH). **Confidence:** 🟢 HIGH (~85%+: ≥2 independent evidence bodies, survived a disconfirmation pass, no credible contradiction) · 🟡 MODERATE (real but with a caveat — thin magnitude, single source, or low reach) · 🔴 LOW / weak-evidence (implement conservatively or as the user's-own-data-only). **[JUDGMENT]** = engineering choice calibrated to evidence, not itself trial-validated.

---

## 0. The operating contract (read before using any connection)

Every connection in this file obeys Sable's three non-negotiables. A connection that would violate one is not "clever" — it is a bug.

1. **Personalize over populate.** Population numbers are *priors and sanity bounds only*; the user's own robust history drives every output. Never show a population mean as the user's truth.
2. **Emit uncertainty, always.** Every prediction is a **range whose width comes from the user's own variability**; sparse/irregular/atypical data → wider range + a plain reason. Never a false-precise single date or day.
3. **Screen, never diagnose.** Every health flag is *pattern-based over a clinically-specified window*, names the observation, gives the "why," and ends with **"consider mentioning this to a clinician."** No cause attribution (no PALM-COEIN, no "PMDD", no "perimenopause", no "PCOS", no "FHA/RED-S" as a verdict). **Never** present any fertile-window output as contraception — carry a hard, non-dismissable *"not reliable enough to prevent pregnancy"* line on every fertile output.
4. **On-device only.** Every connection is pure on-device computation over already-stored data (or opt-in, read-only, foreground Health Connect reads). No network, no new data leaves the phone.

### 0.1 The signal-role model (the invariant that prevents the most common period-app bug)

Every ovulation/phase signal has a **temporal role**. Wiring the wrong role into an alert is the classic "BBT predicts ovulation" category error.

| Role | Signals | May drive… | Never drives… |
|---|---|---|---|
| **PROSPECTIVE** (estradiol-driven, *leads* ovulation) | cervical mucus, LH test, calendar prior | forward-looking copy ("fertile window opening", "test in N days") | — |
| **RETROSPECTIVE** (progesterone-driven, *trails* ovulation by ~1–2 d) | BBT, wearable wrist/skin temperature, resting-HR/HRV rise | past-tense confirmation ("ovulation likely happened around…"), window **close**, luteal anchor | any forward/"fertile-now" statement |

This is a **build-time invariant** the dual-validation logic pass (`CLAUDE.md` A.3) can lint. See connection `temporal-role-sequencing`.

### 0.2 Named constants this file introduces (add alongside `CLAUDE.md §B.7`)

```
# Prediction
SHRINKAGE_KAPPA_MEAN                = 0.25    // EB-DERIVED, not a knob: κ ≡ σ²within/σ²between = 2.6²/5.2².
                                              // (Was 4 — ~16× too aggressive vs the cited priors; dragged every
                                              // centre toward 29.3. Corrected 2026-07-16, INSIGHTS-PLAN §5c F3-0.)
SHRINKAGE_KAPPA_SD                  = 4       // SD/band blend keeps a slower schedule [JUDGMENT]: a sample SD
                                              // from 2–3 cycles is noise; mean-schedule would collapse early bands.
POP_CYCLE_MEAN_DAYS                 = 29.3    // Bull/Natural Cycles 2019 [T1]
POP_WITHIN_WOMAN_SD_DAYS            = 2.6     // within-woman prior width (NOT the ~5.2 between-woman SD)
LUTEAL_LENGTH_PRIOR_DAYS           = 12.4    // mean; carry spread 7–17, NEVER hardcode 14 (OVULATION_DAY_IS_FIXED=FALSE)
SKIP_MULTIPLE_TOLERANCE_DAYS       = 4       // ±k of an integer multiple of personal median = candidate skipped log
MAD_OUTLIER_Z                      = 3.5     // modified-z outlier threshold (Iglewicz–Hoaglin)
MIN_CYCLES_FOR_POINT_PREDICTION    = 2
MIN_CYCLES_FOR_CONFIDENCE_TIERS    = 3
MIN_CYCLES_FOR_FULL_CONFIDENCE     = 6
# Life-stage (STRAW+10 / ACOG 651 / PCOS 2023)
STRAW_EARLY_TRANSITION_DIFF_DAYS   = 7       // persistent ≥7-day consecutive-cycle difference
STRAW_PERSISTENCE_WINDOW_CYCLES    = 10
STRAW_LATE_TRANSITION_AMENORRHEA_D = 60
ADOLESCENT_NORMAL_MIN_DAYS         = 21
ADOLESCENT_NORMAL_MAX_DAYS_YR1_3   = 45
POSTMENARCHE_SETTLED_MAX_DAYS      = 35
ADOLESCENT_SINGLE_GAP_REFERRAL_DAYS= 90      // abnormal even ONCE (ACOG 651)
PRIMARY_AMENORRHEA_AGE_YEARS       = 15
# Bleeding (choose ONE PBAC table + its matching cutoff — see pbac-chart-consistency)
PBAC_HMB_SCREEN_THRESHOLD          = 100     // Higham weights  (OR =150 if using modified-Janssen weights)
PBAC_ANEMIA_ASSOCIATED_THRESHOLD   = 150     // OR 3.56 for anemia (Ekroos 2024)
# PMS/PMDD (C-PASS, DRSP 1–6 scale)
CPASS_RELATIVE_ELEVATION           = 0.30    // (lutealMean − follicularMean)/(max−1) ≥ 0.30
CPASS_ABS_SEVERITY                 = 4       // ≥4 on ≥2 premenstrual days (1–6 scale)
CPASS_ABS_CLEARANCE_MAX            = 3       // follicular (days 4–10) max must stay ≤3
CPASS_MIN_SYMPTOMS_PMDD_TYPE       = 5       // incl. ≥1 core-affective (mood)
CPASS_MIN_DAYS_PER_WINDOW          = 3       // ≥3 of 7 daily ratings in EACH window
CPASS_MIN_VALID_FRAMES             = 2       // ≥2 prospective cycles before any person-level statement
```

---

## 1. The data atoms — what each field means and its fusion role

Sable stores **38 distinct data points**. Several are already collected but have **zero consumers** today (flagged **⚠ WIRE**) — they are the highest-leverage build targets because the connections below depend on them.

**Core cycle events** — `period_start_date` (the anchor; every calc keys off it), `period_end_date` → **`bleeding_duration`** (derived, FIGO duration axis). `flow_intensity` (spotting→flooding, VOLUME axis + PBAC input), `clot_size` (none/small/large, HMB + PBAC input), `product_type` (PBAC saturation input), **`product_count`** ⚠ WIRE (PBAC volume; column exists, unwritten), **`flooding_count`** ⚠ WIRE (PBAC/HMB; column exists, unwritten).

**Symptoms & mood** — the customizable catalog (name, **PHYSICAL vs MOOD category**, is_default, is_hidden, sort_order) and **`symptom_log severity`** (daily per-(date,symptom); 1–4 general or 1–6 DRSP). The MOOD category maps to the DSM-5 **core-affective** set (see `symptom-count-and-core-affective-mood-gate`).

**Annotations** — **`cycle_note`** (free text) ⚠ NOT IN SCHEMA and **cycle context tags** (stress, illness, travel, meds, sleep, weight, exercise) ⚠ NOT IN SCHEMA — the single most-requested ex-Flo feature; they turn outliers into signal and clean biometric data.

**Profile** — `birth_year` (age; sole current use = age-banded regularity threshold, but unlocks life-stage engines), **birth control** (method, pack schedule and dates in `contraception_uses` since v6; the profile keeps a copy of today's method), `display_name`/`theme`/`avatar` (UI/PII only — no health connection, correctly). **QoL self-flag** ("this disrupts my life") ⚠ NOT IN SCHEMA (independently trips FIGO HMB).

**Optional biometric (Tier 2/3, not yet in schema)** — `BBT`, `cervical_mucus`, `LH_test`; and via Health Connect (opt-in, read-only, foreground): `resting/sleeping HR`, `HRV`, `wrist/skin temperature`, `sleep`, `respiratory_rate`.

**Derived / predicted** — `cycle_length` (start-to-start), `cycle_length_variation/SD`, `rolling central cycle length` (robust median/Huber), `current cycle day` (live on Home), `current phase`, `predicted next period` (range+confidence), `predicted ovulation/fertile window`, `FIGO trend flags`, `HMB/anemia screen`, `PMS/PMDD read-out`.

---

## 2. Cross-cutting architecture rules (invariants every connection inherits)

These are **engine-level** rules, not per-feature. Implement them once; every connection assumes them.

- **R1 — Signal-role sequencing** (`temporal-role-sequencing`, 🟢): prospective signals OPEN, retrospective signals CLOSE. Lint-able. §0.1.
- **R2 — Data-sufficiency gating** (`minimum-data-sufficiency`, `data-sufficiency-gating`, 🟢): every feature declares a minimum (cycles / daily-ratings / wearable-nights) and shows an honest **"still learning"** empty state below it. No output from thin data. §8 table.
- **R3 — Confidence must be earned** (`confidence-escalation-ladder` 🟡, `calibrated-confidence-tiers` 🟡): more/agreeing independent signals → narrower band + higher label; **disagreement widens, never averages**; the top tier is still capped below contraceptive certainty.
- **R4 — Contraception mode routing** (`contraception-aware-prediction-mode`, `anovulatory-method-suppresses-fertility`, `hormonal-contraception-masking-gate`, all 🟢): `contraception_type` **branches the whole engine** *before* any cycle math runs — it is a precondition, not a feature.
- **R5 — Outlier downweighting** (`stat-outlier-annotation-fusion` 🟡, `illness-vaccine-transient-exclusion` 🟢): annotated/statistically-anomalous cycles are down-weighted or single-cycle-excluded, never silently deleted, always with a visible reason and a user override.
- **R6 — Prospective-only for mood** (`retrospective-invalidity-prospective-only-guardrail` 🟢): the PMS/PMDD read-out ingests **only** time-stamped daily severity — never a retrospective self-label.
- **R7 — Data-quality gate** (`annotation-sleep-tags-gate-temperature` 🟢): confounded days (fever/illness/alcohol/travel tag, or short sleep) are excluded from temperature/HR ovulation detection.

---

## 3. HIGH-CONFIDENCE connections 🟢 — the build spec

Each entry is build-ready: **INPUTS → OUTPUT · MECHANISM · HOW (rule) · WHEN (gating) · WHERE (surface) · WHY · PRESENT (UI + empty/edge) · [tier] cite**. IDs are traceable to Appendix A/C.

### 3A — Period-date prediction engine → Home + Calendar

**A1 · `robust-central-plus-skip-detection`** — *Robust central estimate + skipped-log detection.*
INPUTS `period_start_date`→`cycle_length` series + rolling personal median → OUTPUT an "expected cycle length" using **median / Huber M-estimator (not mean)**, with any observed length ≈ an integer multiple of the personal median treated as a *probable un-logged period*. MECHANISM cycle lengths are right-skewed and one missed log makes an observed "cycle" ≈ two true cycles, dragging the mean; the median resists, and Li's generative model marginalises over a latent skip count. HOW central = median (or Huber c≈1.345σ); flag candidate-skip when length > 1.5× median **and** within ±`SKIP_MULTIPLE_TOLERANCE_DAYS` of a 2×/3× multiple → model as two cycles or downweight; enable the multiple-test at ≥3–4 cycles. WHEN whenever computing expected length. WHERE prediction-engine core (upstream of everything). WHY forgetting one log otherwise tells the app the cycle is ~58 d, corrupting predictions and mis-firing an "infrequent" flag. PRESENT surface the inference, never auto-correct: *"This gap looks about twice your usual — did a period go un-logged?"* with one-tap add/keep; raw value stays visible in the calendar. **Guard:** a genuine 60+ d perimenopausal cycle must not be auto-deleted — treat as *candidate*, cross-check age/tags, ask. [T1] Li & Urteaga JAMIA 2022 (PMC8714275); arXiv:2102.12439; Huber robust-statistics canon.

**A2 · `within-cycle-bayesian-onset-update`** — *Daily Bayesian re-centring that kills the static "you're late" countdown.*
INPUTS `current cycle day` + rolling median+SD + prior onset distribution → OUTPUT a posterior over onset **recomputed each un-started day**, so the "days-until" band narrows and slides forward daily; a soft "running longer than usual" state that never asserts lateness; and, far past expected, a rising *"did a period go un-logged?"* probability. MECHANISM sequential Bayesian filtering: conditioning the cycle-length distribution on "no onset through day d" re-weights the remaining mass; past the expected length the correct inference is a growing skip-probability, **not** pathological lateness. HOW each day compute P(onset=k | k≥today, history); show the truncated posterior's median + central-mass interval; past the personal ~90th percentile → "X% of your past cycles had started by now"; past 1.5× median or 45 d absolute → gentle skip prompt. WHEN live on Home every day; needs ≥2–3 cycles. WHERE Home countdown/prediction band. WHY a frozen "due today" that silently goes stale is exactly what drives the self-blame women report; a calmly re-centring range is more accurate and more humane. PRESENT a shaded band that slides forward ("now most likely in 1–3 days"); late copy descriptive, never an accusation; empty state "Still learning your pattern — no prediction yet." [T1] Li et al. JAMIA 2022 (PMC8714275, RMSE@day40 11.8 vs 21.9 baseline); Kawamori Stat Med 2019 (PMID 30666668); arXiv:1606.02536.
**Built (2026-12):** `OnsetWindow`. The window is fixed until its first day arrives; from then on each day without a period rules that day out and the chance is spread over the rest. Stops at 1.5× the expected length, where a period that was never logged is likelier. Not done on hormonal methods or after an emergency pill, where a passed window is what brings up the test advice. `PredictionAccuracyTest` proves the gain on simulated cycles (four days past the estimate: average miss 8.3 → 3.9 days), not on real users.

**A3 · `empirical-bayes-shrinkage-cold-start`** — *Blend personal estimate with a population prior, weighted by cycles logged.*
INPUTS n cycles + personal median/SD + population prior (29.3 d; within-woman SD ≈2.6 d) → OUTPUT expected length + band = weighted blend where personal weight grows with n; at n=0–1 it is essentially the wide population band labelled "still learning", by n≈6–10 fully personalised. MECHANISM James–Stein / empirical-Bayes partial pooling: few observations → high-variance personal estimate → borrow strength from the population; Li's hierarchical model does this across 186k users. HOW weight w = n/(n+`SHRINKAGE_KAPPA_MEAN`) on the personal CENTRE (EB-derived 0.25 → 80% personal from n=1; the "essentially population" framing above applies to the BAND, whose SD blend uses the slower `SHRINKAGE_KAPPA_SD`), (1−w) on prior; **no numeric point prediction until n≥`MIN_CYCLES_FOR_POINT_PREDICTION`**, band-only until n≥3, full tiers at n≥6; use the *within-woman* SD prior (~2.6 d), not the between-woman (~5.2 d). WHEN first run → ~first year. WHERE engine init + Home low-data states. WHY new users are where a tracker most wants to look smart and most easily lies. PRESENT "Prediction gets sharper as you log more — right now this is based mostly on typical ranges"; show the band visibly narrowing as a "learning" cue. [T1] Li JAMIA 2022; Bull npj Digit Med 2019 (PMC6710244); Efron–Morris shrinkage canon.

**A4 · `lifestage-gynage-band-widening`** — *Age widens the band and caps confidence at the U-shaped extremes (distinct from the FIGO "irregular" flag).*
INPUTS `birth_year`/age + observed SD → OUTPUT for users <~20 (or <6 gynecological years) and >~45: a widened band + confidence **capped at MODERATE** + a gentle life-stage note — *without* double-penalising as "irregular" when it is age-normal. MECHANISM within-individual SD is U-shaped by age (Apple Women's Health Study: 3.79 d at 35–39; +45% <20 and 45–49; +200% >50); teens' first ~2 gyn-years and perimenopause are intrinsically more variable. HOW if age<20 or >45 (or unknown but persistently high SD) apply a variability floor + cap confidence; **gate the widening on observed SD too** so regular teens/peri users aren't force-widened; reuse the age-banded regularity threshold (≤9 d for 18–25, ≤7 d for 26–41) for the *flag*, keep this widening additive/separate. WHERE prediction band + Insights life-stage note. WHY same tight band for a teen and a 35-yo would be routinely wrong and pathologise normal variation. PRESENT "Cycles are often more variable in the years after periods start / around menopause, so this range is wider" — no diagnosis. [T1+T2] Apple WHS npj Digit Med 2023 (PMC10226714); J Pediatr Adolesc Gynecol 2024 (PMID 38570085); STRAW+10 (PMC3340903); Bull 2019.

**A5 · `contraception-aware-prediction-mode`** — *`contraception_type` switches the prediction MODE (the most under-built high-value branch).*
INPUTS `contraception_type` + bleed-onset history → OUTPUT **combined pill/patch/ring** → a *deterministic schedule* model predicting the withdrawal bleed as a range (never HIGH confidence: skipped, late and unscheduled bleeds are all common), labelled *"scheduled withdrawal bleed, not a natural period"*; **progestin-only pill/implant/injection/hormonal-IUD** → point prediction **disabled**, replaced by "bleeding is often unpredictable on this method" + a descriptive pattern view; **copper IUD** → natural ovulatory cycle. MECHANISM estrogen+progestin gives a predictable progesterone-*withdrawal* bleed keyed to the pack (not the ovary); progestin-only lacks estrogen stabilisation → unpredictable breakthrough bleeding no calendar can honestly predict; all hormonal bleeds are withdrawal/breakthrough, **not** true menstruation → FIGO ovulatory stats don't apply. HOW branch on `contraception_type`; combined → predict from the user's **actual pack cadence** (28-day pack → bleed usually starts on day 2–4 of the hormone-free days, centred on day 3; 24/4, 84/7 and no-break schedules supported; schedule unknown → the user's own bleeds on the method), suppress ovulatory "irregular" flags; progestin-only → no countdown, spotting-pattern log + reassurance + red-flag routing; respect **null (unset) vs NONE (user says none)** — only branch on an explicitly set hormonal method. WHY a natural-cycle "honest wide range" is needlessly vague for a combined-pill user (their bleed *is* scheduled), and any confident countdown is dishonest for progestin-only. PRESENT combined: "Your withdrawal bleed is expected around [date] based on your pack — a scheduled bleed, not a natural period." progestin-only: "Bleeding is often irregular on this method, so Sable won't guess a date — here's your logged pattern." Never implies contraceptive efficacy. [T1+T2] FIGO/Munro 2018; FSRH CHC 2019/2023; combined-vs-POP bleeding pharmacology (PMC2621397).

### 3B — Ovulation & fertile window → Fertility screen (Tier 2/3, opt-in)

> Every output here carries the **hard non-contraception line**. Prospective signs OPEN; retrospective CLOSE (R1).

**B1 · `temporal-role-sequencing`** 🟢 — *Build-time invariant.* Tag each signal {prospective: mucus/LH/calendar} vs {retrospective: BBT/wearable-temp}. Any forward-looking string may only be sourced from prospective signals; temperature output is always past-tense (close/confirm/anchor). Lint-able by the A.3 logic pass. [T1+T2] StatPearls NBK546686; Ecochard BJOG 2001; Direito Fertil Steril 2013 (PMID 22999798).

**B2 · `bbt-biphasic-3over6-retrospective-confirm-and-close`** — *BBT confirms + closes; never predicts.*
INPUTS `BBT` + cycle day → OUTPUT past-tense "ovulation likely ~1–2 d before your temperature rose" + "luteal phase begun / fertile window closed" for THIS cycle. MECHANISM corpus-luteum progesterone is thermogenic (+0.3–0.5°C sustained); the biphasic curve is a reliable *retrospective* signature; the rise **lags** ovulation 1–2 d. HOW WHO/Döring **three-over-six**: first day 3 consecutive readings all exceed the max of the prior 6 by ≥0.2°C; place ovulation ~1 d before the first elevated reading; luteal onset at the 3rd; require ≥6 pre + 3 post readings, suppress if sparse/erratic. WHEN mid-to-late cycle only. WHY the single most useful thing BBT can legitimately do. PRESENT always past tense; show the coverline; empty state "No temperature shift yet — BBT can only confirm ovulation after it happens." **~15% of ovulatory cycles show no clear shift** → a missing shift is "no sign detected," never "you didn't ovulate." [T1+T2] StatPearls NBK546686; WHO three-over-six; PMID 3884396; PMC8238491 (BBT sens 0.23).

**B3 · `symptothermal-double-check-bracket-window`** — *Mucus (opener) + BBT (closer) bracket the window at both ends.*
INPUTS `cervical_mucus` + `BBT` + calendar → OUTPUT window OPENED by the earlier of {first fertile mucus, calendar min-days} and CLOSED only when BOTH the temp rule (3 highs) AND mucus rule (peak+3) hold (take the later). MECHANISM a single sign errs at one boundary; a prospective estradiol opener + retrospective progesterone closer cross-validate from opposite sides; agreement is itself a confidence signal. HOW open=min(first-fertile-mucus, calendar-earliest); close=evening both conditions hold; **on disagreement take the later day and WIDEN** (never average). WHY the best-validated at-home fertility architecture (Sensiplan/WHO). PRESENT two labelled edges; on agreement "two independent signs point to the same window — about as confident as at-home signs get"; on disagreement widen + explain. **HARD line every output:** *"This is not reliable enough to prevent pregnancy — Sable is not a contraceptive."* (even best symptothermal typical-use ~1.8/100 women-yr is not contraceptive-grade for an app that can't enforce abstinence.) [T1+T2] Frank-Herrmann Hum Reprod 2007; Sensiplan; StatPearls NBK564316.

**B4 · `confirmed-ovulation-luteal-backcalc-tightens-next-period`** — *The payoff: ovulation tracking → tighter PERIOD prediction.*
INPUTS confirmed ovulation day (BBT/wearable) + subsequent `period_start` → OUTPUT the user's **own** luteal length (median+SD, ~12–13 d ± their spread) that (a) narrows next-period prediction by anchoring off ovulation and (b) positions future ovulation = predicted period − personal luteal length — **never a hardcoded 14**. MECHANISM within a woman the **follicular phase varies far more than the luteal** (~5.2 vs ~3.0 d), so once ovulation is observed, ovulation→menses is the more stable interval; back-projecting from a predicted period beats assuming a fixed luteal. HOW per confirmed cycle luteal_len = next_start − ovulation_day; roll median+SD (outlier-downweighted); with ≥2–3 confirmed cycles: next-period = ovulation + luteal_median (band from luteal SD, typically narrower); prospective ovulation = predicted_period − luteal_median. Explicitly do **NOT** set a 14-day constant. WHERE prediction engine (Phase 3) + Home band. WHY connects ovulation signals back to the Tier-1 core promise (honest period prediction). PRESENT "Because you confirmed ovulation, we can predict your next period more precisely this cycle" (visibly narrower band + reason); short luteal (<10 d) across cycles → gentle non-diagnostic clinician nudge. **Guard:** BBT confirmation misses ~15%, so the concordance/absence gate keeps a phantom ovulation out of the back-calc. [T1] Hum Reprod 2024 (PMC11532606); Fertil Steril 2008/09; Wilcox BMJ 2000.
**Built (2026-12):** `OvulationSigns`. The last positive or peak test counts as day 0 of a 14-day gap, or the first of three raised temperatures as day 0 of a 12-day gap; the user's own gaps take over as they are logged. Blended with the calendar by how far each is usually off. The further the two disagree, the less the calendar counts: late ovulation is what makes most cycles long. A sign never raises confidence, never delays pregnancy test advice (tests can read positive in pregnancy), and hides the fertile days on the wheel, because it can contradict them. "High" tests are left out (they can come days early), a test and a temperature rise that disagree cancel out, and mornings after illness, travel, alcohol, poor sleep or a vaccine are skipped. It moves the period estimate only.

**B5 · `wearable-wrist-temp-luteal-anchor-narrows-band`** — *Continuous temp → retrospective ovulation confirm → luteal anchor.*
Same statistical payoff as B4 but automated from Health Connect wrist/skin temperature (or manual BBT). OUTPUT sustained post-ovulatory rise confirms ovulation ~1 d prior; next period = ovulation + personal luteal length (narrower, higher confidence); when **no clean shift (~⅓ of cycles)**, fall back to the calendar band **with no penalty**. HOW three-over-six on the temp stream; luteal_len = user median once ≥2 confirmed, else the 12.4 d prior *with spread*. PRESENT "Your temperature rose the way it does after ovulation, so we can predict this period more tightly than usual"; when absent "No clear temperature shift this cycle — your range stays a bit wider." Wrist temp is more sensitive than BBT (0.62 vs 0.23) but lower-specificity → **multi-night sustained-elevation + calendar fusion**, never a raw single-night threshold. Opt-in, read-only, foreground. [T1+T2] Zhu JMIR 2021 (PMC8238491); Baker Temperature 2020 (PMC7575238); Goodale JMIR 2019 (PMC6495289).

**B6 · `wearable-rhr-luteal-corroboration`** — *Resting-HR rise corroborates window CLOSE (never a standalone detector).*
INPUTS Health Connect resting/sleeping HR + cycle day → OUTPUT a sustained rise above the *personal* follicular baseline near expected ovulation corroborates luteal onset → raises fertile-window-**close** confidence + firms the next-period anchor; **descriptive only, never a "safe day."** MECHANISM luteal progesterone raises resting HR ~2–4 bpm (Ava +2.46; Shilaih +3.8 mid-luteal). HOW follicular baseline = mean+SD of nightly RHR over days ~5–12; luteal onset when nightly RHR ≥ baseline + max(2 bpm, 1 personal SD) for ≥3 nights; require the baseline to exist (≥~1 prior cycle of wearable nights). WHY a real physiological corroborator for wearable owners, zero manual effort. PRESENT "Your resting heart rate has risen the way it often does after ovulation, so your fertile window has likely closed" — **must carry the inline non-contraception caution** (this copy is contraception-adjacent and RHR is noisy). Falls back to calendar with no penalty when absent/noisy. [T1] Goodale JMIR 2019 (PMC6495289); Shilaih Sci Rep 2017 (PMC5431053); npj Digit Med 2024.

### 3C — Bleeding / heavy-flow / anemia → Insights (VOLUME axis)

**C1 · `pbac-chart-consistency-and-anemia-odds-tier`** — *One consistent PBAC weight set + its matching cutoff → a hedged anemia-odds tier.*
INPUTS PBAC cycle score (from `flow_intensity`+`product_type`+`clot_size`+`flooding_count`) + threshold constant → OUTPUT a two-tier non-diagnostic screen where crossing the HMB cutoff maps to a *quantified-but-hedged* anemia-odds tier (the heavy band carried ~3.5× higher odds of anemia; OR 3.56, 95% CI 1.45–8.85). MECHANISM ≥80 mL = HMB, but **which PBAC cutoff equals 80 mL depends on the weight table** — original Higham weights → PBAC≥100; modified-Janssen weights → PBAC≥150. Mixing one chart's weights with the other's cutoff silently mis-screens *everyone*. HOW **pick ONE weight table, document it, set `PBAC_HMB_SCREEN_THRESHOLD` to its matching cutoff** (100 for Higham, 150 for Janssen) — never 100 alongside Janssen weights; tiers = below-screen / heavy (>threshold) / strongly-heavy (≥1.5×). WHEN per cycle with sufficient flow logging; suppress on low data. WHY prevents a latent scoring bug and anchors the nudge in real risk. PRESENT "Cycles in this range are **linked to** a few-fold higher chance of low iron — an association, not a diagnosis; consider asking a clinician about a ferritin test." Use "linked to," not "causes"; **express the CI in words, never quote 3.56× in the UI** (single-cohort magnitude). [T1+T2] Ekroos Acta Obstet Gynecol Scand 2024 (PMC11266725); AJOG 2023 S0002-9378(23)00024-8; MacLean IJGO 2023; PMC11665629.

*(Bleeding also has strong MODERATE connections — PBAC product-type weighting, iron-loss velocity, fatigue+heavy-flow corroboration, duration×volume, objective-vs-subjective discordance, contraception-aware flow, life-stage referral copy — catalogued in §4.)*

### 3D — PMS/PMDD cyclical pattern → Insights (prospective, whole-cycle only)

> The whole read-out is gated by **R6 (prospective-only)** and **R2 (data-sufficiency)**. It **lags one period** by construction. It never states a diagnosis.

**D1 · `retrospective-invalidity-prospective-only-guardrail`** 🟢 — *Only prospective daily severity feeds the read-out.* No retrospective questionnaire, no self-label input; if a user self-identifies as having PMDD, treat as context, never as an input that flips the read-out. MECHANISM recall over-reports cyclicity; ~40% of self-referred "PMDD" is actually premenstrual *exacerbation*; C-PASS found retrospective report a poor predictor of the prospective pattern. PRESENT feature onboarding: "The only reliable way to see a premenstrual pattern is day-by-day logging over time — not memory." [T1+T2] Eisenlohr-Moul C-PASS 2017 (PMC5205545); Front Glob Womens Health 2023 (PMC10711063); DSM-5-TR; StatPearls NBK532307.

**D2 · `cross-cycle-perimenstrual-frame-anchoring`** 🟢 — *A luteal week is only scoreable once the NEXT period confirms it.* Pair premenstrual days −7..−1 of cycle N with follicular days 4–10 of cycle N+1; **never anchor the luteal window off a *predicted* onset** (that injects prediction error into a diagnostic-adjacent test). HOW build frames only from consecutive *observed* `period_start` pairs; don't compute the current cycle's premenstrual window until the next start is logged. PRESENT "We'll check this cycle for a premenstrual pattern once your next period begins." [T1] C-PASS 2017 (PMC5205545) — definitional.

**D3 · `symptom-count-and-core-affective-mood-gate`** 🟢 — *PMDD-type tier requires ≥5 cyclic symptoms AND ≥1 MOOD (core-affective) symptom.* MECHANISM DSM-5 requires ≥5 with ≥1 of {affective lability, irritability/anger, depressed mood, anxiety/tension}; 1–4 = lesser MRMD; a physical-only cyclic pattern is a *different* entity (route to dysmenorrhea/FIGO framing, not the mood read-out). HOW tag the 4 core-affective items in the catalog; person-level: count(qualifying) ≥`CPASS_MIN_SYMPTOMS_PMDD_TYPE` AND ≥1 core-affective → "PMDD-type"; 1–4 with a mood item → "subthreshold (MRMD-like)"; all-physical → cyclic-physical framing; interference/QoL items excluded from the count. PRESENT headline scales with tier, never states the diagnosis; if the user logs no mood items: "Add mood entries to let Sable check for premenstrual mood patterns." [T1+T2] C-PASS 2017; DSM-5-TR Criterion B; Endicott DRSP 2006 (PMID 16172836).

**D4 · `minimum-data-sufficiency-and-missing-day-gate`** 🟢 — *≥3 of 7 daily ratings in EACH window per cycle, and ≥2 valid frames before any person-level statement.* MECHANISM means from 1–2 days are noise; C-PASS requires ≥3/7 per week + ≥2 frames. HOW frame valid iff premenstrualDaysLogged ≥3 AND follicularDaysLogged ≥3; person-level iff validFrames ≥`CPASS_MIN_VALID_FRAMES`; below → show coverage progress, don't compute a mean. PRESENT empty "Log daily through 2 full cycles (incl. the week before and the days just after each period) to unlock your premenstrual pattern check"; partial → progress UI ("1 of 2 cycles; 4/7 days this week"); never hide the coverage number. [T1] C-PASS 2017; DSM-5-TR.

**D5 · `romans-honest-null-and-report-the-users-own-pattern`** 🟢 — *Report only the user's own logged pattern; render a NO-pattern result as a first-class, equally-prominent outcome.* MECHANISM Romans 2012 (47 prospective studies): ~38% found no mood↔phase association; a universal premenstrual mood syndrome is not supported in the general population → only individual prospective data can justify an individual statement, and for many users it shows *less* cyclicity than expected. HOW never ship universal phase→mood copy; compute only the user's luteal-vs-follicular contrast; if data show less cyclicity than anticipated, say so plainly. PRESENT positive "In your logs, [symptom] tended to be higher in the days before your period"; **null (equally prominent):** "Your logs so far don't show a clear premenstrual mood pattern — that's common and completely normal." Never "Your luteal phase makes you irritable." This is the operational form of `SCIENCE-FRAMEWORK §7`'s 🔴 weak-evidence guardrail. [T1] Romans Gend Med 2012 (PMID 23036262); Brain Sci 2023 (PMC9856962).

**D6 · `chronicity-aggregation-and-provisional-confidence-scaling`** 🟢 — *Person-level confidence scales with how many logged cycles qualify; report an honest proportion, never a binary flip at exactly 2.* HOW qualifyingCycles = count of valid frames meeting D3; <2 → "no confirmed pattern yet"; ==2 → "provisional/emerging"; high ratio across many frames → "consistent"; always render the ratio ("3 of your last 4 logged cycles showed this pattern"). PRESENT provisional "an early signal — keep logging to see if it holds"; always ends "This describes your logs, not a diagnosis — consider sharing it with a clinician." [T1+T2] C-PASS 2017; DSM-5-TR ("majority of cycles over a year"); Epperson (PMC5291290).

### 3E — Life-stage & contraception routing → Insights + engine preconditions

> **`hormonal-contraception-masking-gate` (E6) runs first** and can disable the perimenopause + PCOS engines entirely.

**E1 · `anovulatory-method-suppresses-fertility-and-menstruation-stats`** 🟢 — *Anovulatory-method routing.* For combined pill/patch/ring, DMPA injection, implant (and variably POP/LNG-IUD): **suppress the fertility window** and **relabel bleeding withdrawal/breakthrough**, so FIGO endocrine-cycle flags aren't computed as if they reflect the user's ovarian cycle. MECHANISM CHC/DMPA suppress the HPO axis; the hormone-free bleed is a withdrawal bleed; "ovulation day" from method-driven bleeding is meaningless and, for fertility, dangerous to imply. HOW map each `ContraceptionType` to a suppression class (combined/injection → suppressed, hard-hide fertility; implant → mostly; desogestrel/drospirenone POPs → usually, norethindrone/norgestrel POPs → only sometimes; hormonal IUD → many users still ovulate; hide the window for all of them; copper/none → preserved). WHY prevents a fake fertile window (flirts with the forbidden contraception line) and mislabelled "abnormal" cycles. **Built 2026-12-23** (`ContraceptionTimeline`, `CycleForecaster`). [T1+T2] FSRH CHC 2019/2023; CDC/WHO MEC; PMID 29172413.

**E2 · `progestin-only-expected-bleeding-normalization`** 🟢 — *Normalise irregular/absent bleeding against a time-since-start expectation, not "abnormal."* Irregular spotting/amenorrhea on implant/DMPA/hormonal-IUD/POP are presented as known, common method effects; the FIGO irregularity/oligo/amenorrhea flags + PCOS/perimenopause reads are **suppressed** for these users. **Preserve red-flag exceptions:** newly heavy/prolonged bleeding, or new bleeding after long amenorrhea, still routes to a gentle "worth mentioning." HOW needs an optional method-start date to be precise; without it, generic framing. PRESENT "Irregular spotting or no bleeding is common and expected on [method], especially early on — not a sign your cycle is broken." Say that it *often settles* only where that is shown (hormonal IUD, extended pill use); **not for the implant or POP**. (Present prevalences as illustrative ranges, not fixed values.) [T1+T2] Contraception systematic review (S001078240900050X); PMID 29172413; ACOG FAQ; SOGC 2025.

**E3 · `copper-iud-ovulation-preserved-flow-amplified`** 🟢 — *Copper IUD is the one contraceptive where cycle/fertility logic stays valid (ovulation preserved), but recalibrate the HMB expectation.* Keep cycle-length stats + the (broad, non-contraceptive) fertility window; when the PBAC/HMB screen trips, prepend a copper-IUD context (heavier/longer/crampier is expected, esp. first 3–6 months, though the extra blood loss can persist) but **keep the anemia nudge alive at the stronger threshold**. **Watch:** the non-contraception caution must be *especially* prominent since a copper-IUD user relies on the device — the fertility window must never read as usable fertility-awareness. [T1+T2] FSRH IUC 2023; Hubacher/Grimes review.

**E4 · `perimenopause-early-transition-straw-minus2`** 🟢 — *Early-transition life-stage context: a persistent ≥7-day swing between consecutive cycles + age.* INPUTS consecutive `cycle_length` differences + `birth_year` + gate(contraception none/copper) → OUTPUT a gentle non-diagnostic Insights card, distinct from the FIGO regularity axis. MECHANISM STRAW+10 stage −2 = persistent ≥7-day difference between *consecutive* cycles, "persistent" = recurs within 10 cycles; reflects declining follicle pool. HOW abs(len[i]−len[i−1]); trigger when a ≥`STRAW_EARLY_TRANSITION_DIFF_DAYS` consecutive difference recurs ≥twice within `STRAW_PERSISTENCE_WINDOW_CYCLES`; soft-contextualise with age≥~40 (don't hard-gate). WHY perimenopausal women are a core Sable audience; naming an unsettling change as a recognised life stage — not a scary "irregular" alarm — is Sable's voice. PRESENT possibility not conclusion: "This is one common pattern in the menopausal transition — it can also have other causes, so it's worth mentioning to a clinician." Never "you are perimenopausal" (Sable can't measure FSH/AMH). Needs ≥4–6 consecutive *natural* cycles. [T1+T2] STRAW+10 Harlow 2012 (PMC3340903); ReSTAGE; SWAN cohort.
*(Companion MODERATE: `perimenopause-late-transition-60day-amenorrhea` — a ≥60-day gap in a peri-age user; `perimenopause-vms-plus-irregularity-context`.)*

**E5 · `adolescent-gynecological-age-variability-tolerance` + `adolescent-90day-single-cycle-flag`** 🟢 — *Widen + don't-flag normal teen variability, with a single-event safety valve.* For early-post-menarche users: wider band + suppress the adult "irregular" flag using age-appropriate norms (gyn-age <1 yr → never flag; yr 1–3 normal 21–45 d; ≥3 yr → adult constants). **Safety exception (fires even ONCE):** any single inter-period gap ≥`ADOLESCENT_SINGLE_GAP_REFERRAL_DAYS` (90) → a gentle referral card; no menarche by age `PRIMARY_AMENORRHEA_AGE_YEARS` (15) → primary-amenorrhea prompt — deliberately **not** requiring the adult 6-month window. MECHANISM immature HPO axis → variable/anovulatory early cycles (ACOG 651), but ACOG explicitly warns clinicians **not** to reassure a >90-day teen gap as "normal." HOW optional data-minimised `menarche_year` sharpens gyn-age; else approximate from `birth_year`. PRESENT non-pathologising "In the first years of having periods, cycles are often uneven — that's expected"; the 90-day card is warm, low-alarm, dismissible, one per event. [T2] ACOG CO 651 (PMID 26595586); 2023 Int PCOS Guideline; AAP.

**E6 · `hormonal-contraception-masking-gate-for-lifestage-engines`** 🟢 — *Meta-rule: any hormonal method disables the perimenopause (STRAW) and PCOS engines, with an explanation.* MECHANISM STRAW+10 explicitly says its bleeding-based staging **cannot** be applied under hormonal contraception; the pill regularises cycles and masks hyperandrogenism, so PCOS can't be assessed on it. HOW wrap E4/E5-peri/PCOS behind one guard: if `contraception_type` ∈ any hormonal method → don't compute/display; copper + none/null pass through. PRESENT "Because you use a hormonal method, your bleeding reflects the method rather than your natural cycle, so Sable doesn't try to read menopausal-transition or PCOS patterns from it. If you stop the method, these can become available again." After stopping, cycles can take some months to settle, so the first cycles stand alone. This is the **strongest form of the honesty rule** (refuse to output a pattern the data can't support). [T2] STRAW+10; 2023 PCOS Guideline; FSRH CHC.

**E7 · `birth-control-effects-shown-to-the-user`** — *What the app says about each method, and its source. Change the wording and this table together.*

| Method | What Sable says | Source | Grade |
|---|---|---|---|
| Combined pill, patch, ring | Bleeding starts about 2–4 days after the last active one; spotting is commoner in the first 3 months; when to test after a missed bleed | PMC7315546 [T1]; YAZ, Xulane, NuvaRing and Seasonique labels [T2] | 🟡 |
| Few or no breaks | Unscheduled bleeding is common for 3–6 months | US SPR 2024 [T2] | 🟢 |
| Progestin-only pill | Irregular bleeding; whether ovulation stops depends on the pill | US SPR 2024, norethindrone and drospirenone (Slynd) labels [T2]; PMID 10221231 (desogestrel) [T1] | 🟢 |
| Hormonal IUD | Irregular for 3–6 months, then often lighter; many still ovulate; test if bleeding stops suddenly; severe pain needs care right away | Mirena and Kyleena labels, US SPR 2024 [T2] | 🟢 |
| Copper IUD | Ovulation continues; periods may be heavier or longer; a missed period or severe pain needs attention | US SPR 2024, Paragard label [T2]; PMID 7587189 [T1] | 🟢 |
| Implant | May stay irregular; the first 3 months hint at the later pattern | Nexplanon label [T2] | 🟡 |
| Injection | No bleeding in about half by 12 months; return of ovulation is slow and varies | Depo-Provera label [T2] | 🟢 |
| Emergency pill | Next period may shift by days, sometimes over a week; bleeding soon after may not be a period; test if over a week late or no bleed in 3 weeks; severe pain needs care right away | ella label, US SPR 2024 [T2]; PMC2853373 [T1] | 🟢 |
| Temperature on combined methods | Raises morning temperature slightly | PMID 11512029 (10 users) [T1] | 🟡 |
| After stopping | First cycles vary, for up to nine months in one study | PMID 12396560 [T1] | 🟡 |

**Never say:** that a method is working or that the user is protected; that a missed bleed is "late" or rules out pregnancy; that every hormonal method stops ovulation; that bleeding will settle on the implant or POP; when fertility returns; that a method causes mood, weight or libido changes. Do not cite the retracted PMID 10095979.

**What counts:** averages, regularity and symptom patterns use only cycles untouched by a hormonal method or emergency pill — or, on a hormonal method, only bleeds on that method. Charts show everything. The prolonged and heavy bleeding flags always look at all bleeding.

### 3F — Annotation, outlier & wearable data-quality → prediction + fertility precision

**F1 · `illness-vaccine-transient-selfresolving-exclusion`** 🟢 — *Illness/fever/vaccine tag + a long cycle → single-cycle exclusion, predict the NEXT cycle from pre-event normal.* MECHANISM immune activation transiently perturbs the HPO axis (lengthening the cycle it falls in) but is **self-limiting**: COVID vaccination raised cycle length ~0.71 d/dose (up to ~3.7 d if two doses in one cycle) and **resolved by the next cycle**. Because it reverses in one cycle, the correct move is *single-cycle exclusion, not re-baselining*. HOW if tag ∈ {illness,fever,vaccination,acute-med} on a cycle longer than median+threshold → weight 0 in baseline, set next prediction from the *pre-event* central estimate. PRESENT "A cold, fever, or recent vaccine can push one cycle a little longer — this usually settles by your next period. We won't treat this month as your new normal." **Caveat the stream owns:** the illness/fever arm generalises from the *vaccine* evidence (SARS-CoV-2 *infection* was null in NHS3); operationally safe. [T1] Edelman BMJ Med 2022 (PMC9665108); Wang AJOG 2022 (PMC9277995); Edelman Obstet Gynecol 2022 (PMC8936155).
**Tried and left out (2026-12):** leaving one unusual cycle out of the estimate when an event was logged in it. On simulated cycles it moved the average miss by about 0.1 day, because the median already shrugs off one odd cycle, and it made windows too narrow for people with irregular cycles who log events often. Events still keep temperature readings out (B4).

**F2 · `weight-change-tag-energy-availability-oligomenorrhea-pattern`** 🟢 — *Weight-change tag + repeated long/absent cycles → chronic energy-availability pattern (handled differently from a one-off outlier).* MECHANISM low energy availability suppresses GnRH pulsatility (leptin/kisspeptin) → oligo/anovulation; unlike a single stressed cycle this *recurs*, so it's signal, not noise. HOW rolling ~4–6 cycle window: if ≥2 are weight-tagged AND (length >`CYCLE_LENGTH_NORMAL_MAX_DAYS` or skipped) → do **not** outlier-downweight; instead widen the band + lower confidence, and after the FIGO 6-month majority window surface a non-diagnostic frequency flag with the weight context attached. **Key honesty guard:** key the flag on the observed **cycle pattern**, not the weight number (BMI/weight is a poor independent predictor of amenorrhea). PRESENT "Over the last few months your cycles have been longer than usual, during a time you marked weight change. Big or fast weight changes can affect ovulation. This isn't a diagnosis — consider mentioning it." Never names FHA/RED-S. [T1+T2] Loucks JCEM 2003; Gordon Endocrine Society FHA 2017; PMC11397038; FIGO 2018.

**F3 · `wearable-wrist-temp-luteal-anchor`** — see **B5** (F-stream duplicate; same rule).

**F4 · `wearable-rhr-luteal-corroboration`** — see **B6**.

**F5 · `annotation-sleep-tags-gate-temperature-ovulation-detection`** 🟢 — *Confounded days are excluded from ovulation detection (R7).* INPUTS tag ∈ {fever,illness,alcohol,travel} OR short/broken sleep (Health Connect) + temperature stream → OUTPUT those days' temperature is **excluded** (marked, disregarded) from thermal-shift detection; RHR/HRV corroboration confidence is also lowered. MECHANISM these are the standard fertility-awareness BBT confounders ("mark and disregard"); a fever/hangover spike otherwise satisfies a naïve shift detector and places a false ovulation, corrupting the luteal anchor. HOW drop day if tag present or HC sleep <~3 h contiguous/flagged; interpolate/skip rather than feed it in; if too many days excluded → "not enough clean temperature data this cycle." PRESENT show excluded days greyed, not deleted: "We skipped your temperature on days you marked fever/alcohol/travel or slept poorly — those can raise your reading and hide the real pattern." **This turns Sable's own annotation tags into a precision multiplier for the biometric features.** [T2] StatPearls NBK546686; Baker Temperature 2020 (PMC7575238); Cleveland Clinic BBT.

---

## 4. MODERATE connections 🟡 — implement with hedged confidence

Real and useful, but each has a caveat (thin magnitude, single source, low reach, or [JUDGMENT] thresholds). Ship them, but never let their copy sound more certain than the evidence. Grouped by area; rule + why-moderate.

**Prediction (A):**
- `asymmetric-skew-prediction-band` — band's **late tail longer than early** (e.g. −2/+4, not ±3), from the user's empirical 10th/90th quantiles at ≥5–6 cycles (skew-adjusted log-normal prior below that). *Why 🟡:* skew magnitude is user-specific; collapses to symmetric for regular users. [T1] Bull 2019; Urteaga MLHC 2021.
- `backward-dated-phase-from-prediction` — estimate current phase/ovulation by **counting back the luteal length from the predicted next period**, not forward "day 14"; band inherits the prediction width; tightened by BBT/LH if logged. *Why 🟡:* calendar-only phase is inherently rough → always a band + non-contraception caution. [T1+T2] Bull 2019; Fehring 2006; Wilcox 2000.
- `stat-outlier-annotation-fusion` — fuse MAD-based statistical outlier detection (|mod-z|>`MAD_OUTLIER_Z`) with the user's tags to decide include/downweight/exclude; an **untagged** outlier becomes a gentle "want to note why?" prompt (improves future data). Never exclude silently; keep the raw value. [T1] arXiv:2102.12439; Iglewicz–Hoaglin.
- `recency-weighted-drift-tracking` — EWMA / trailing-window (last ~6–12 cycles) so real drift (cycles shorten ~0.18 d/yr; lengthen toward perimenopause) is tracked, with a change-point that widens the band + a non-diagnostic note. [T1] Bull 2019; STRAW+10.
- `per-user-ar1-autocorrelation-correction` — a small **bounded** lag-1 correction, applied **only** when the user's own residual series shows a stable sign (else ρ=0). Silent (improves the point, not the copy). *Why 🟡:* needs ≥8–10 cycles; off by default. [T1] Sci Rep 2021 (PMC8379295).
- `calibrated-confidence-tiers-coverage` *(adversarially downgraded high→🟡)* — map SD → band multiplier + confidence label so a "80%" band truly covers ~80% (≈±1.28 SD, wider for skew); **and** once n≥6–8, self-widen if empirical coverage < claim. *Why 🟡:* the single-user empirical recalibration is statistically thin on ~6–8 cycles — keep the SD→multiplier mapping, treat the self-recalibration as a soft nudge. Present coverage in **frequency words** ("about 4 in 5 of your recent periods started within this range"). [T1] Urteaga MLHC 2021 (PMC8782440); Broad 2022 (PMC9047811).

**Ovulation (B):**
- `cervical-mucus-peak-day-prospective-opener` — mucus **opens** the window prospectively + estimates ovulation at peak+0/+1 (≥95% within ±3 d); the one sign BBT can't give. Caveat: infection/lubricants/meds alter mucus → "one clue, not proof." [T1+T2] Ecochard BJOG 2001; Contraception 2002.
- `lh-surge-most-precise-prospective-timing` — a positive LH test → "ovulation likely in the next ~1–1.5 d" (2-day band, never an hour); don't reset on repeat positives. [T1+T2] Direito Fertil Steril 2013 (PMID 22999798); Clearblue LH-to-ovulation.
- `mucus-temp-concordance-cross-validation` — when mucus-peak and thermal-shift days agree within ~2 d → best single ovulation estimate (midpoint, higher tier); **disagree → widen** + say why; gates whether the luteal back-calc trusts this cycle. [T1] Ecochard 2001; PMC8238491.
- `confidence-escalation-ladder-by-signal-count` *(downgraded high→🟡)* — the tier *ordering* is evidence-backed (calendar ~3.44 d/sens 0.45 → one sign → two agreeing signs, narrower each step); the **exact band widths are [JUDGMENT]** and the 3.44 anchor traces to a single (Oura) source → don't quote absolute numbers in UI, keep the ordering + the "disagreement widens" + non-contraception cap. [T1] npj Digit Med 2026 (PMC12886881); Frank-Herrmann 2007.
- `wearable-nocturnal-temp-automated-ovulation-estimate` *(downgraded high→🟡)* — wearable temp is a legitimate retrospective estimator better than calendar, **but the headline "MAE 1.26 d / 2.7× tighter" is Oura's own manufacturer validation (COI)**; independent pooled data are more conservative (~0.79 sensitivity, best at ±2–3 d). Present "~1–2 days on average," never the precise figure. Same rule as B5. [T1] JMIR 2025 (PMC11829181); npj Digit Med 2026.
- `multi-parameter-wearable-fusion-marginal-gain` — adding RHR/HRV/respiratory-rate to temperature is a **marginal** gain (0.89 vs 0.87; RF 0.91), mainly useful to reject artifact nights — do **not** advertise multi-sensor as a step-change. [T1] npj Digit Med 2026 (PMC12886881).
- `rhr-hrv-luteal-corroborator-not-detector` — RHR+HRV may only *corroborate* a temperature/mucus phase, never open a window or stand alone; hide if wear is intermittent. [T1] Shilaih 2017; Schmalenberger 2019 (PMC7141121).
- `signal-absence-no-ovulation-honest-empty-state` — absent shift + no LH + no mucus-peak in a **completed, well-logged** cycle → "no ovulation sign detected" (distinguish "possibly anovulatory" from "not enough data"); protects the luteal back-calc from a phantom ovulation; a **repeating** pattern → gentle clinician nudge. Never "anovulatory" from one cycle. [T1+T2] PMID 3884396 (~15% no-shift); StatPearls NBK546686.

**Bleeding (C):**
- `pbac-product-type-asymmetric-weighting` — same saturation weighted differently by product (soaked pad 20 vs soaked tampon 10; +clot, +flooding); **cups/discs/period-underwear have no validated weights** → fall back to relative-to-self trend, never synthesise mL. **Requires wiring `product_count`/`flooding_count` into `setFlow()`.** [T1+T2] Higham BJOG 1990; Ekroos 2024.
- `objective-vs-subjective-flow-discordance` — when the **objective** proxy (product_count × saturation + flooding + clots) says HMB but self-rated `flow_intensity` is only "normal," **trip the screen anyway** (catches normalised heavy flow); defaults to the objective result. Needs the forward-provisioned writers. [T1+T2] Ekroos 2024; PMC11665629.
- `cumulative-iron-loss-velocity` — iron-drain salience = volume band × frequency (365/median cycle_length); heavy **and** short cycles compound → earlier iron nudge. **Qualitative tier only, never a mg/year number.** [T1+T2] MacLean IJGO 2023; AJOG 2023.
- `cyclical-fatigue-plus-heavy-flow-anemia-corroboration` — logged fatigue clustering peri-menstrually **+** a heavy-flow cycle raises the *salience* (not certainty) of the iron nudge; ≥2 co-logged IDA symptoms (fatigue+dizziness/breathlessness/pica/RLS) escalate the copy. **Fatigue alone never triggers anything.** [T1+T2] IronWoMan RCT (PMC7284357); AJOG 2023.
- `duration-times-volume-compound-aub` — prolonged (>8 d) **and** heavy over the 6-month majority window → one higher-priority combined flag instead of two dismissible ones (both axes still independently chartable per guardrail 6). [T2] FIGO 2018; ACOG 651.
- `contraception-aware-flow-interpretation` — branch flag logic on `contraception_type`: copper IUD → "heavier is expected, but keep the iron note"; LNG/implant/injection/POP → light/absent is expected (less iron loss is shown for the LNG-IUD only); new method → add context to the prolonged/heavy flags for 3 months (combined) or 6 months (extended use, copper IUD), only when the bleeding began after the method; never for the implant or hormonal IUD; combined withdrawal bleeds excluded from HMB volume norms. [T1+T2] Ekroos 2024; copper-IUD +55% flow (Contraception 1995, PMID 7587189); FIGO 2018.
- `lifestage-bleeding-disorder-referral-emphasis` — modulate the **referral copy** (never the detection threshold) by age: teen HMB, esp. **heavy-since-menarche**, adds "bleeding-disorder + ferritin worth checking" (~20–33% of adolescent HMB is VWD/low-VWF); peri-age emphasises new heavy/irregular bleeding warrants evaluation. [T1+T2] ACOG CO 785 (PMID 31441825); ACOG 651.

**PMS/PMDD (D):**
- `cpass-four-dimension-per-symptom-cyclicity` — the atomic per-symptom/per-cycle boolean all higher read-outs aggregate from: all four of RELATIVE ELEVATION (≥`CPASS_RELATIVE_ELEVATION`), ABSOLUTE SEVERITY (≥`CPASS_ABS_SEVERITY` on ≥2 premenstrual days), ABSOLUTE CLEARANCE (follicular max ≤`CPASS_ABS_CLEARANCE_MAX`), DURATION (≥2 days). Never surface the raw booleans as a verdict. [T1+T2] C-PASS 2017; DRSP 2006; DSM-5-TR.
- `absolute-clearance-discriminates-pmdd-from-pme` *(downgraded high→🟡)* — the follicular-baseline (≤3) clearance test separates a true premenstrual pattern from **premenstrual exacerbation** of an ongoing condition (~40% of self-referred "PMDD" is PME). **Different, safer clinician nudge** for PME-like. *Why 🟡:* "late clearance" can make some true PMDD look non-clearing → keep it a soft, referral-oriented message, not a hard branch. [T1+T2] C-PASS 2017 (PMC5205545); Front Psychiatry 2024 (PMC11338788); DSM-5-TR.
- `contraception-anovulation-confounds-the-premenstrual-read-out` — a hormonal/anovulatory method **caveats or suppresses** the read-out (the pattern depends on ovulatory hormone swings; withdrawal bleeds aren't true menses; continuous no-bleed regimens → no anchor → suppress). [T1+T2] StatPearls NBK532307; DSM-5-TR.
- `severity-scale-calibration-1to4-vs-drsp-1to6` — the C-PASS thresholds are calibrated to the **1–6 DRSP** scale; rescale for Sable's 1–4 general scale (≥3 severe, ≤2 clear) and **prefer the 6-point scale for mood items** when the user opts into the read-out. [T1] C-PASS 2017; DRSP 2006.

**Life-stage (E):**
- `perimenopause-late-transition-60day-amenorrhea` — a ≥`STRAW_LATE_TRANSITION_AMENORRHEA_D` (60) cycle gap in a peri-age user off hormonal methods = STRAW late-transition context (distinct threshold from early). [T2] STRAW+10.
- `pcos-oligomenorrhea-plus-androgen-symptom-pattern` — persistent oligo/anovulatory cycles (length >38 d or skipped) **+** logged androgen-adjacent symptoms (acne) → a **screening PATTERN only** ("some people with this pattern discuss PCOS with a clinician"); never a diagnosis (Sable can't measure androgens/ultrasound); **gated off by E6**. [T2] Rotterdam 2003 / 2023 Int PCOS Guideline.
- `perimenopause-vms-plus-irregularity-context` — rising cycle variability **+** self-logged vasomotor symptoms + age → perimenopause context (non-diagnostic). [T2] STRAW+10.
- `combined-method-schedule-driven-prediction-no-late-alarm` — combined-method bleeds follow the packet, not the ovary → predict on schedule + **kill the "you're late" alarm** (the deterministic half of A5). [T2] FSRH CHC.

**Context / wearable (F):**
- `stress-illness-tag-asymmetric-longbiased-downweight` — a stress/illness tag → **asymmetric (long-biased) downweight** of that cycle's length and its SD contribution (the mechanism delays ovulation → lengthens *this* cycle). [T1] stress-menstrual literature.
- `exercise-training-load-tag-reds-adjacent-flag` — heavy-training tag + oligomenorrhea (gated by contraception) → a RED-S-adjacent non-diagnostic pattern (downweight for prediction **but preserve the flag**); never names RED-S. [T1+T2] Endocrine Society FHA 2017.
- `travel-shiftwork-tag-circadian-transient-vs-chronic` — travel/shift tag → transient single-cycle downweight for a trip, but **partial re-baselining + a regularity note** for *chronic* shift work. [T1] circadian-disruption literature.
- `multisignal-wearable-fusion-concordance-gate` — require **≥2 agreeing signals** (temp↑ + RHR↑ + resp↑ + HRV↓) before raising phase/ovulation confidence. [T1] npj Digit Med 2024/2026.
- `data-sufficiency-gating-thresholds` — the general form of R2: per-feature min counts (cycles / wearable nights / prospective-symptom cycles) → honest "still learning" empty states (see §8). [T1] cross-cutting.
- `medication-start-stop-baseline-breakpoint-nsaid-flow-exclusion` — a med start/stop tag = a **structural breakpoint** (re-segment history rather than blend across it); **exclude NSAID days from the volume trend** (NSAIDs reduce measured flow). [T1+T2] AUB/NSAID literature.

## 5. LOW 🔴 / weak-evidence — implement conservatively or user's-own-data-only

- `imb-times-ovulation-window-context` 🔴 — for **light** spotting near the (rough, low-confidence) estimated ovulation day, add "mid-cycle spotting can be ovulatory and is often benign" **alongside — never instead of** — the standard IMB flag; timing may **never** suppress the flag; medium/multi-day/recurrent IMB → plain flag. [T2] Wilcox 2000; FIGO 2018.
- `longitudinal-flow-trend-progressive-hmb` 🔴 — a sustained upward step in the volume band across ≥6 cycles → a purely **descriptive** "trending heavier" note (no cause), outlier-cycles excluded. [T2] StatPearls AUB; FIGO 2018.
- **Phase → mood/energy universal claims (the 🔴 zone from `SCIENCE-FRAMEWORK §7`):** never assert a universal "cycle syncing"/phase-mood/energy prescription. Only ever report the user's **own** prospectively-logged pattern (D5), and render a null as a first-class result. This is a hard honesty boundary, not a build target.

---

## 6. Dependency map — the order to build in

Connections depend on each other; build upstream first. **Bold** = a hard prerequisite.

```
R4 contraception routing (E1/E5-gate/E6)  ─┐  runs BEFORE any cycle math
                                            ▼
period_start history
   → A1 robust central + skip-detection  ──► A3 shrinkage (cold-start)  ──► A2 within-cycle Bayesian re-centre
        │                                        │
        │                                        ├─► calibrated bands (A6🟡) + asymmetric band (🟡)
        │                                        └─► A4 lifestage widening (needs birth_year)
        ├─► R5 outlier/annotation fusion (F1/F2/stress/travel/med tags)  ──► cleaner central estimate
        └─► FIGO axes (freq/reg/dur/vol)  ──► trend flags  ──► HMB screen (C1, needs product_count/flooding ⚠)
                                                                     └─► anemia velocity/fatigue corroboration (🟡)

ovulation signals (mucus/LH prospective | BBT/wearable retrospective, ordered by R1)
   → B2/B5 confirm ovulation  ──► B4 luteal back-calc  ──► TIGHTENS A2/A-band (the payoff)
        └─ F5 data-quality gate cleans temp before detection

symptom_log severity (daily) + period_start anchor
   → D2 frame anchoring (needs next period)  ──► cpass per-symptom (🟡)  ──► D3 count+mood gate
        ──► D6 chronicity/confidence  ──► D1/D5 honesty guardrails wrap the whole read-out (R6)

life-stage (needs several natural cycles, E6 gate passed):  E4 peri-early · E5 adolescent · pcos(🟡) · peri-late(🟡)
```

**Minimum viable, no-extra-hardware core (build first — highest reach):** A1 → A3 → A2 (kills "you're late"); R4 contraception routing (A5/E1/E6) — unlocks the *zero-consumer* `contraception_type`; R5 outlier/annotation downweighting (needs `cycle_note`/tags schema); C1 HMB screen (needs `product_count`/`flooding_count` writers). These need **no** biometrics and deliver most of the value. Biometric-fusion (B2–B6, F5) is Tier 2/3 opt-in on top.

---

## 7. Per-screen manifestation (how it renders) → build to `UX-UI-GUIDE.md`

Every surface obeys: ≤2 taps from Home, all color via `MaterialTheme.colorScheme` roles, ≥48dp targets, ≥4.5:1 contrast, TalkBack semantics, ranges-not-points, non-diagnostic-with-why.

- **Home (glanceable "now"):** current cycle day + phase; **days-until-next-period as a sliding, re-centring shaded band** (A2) with a calm confidence chip + one-line reason (A3/A4); one-tap log. Empty state (n<2): "Still learning your pattern — no prediction yet." Contraception mode (A5) changes the copy ("scheduled withdrawal bleed" or "bleeding is often irregular on this method"). Never a bolded single date.
- **Calendar:** logged history + the shaded predicted range (asymmetric arms, 🟡); outlier/annotated cycles badged ("unusual — weighted less") with the raw value still shown (R5); skip-candidate prompts inline (A1).
- **Insights (depth on demand):** the four FIGO vital-sign trend charts; the HMB/anemia screen (C1) with word-form odds + ferritin nudge; the PMS/PMDD **provisional/consistent** card with coverage progress (D4/D6) and the honesty null-state (D5); life-stage context cards (E4/E5) sibling to the flags — **never on Home**. Every flag ends "consider mentioning this to a clinician."
- **Fertility (Tier 2/3, opt-in):** the window as a shaded band with labelled OPEN/CLOSE edges (B3); confidence chip that visibly narrows with more/agreeing signals (R3); retrospective temperature copy always past-tense (R1); **the hard non-contraception line on every output.** Empty state invites logging a body sign ("logging cervical mucus/temperature gives an earlier, more personal read than the calendar").
- **Settings › Health Connect:** opt-in, read-only, foreground; requests only the specific types used (temp/HR/HRV/sleep/resp-rate); explains each connection's value; nothing transmitted.
- **Notifications (discreet by default):** period lead-time reminder fires off the prediction band's near edge; **generic wording, never reveals cycle status on a lock screen**; log-nudges timed to the premenstrual + early-follicular windows to feed the C-PASS frames (D4).
- **Doctor-summary export (first-class button):** aggregates the four FIGO axes, tripped flags with their "why," confirmed-ovulation cycles, and annotated outliers — as an encrypted/local PDF/CSV; the honest, shareable form of the same data.

---

## 8. Data-sufficiency & gating (R2) — the honest empty-state contract

| Feature | Minimum before ANY output | Full confidence | Below-minimum empty state |
|---|---|---|---|
| Next-period point prediction | 2 completed cycles | 6+ cycles | "Still learning your pattern — no prediction yet" |
| Confidence tiers / calibrated band | 3 cycles | 6–8 cycles | band-only, "based mostly on typical ranges" |
| Asymmetric (quantile) band | 5–6 cycles | — | symmetric wide "still learning" band |
| Skip/multiple detection | 3–4 cycles | — | off |
| Robust outlier (MAD) downweight | ~5 cycles | — | keep raw, no downweight |
| AR-1 correction | 8–10 cycles | — | ρ=0 (off) |
| FIGO trend flags | 6-month majority window | — | no flag |
| HMB/PBAC screen | ≥1 well-logged cycle (product_type present) | — | "log flow with the product you used" |
| PMS/PMDD read-out | 2 valid frames, ≥3/7 days per window per cycle | many months | coverage progress UI |
| STRAW perimenopause | 4–6 consecutive natural cycles, off hormonal | — | show nothing |
| BBT/wearable ovulation | ≥6 pre + 3 post readings (per cycle) | ≥2 confirmed cycles for luteal personalization | "not enough consistent readings to read a shift" |
| Wearable RHR luteal | ~1 prior cycle of nights for baseline | — | calendar-only, no penalty |

---

## 9. New fields / schema additions required (Part F migration note)

Several connections need fields not yet in the DB. **Every one is additive (nullable columns / new tables) — the Part F–preferred shape** — and each needs an explicit Room `Migration`, a version bump, committed schema JSON, and a `MigrationTestHelper` test proving rows survive (per `CLAUDE.md` Part F). None is health-data-exempt: all live in the SQLCipher-encrypted DB.

- **Wire existing-but-unused columns:** `flow_logs.product_count`, `flow_logs.flooding_count` → write them via `setFlowDetail()` (enables C1, PBAC weighting, objective-vs-subjective).
- **Consume the stored-but-unused field:** `user_profile.contraception_type` → the R4 router (A5/E1/E2/E3/E6, C-contraception, D-contraception) — **done 2026-12-23**.
- **New:** cycle annotations — a `cycle_notes` table (cycle anchor date, free text) + a `cycle_tags` table or bitmask (stress/illness/travel/meds/sleep/weight/exercise) → R5, F1/F2, outlier fusion.
- **New (optional, minimised):** `menarche_year` (Int?) on profile → sharper gyn-age (E5); method dates → **done, `contraception_uses`**; QoL self-flag (Boolean) → FIGO HMB QoL half.
- **New (Tier 2/3):** `bbt`, `cervical_mucus`, `lh_test` per-day tables; Health Connect read cache (temp/HR/HRV/sleep/resp-rate) → B2–B6, F5. Health Connect requires only the specific data types, opt-in, read-only, foreground.

---

## Appendix A — Candidate matrix (§7.1) + high-confidence interconnection insights (§7.3)

**Unit of synthesis:** a *data connection* (≥2 fields → an insight). **65 candidates researched.** Scoring dimensions (derived from the datasets): **Evidence** (T1/T2 + independent-support count), **Reach** (fraction of users it helps with no extra hardware), **Feasibility** (on-device, sparse-data-graceful), **Honesty/Safety fit** (non-diagnostic, non-contraception, no false precision). Distribution: **32 high / 31 moderate / 2 low** from validation; after adversarial refutation + deliberation, **28 high / 33 moderate / 4 low-or-downgraded.**

**§7.3 rule applied:** a connection is HIGH only if (i) supported independently from ≥2 evidence bodies, (ii) survived a disconfirmation pass, (iii) passed the independent validation stream. Each HIGH entry in §3 lists its `independentSupports` (≥3 for most; the two definitional ones — D2, D4 — are graded on method-definitional necessity + a second DSM-5 support) and an explicit disconfirmation. The 4 refute-downgrades (`calibrated-confidence`, `wearable-nocturnal-temp`, `confidence-escalation-ladder`, `absolute-clearance-pmdd-pme`) failed clause (i) at the *magnitude* level (single conflicted source) though their *principle* holds — hence moderate.

**The standout high-confidence interconnection insights (best satisfy Sable's thesis):**
1. **`contraception_type` is the highest-leverage unused field.** It links to prediction (A5), fertility (E1), bleeding (C-contraception), PMDD (D-contraception), and life-stage (E6) — one stored field that must **branch the whole engine before cycle math**. Supported independently by the prediction dataset (calendar accuracy of scheduled bleeds) and the clinical dataset (FIGO/FSRH: withdrawal bleeds ≠ menstruation). **HIGH.**
2. **Ovulation tracking's real payoff is tighter *period* prediction, not fertility.** B4/B5 link the ovulation dataset (luteal < follicular variance) to the prediction dataset (Tier-1 core promise): a confirmed ovulation + the user's own luteal length narrows the next-period band — while banning the 14-day constant. **HIGH.**
3. **Annotation tags are a precision multiplier twice over.** They downweight outlier cycles in prediction (F1/F2/R5) *and* clean the biometric signal for ovulation detection (F5) — the context dataset feeding both the prediction and ovulation datasets. **HIGH.**
4. **Honesty is implemented structurally, not as copy.** Temporal-role sequencing (R1), prospective-only (R6), data-sufficiency gating (R2), and the masking gate (E6) are build-time invariants across every dataset — the engineering form of `CLAUDE.md §B.3`. **HIGH.**

## Appendix B — Deliberation audit trail (§3)

- **SEED = 2090300690** (`RANDOM<<15 ^ RANDOM ^ date`), `SEED%3 = 2` (lead-lens rotation); bytes [18,117,151,124] set each persona's starting source-domain (even→clinical-guideline first; odd→validated-app/wearable-study first; odd→disconfirming-literature first). Date 2026-07-03.
- **Multi-agent execution:** inventory (1) + research streams (6) + independent validation (6) + adversarial refute (13 of 32 ran) — **28 agents completed, ~2.08M tokens.** The refute tail, 3-persona deliberation, and completeness critic hit an **account session limit** (resets 14:00 America/New_York) and were completed in the **single-agent lane** per prompt §2/§3 (see Appendix D).
- **Personas (single-agent, argued honestly):** (1) *rigor-first reproductive epidemiologist* — trusts only strong T1/T2, hunts magnitude inflation; (2) *pragmatic femtech product scientist* — optimises reach + sparse-data graceful degradation; (3) *clinical-safety + digital-rights skeptic* — hunts false-positive harm, contraception misuse, anxiety, privacy.
- **Convergence:** persona 1 stripped "high" from single-source magnitude claims → the 4 downgrades. Persona 2 elevated the no-hardware core (A1/A2/A3/A5/R5). Persona 3 attached the hard non-contraception line to every fertile output, softened `absolute-clearance` to referral-only, and elevated the masking gate + prospective-only as the core harm-reducers. **All three endorsed** the 28 high as safe, honest, non-diagnostic.
- **Preserved dissent:** Persona 2 notes biometric-fusion connections (B2–B6, F5), though HIGH for the science, have **low real-world reach** (most users won't log BBT/mucus/LH or wear a device) — they belong at Tier 2/3, never gating core function. Persona 3 notes the copper-IUD fertility window (E3) and the RHR "window closed" copy (B6) are the closest-to-the-contraception-line outputs and must carry the strongest inline caution.

## Appendix C — Provenance (consolidated primary sources)

**Prediction/population:** Li & Urteaga JAMIA 2022 (PMC8714275) + arXiv:2102.12439; Kawamori Stat Med 2019 (PMID 30666668); arXiv:1606.02536/1707.06452; Sci Rep 2021 (PMC8379295, RMSE 1.64); Bull/Natural Cycles npj Digit Med 2019 (PMC6710244, mean 29.3 d); Apple WHS npj Digit Med 2023 (PMC10226714, U-shaped SD); Urteaga MLHC 2021 (PMC8782440, calibration); Broad 2022 (PMC9047811). **Ovulation:** Wilcox BMJ 2000 (PMC27529); Ecochard BJOG 2001; Contraception 2002 (mucus peak); Direito Fertil Steril 2013 (PMID 22999798, LH); StatPearls NBK546686 (BBT); WHO three-over-six; Frank-Herrmann Hum Reprod 2007 (symptothermal); Zhu JMIR 2021 (PMC8238491, wrist temp); JMIR 2025 (PMC11829181, Oura — COI-flagged); npj Digit Med 2026 (PMC12886881, wearable meta); Goodale JMIR 2019 (PMC6495289, RHR); Shilaih Sci Rep 2017 (PMC5431053); Hum Reprod 2024 (PMC11532606, luteal<follicular variance). **Bleeding:** Higham BJOG 1990 (PMID 2400752); Ekroos Acta Obstet Gynecol Scand 2024 (PMC11266725, OR 3.56); Magnay review (PMC7011238); MacLean IJGO 2023; AJOG 2023 (S0002-9378(23)00024-8); FIGO/Munro 2018 (DOI 10.1002/ijgo.12666); ACOG CO 651 (PMID 26595586) + CO 785 (PMID 31441825); StatPearls AUB. **PMDD:** Eisenlohr-Moul C-PASS Am J Psychiatry 2017 (PMC5205545); Endicott DRSP 2006 (PMID 16172836); Epperson 2017 (PMC5291290); DSM-5-TR; Romans Gend Med 2012 (PMID 23036262); Front Glob Womens Health 2023 (PMC10711063); Front Psychiatry 2024 (PMC11338788). **Life-stage/contraception:** STRAW+10 Harlow 2012 (PMID 22344196, PMC3340903) + ReSTAGE + SWAN; 2023 Int PCOS Guideline (Teede); FSRH CHC 2019/2023 + IUC 2023; PMID 29172413; Contraception systematic review (S001078240900050X). **Context:** Edelman BMJ Med 2022 (PMC9665108) + Obstet Gynecol 2022 (PMC8936155); Wang AJOG 2022 (PMC9277995); Loucks JCEM 2003; Endocrine Society FHA 2017 (Gordon); PMC11397038; Baker Temperature 2020 (PMC7575238). *(Full per-connection citation lists live in the research artifact; identifiers above are verifiable against PubMed/PMC/DOI.)*

## Appendix D — Honesty note on method

This file is the product of a real multi-agent research run (`wf_81adb1fa-3ac`, 50 planned agents, 28 completed, ~2.08M subagent tokens, 312 tool calls). **The research + independent validation phases completed;** the adversarial-refute tail, the 3-persona deliberation, and the completeness critic were interrupted by an **account session rate-limit** (resets 14:00 ET). Per the prompt's own §2/§3 fallback ("Do not fail if agents are unavailable… perform the deliberation in writing yourself"), those phases were completed in the **single-agent lane** by the main author, grounded in the completed streams' outputs, their per-connection `disconfirmation` fields, and the independent validators' notes. Confidence grades therefore rest on: the independent validation pass (all 65), the 13 refute agents that did run, and the author's single-agent disconfirmation for the rest — **not** on the full parallel adversarial panel originally planned. Where a refute agent did downgrade a claim (the 4 noted), that adversarial result was honored. **Nothing here is graded HIGH without ≥2 independent evidence bodies and an explicit disconfirmation.** Citations are real and verifiable; none were fabricated (`CLAUDE.md` A.5). If a fully-independent adversarial re-run is wanted, resume `wf_81adb1fa-3ac` after the limit reset — cached agents replay, only the failed tail re-runs.

---

*Grade key — 🟢 HIGH (≥2 independent bodies, survived disconfirmation) · 🟡 MODERATE (real, caveated) · 🔴 LOW/weak-evidence. Tiers — [T1] peer-reviewed study/meta-analysis · [T2] clinical-society guideline/consensus. Every predictive/flagging connection renders as a range or non-diagnostic-with-why per `SCIENCE-FRAMEWORK.md` and the honesty rule; every fertile output carries the non-contraception line.*

