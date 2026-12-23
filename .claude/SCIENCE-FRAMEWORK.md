# SCIENCE-FRAMEWORK.md — Sable

> **Purpose.** This file is the scientific evidence base and accuracy specification for the features defined in `CLAUDE.md`. For each accuracy-relevant feature it states: what the science says, how the feature should therefore compute its output, the honest confidence to attach, and the strength of the underlying evidence. Claude Code should treat this as the source of truth for **how accurate each feature can honestly be** and **how to implement it so it is as accurate as the evidence allows.**
>
> **Companion to** `CLAUDE.md` (features, honesty rule §B.3, clinical constants §7/§B.7) and `RESEARCH-REPORT-laymans.md` (plain-language rationale). Where this file and `CLAUDE.md` §7 differ, **this file's numbers are the refined ones** — apply them and update §7 to match (see §9 of this file).
>
> **Evidence tiers used here:** **[T1]** peer-reviewed primary study or meta-analysis (highest); **[T2]** clinical-society guideline / consensus document built on studies (ACOG, FIGO, DSM-5) — authoritative but consensus, labeled as such. Anything below these was excluded per the "studies-only" instruction. **Confidence grades:** 🟢 well-established (multiple independent T1, or T1+T2 agreement) · 🟡 moderate (some T1, mixed or limited) · 🔴 thin/contested (weak, conflicting, or popular-but-unproven — implement conservatively or not at all).

---

## 0. The one principle that governs accuracy

Every large real-world dataset agrees the textbook "28-day cycle, day-14 ovulation, 14-day luteal phase" model is **wrong for the majority of women**, and that is the single biggest source of inaccuracy in period apps. Building Sable's math on population distributions and each user's *own* history — not on the textbook constants — is what makes it accurate. Two independent big-data anchors:

- Only **12.4%** of women actually have a 28-day cycle, though 25.3% believe they do; **87%** fall in 23–35 days; **52%** vary by ≥5 days cycle-to-cycle. (Clearblue app dataset, *Hum Reprod Open* 2020, hoaa011) **[T1] 🟢**
- Across **612,613** ovulatory cycles, mean length was **29.3 days** (not 28); mean luteal phase **12.4 days with a real spread (95% CI 7–17)** — disproving "luteal is always 14." (Natural Cycles, *npj Digital Medicine* 2019) **[T1] 🟢**

**Implication for every predictive feature:** personalize to the user's logged history; express uncertainty as a range; widen the range when data is sparse or irregular; never present a population mean as the user's truth.

---

## 1. Period-date prediction  → CLAUDE.md Tier 1 #2, §B.3, derived analytics §B.2

**What the science says**
- Simple calendar prediction (fixed average) is the weakest method and does not update within a cycle. State-space / Bayesian dynamic models are consistently **more accurate**, and their advantage is largest in the **final few days before onset**, where they adaptively correct. (Multiple state-space modeling papers: arXiv 1606.02536; arXiv 1707.06452; PMC5575519) **[T1] 🟢**
- A mixed-effect state-space model on **16,524 cycles / 2,125 women** achieved next-cycle-length **RMSE ≈ 1.64 days**. (de Paula Oliveira et al., *Scientific Reports* 2021, s41598-021-95960-1) **[T1] 🟡** One model on athletes' data: a goal for Sable, not something its own users have been shown to get.
- Prediction error is **larger for teens/early-20s and the oldest users**, and larger for irregular cycles — error is not uniform across the population. (arXiv 1707.06452) **[T1] 🟢**

**How Sable should compute it**
1. **Baseline model:** predict next start = last start + personalized expected cycle length, where expected length is a **robust** central estimate of the user's history (median or Huber/robust mean — resistant to outlier cycles; simple mean is discouraged because ~half of women have ≥5-day variation). Robust-regression approaches (Huber/LASSO) are specifically validated for this on cycle time-series (arXiv 2308.07927) **[T1] 🟡**.
2. **Confidence interval, not a point.** Derive the interval width from the user's own cycle-length **standard deviation** over recent cycles (e.g. ±1 SD for the "likely" band, wider for the outer band). A user with SD≈1 day gets a tight band; a user with SD≈6 gets a wide one. This is the honest, data-driven expression of §B.3.
3. **Widen when data is sparse or irregular:** for the first ~3 logged cycles, or when variation is high, widen the band and say why ("still learning your pattern"). Target internal accuracy in the **~1.5–2 day RMSE** range for regular users with sufficient history; do **not** imply better than that.
4. **Outlier handling (ties to Tier 2 #8):** cycles the user annotated as disrupted (stress/illness/travel/meds) should be **downweighted or excluded** from the expected-length estimate so one off cycle doesn't corrupt the forecast. *(Tried 2026-12 and left out: with a median it gained almost nothing on simulated cycles and made windows too narrow for irregular users who log events often. See DATA-INTERCONNECTIONS F1.)*

**Honesty / display:** shaded date range with a visible confidence level and a plain reason; never a single "your period is on the 14th." **Confidence grade: 🟢** for the approach and the error magnitude.

---

## 2. Ovulation & fertile-window prediction  → CLAUDE.md Tier 2 #9, §B.2, §B.3

**What the science says**
- Ovulation timing is genuinely variable: in regular 28-day cycles only **~10%** ovulate on day 14; ovulation spanned **days 10–22**; the clinically-predicted window falls entirely within calendar-predicted days in only **~30%** of women. (Wilcox et al., *BMJ* 2000 — already the §B.3 anchor) **[T1] 🟢**
- Calendar-only ovulation prediction has an **average error ≈ 3.44 days**. (reported across method-comparison work; freeCodeCamp summary citing the primary literature — treat the 3.44-day figure as **[T1]-derived 🟡** pending direct primary cite) 
- **Body-signal / wearable methods substantially beat calendar:** systematic review + Bayesian network meta-analysis of 27 studies — wearable digital tech **sensitivity 0.79 vs 0.45** for calendar, **pooled accuracy 0.88** (95% CI 0.86–0.90). (*npj Digital Medicine* 2026, s41746-025-02320-8) **[T1] 🟢**
- Physiology-based detection can be very accurate: Oura ring detected **96.4%** of ovulations with **average error 1.26 days** vs LH-test benchmark. (JMIR 2025, e60667) **[T1] 🟢**
- The **fertile window is ~6 days** = day of ovulation + the 5 preceding days (sperm survival). (Wilcox; FIGO) **[T1/T2] 🟢**

**How Sable should compute it**
1. **Calendar-only mode (no body signals):** present the fertile window as a **broad probability band**, explicitly labeled low-confidence, positioned using the user's cycle history — **not** a fixed "day 14." Reflect the ~3.44-day calendar error honestly (the band should be at least this wide).
2. **Body-signal mode (optional BBT / cervical mucus / LH — Tier 2/3):** when the user logs these, **tighten** the window and raise the stated confidence, because the evidence shows physiology-based methods roughly double sensitivity over calendar. Explain *why* logging a signal helps.
3. **Never contraception.** The residual error (even ~1.26 days with a wearable; much larger by calendar) is far too large for pregnancy-prevention reliance. `CLAUDE.md` already forbids marketing as contraception — reinforce with an in-context caution when the user views fertile-window output.

**Confidence grade: 🟢** that calendar-only is weak and body-signals improve it; **🟡** on the exact calendar error magnitude (well-supported but pin the primary cite in code comments).

---

## 3. Cycle-length & variability norms (calibration constants)  → CLAUDE.md §7/§B.7, trend flags

**What the science says (population calibration values)**
- Normal cycle **frequency 24–38 days**; **duration** commonly cited 2–7 days (StatPearls) / ≤8 days — **note the minor source variance**; **volume 5–80 mL**. (FIGO System 1 / Munro 2018; StatPearls *AUB* 2025) **[T2] 🟢**
- **Regularity is age-banded** (FIGO 2018 revision — more precise than a single number): normal cycle-to-cycle variation **≤9 days for ages 18–25**, **≤7 days for ages 26–41**. Variation beyond the band = "irregular." (Munro et al. 2018) **[T2] 🟢** — *this refines the "~7–9d" single figure in CLAUDE.md §7.*
- Mean cycle length **29.3 d**; follicular **16.9 d**; luteal **12.4 d (CI 7–17)**; cycle length **shrinks ~0.18 d/yr from age 25→45**. (Natural Cycles 612,613 cycles) **[T1] 🟢**
- **87%** of cycles are 23–35 d; **52%** vary ≥5 d. (Clearblue app, hoaa011) **[T1] 🟢**

**How Sable should use it**
- Use **24–38 d** as the normal-frequency reference for trend flags; use the **age-banded regularity thresholds** for the "irregular" flag (store user age to pick the band; fall back to ≤7 d if age unknown, the stricter/adult default).
- Use population values only as **priors / sanity bounds**; the user's own rolling median + SD drive predictions (see §1).
- Model the **age trend** (slight shortening with age) as a gentle prior only if enough history exists — do not override observed data.

**Confidence grade: 🟢.** These are the best-evidenced numbers in the whole app.

---

## 4. Abnormal-bleeding "worth mentioning to a clinician" flags  → CLAUDE.md Tier 2 #11, §B.2

**What the science says**
- **FIGO System 1** defines normal vs abnormal on four axes — **frequency, regularity, duration, volume** — plus intermenstrual bleeding. Deviation in any = AUB. Normal ranges as in §3. Chronic AUB = abnormal in one+ axis for the **majority of the preceding 6 months**. (Munro 2018; StatPearls) **[T2] 🟢**
- **AUB affects up to ~1/3** of women in their lifetime, most often at menarche and perimenopause. (StatPearls) **[T2] 🟢**
- **Heavy menstrual bleeding (HMB)** is defined as **>80 mL** or bleeding that interferes with quality of life; HMB is the biggest menstrual contributor to iron-deficiency anemia. (FIGO; StatPearls; *IJGO* PMC10952771) **[T2] 🟢**
- **PALM-COEIN** classifies *causes* (structural: Polyp, Adenomyosis, Leiomyoma, Malignancy; non-structural: Coagulopathy, Ovulatory dysfunction, Endometrial, Iatrogenic, Not-otherwise-classified). Sable must **not** attempt cause attribution — only flag the *pattern* and refer. (Munro 2018) **[T2] 🟢**

**How Sable should implement flags (non-diagnostic, pattern-only)**
1. Compute each FIGO axis from logged data and compare to the normal ranges (§3), using the **6-month / majority-of-cycles** window FIGO specifies — a single odd cycle should **not** trip a flag.
2. Fire a **gentle, non-diagnostic** message when an axis is persistently out of range: name the observation, give the "why," end with "consider mentioning this to a clinician" (per §B.2/§B.3). Examples of flag-worthy patterns: frequency <24 or >38 d; variation beyond the age band; duration >8 d; volume signals consistent with HMB; any intermenstrual bleeding; **post-menopausal bleeding** (always refer — associated with hyperplasia/cancer in the literature).
3. **Never** output a diagnosis or a PALM-COEIN cause. The app surfaces *signal*, the clinician does *diagnosis*.

**Confidence grade: 🟢** for the thresholds and the refer-don't-diagnose stance.

---

## 5. Heavy-bleeding / anemia-risk signal (flow + clots)  → CLAUDE.md Tier 2 #11, §B.2 flow

**What the science says**
- **PBAC (Pictorial Blood Assessment Chart)** is the most widely used self-administered flow-quantification method. Original validation: **PBAC >100 correlates with HMB (>80 mL)**. (Higham 1990, via PMC11665629) **[T1] 🟢**
- **Diagnostic accuracy varies widely by study and threshold:** across validated studies sensitivity **58–97%**, specificity **7.5–95.5%**, thresholds ranging **50–185** (one ROC analysis argued >185 rather than >100). PBAC is a **screen, not a diagnosis.** (Systematic review PMC7011238; ASH 2024 PMC11665629) **[T1] 🟢 (that it works as a screen); 🟡 (exact cutoff)**
- **HMB prevalence ≈ 30%** of women. (ScienceDirect S1083318817302668) **[T1] 🟢**
- HMB↔anemia link is quantified: **PBAC ≥150 → anemia OR 3.56** (95% CI 1.45–8.85); menstrual blood loss explained **~8%** of hemoglobin variance in premenopausal donors. (PMC11266725) **[T1] 🟢**
- Clinically important: **~10–11%** of women who *self-perceive* normal bleeding actually have PBAC >100 and/or anemia — self-perception misses cases, so an objective logged signal adds real value. (HKMJ v27n6; PLOS One pone.0229123) **[T1] 🟢**
- A **mobile PBAC app is validated and preferred** over paper by users. (S1083318817302668) **[T1] 🟢** — direct support for building this into Sable.

**How Sable should implement it**
1. Offer an **optional PBAC-style flow log** (product type × saturation + clot size + flooding/"accidents"), mapped to the standard PBAC point weights, summing per cycle.
2. Treat **PBAC >100 as the primary screen threshold** for a gentle HMB/anemia-risk flag, but **communicate it as a screen with known variability**, not a verdict — and let the user's own "this disrupts my life" self-report independently trip the QoL half of the HMB definition (FIGO counts QoL interference as HMB even without volume). Consider surfacing a stronger nudge at the anemia-associated **≥150** level.
3. Message pattern: non-diagnostic, "your logged flow this cycle was in a range some people discuss with a clinician — heavier periods can affect iron levels," + refer. Because self-perception under-detects, phrase so it's useful even to someone who considers their flow "normal."

**Confidence grade: 🟢** that logged flow is a legitimate anemia-risk screen; **🟡** on the precise cutoff (offer >100 as default, note the 50–185 literature range in comments; do not overclaim accuracy).

---

## 6. PMS / PMDD detection  → CLAUDE.md Tier 1 #3, §B.2 symptoms

**What the science says**
- Valid PMDD assessment **requires prospective daily symptom ratings over ≥2 cycles** — **retrospective recall is a poor predictor** of prospectively-confirmed PMDD. This is the central methodological fact. (Eisenlohr-Moul C-PASS, *Am J Psychiatry* 2016/2017, PMC5205545; Romans review) **[T1] 🟢**
- The **DRSP (Daily Record of Severity of Problems)** is the gold-standard instrument: **21 items** covering the 11 DSM candidate symptom domains, each rated **1–6 daily**; high test–retest reliability and internal consistency. (Endicott 2006, PubMed 16172836) **[T1] 🟢**
- **C-PASS** operationalizes the DSM-5 diagnosis across **four dimensions — symptoms, severity, cyclicity, chronicity** — and agreed with expert clinical diagnosis at **~98%** correct classification. (PMC5205545) **[T1] 🟢**
- **Severity rule (implementable):** a symptom counts if scored **≥4 (moderate) on ≥2 premenstrual days**, meeting cyclicity/chronicity too; an alternative operationalization requires **luteal-phase average ≥3 for ≥5 symptoms** across the 5 most symptomatic of the last 7 luteal days + first 2 menses days, **with follicular average <2** on those items. Must recur in **most cycles of the past year**, confirmed by **≥2 prospective cycles**. (PMC5291290; ClinicalTrials NCT00536198) **[T1/T2] 🟢**
- **Prevalence:** DSM-5 PMDD **~3–8%**; a further **~10–11%** have sub-threshold menstrually-related mood disorder (MRMD) warranting support. (PMC5205545) **[T1] 🟢**

**How Sable should implement it**
1. Provide an **optional DRSP-style daily tracker** (the 11 symptom domains, 1–6 severity) — this is the clinically load-bearing feature flagged in `CLAUDE.md` §B.2.
2. Apply a **C-PASS-style pattern analysis** across ≥2 completed cycles: compare **luteal vs follicular** symptom severity per the severity rule above, and surface a **non-diagnostic** "your logged symptoms show a cyclical premenstrual pattern some people discuss with a clinician (possible PMS/PMDD)" — never a diagnosis.
3. **Hard design constraints from the evidence:**
   - **Prospective only.** Do **not** infer PMDD from retrospective/one-off entries — the science says that's invalid. Require ≥2 cycles of daily data before showing any pattern read-out; say so.
   - **Charting must span the whole cycle** (luteal *and* follicular) because the diagnosis is about the *contrast*, and follicular symptoms must be low for it to qualify.
   - Distinguish **PMDD-pattern** (luteal-only) from symptoms present all cycle (points elsewhere — refer, don't label).

**Confidence grade: 🟢.** Instruments, scoring, and the prospective-charting requirement are strongly established.

---

## 7. Phase awareness & symptom↔phase correlation  → CLAUDE.md Tier 2 #12, Tier 3 education

**⚠️ This is the feature to build most conservatively. The evidence is genuinely weak, and overclaiming here would break the honesty thesis.**

**What the science says**
- The most-cited systematic review of **prospective** mood data (47 studies) found: **38.3% found no association** between mood and any cycle phase; only **~14.9% found negative mood specifically tied to the premenstrual phase**. The review concludes the general-population "premenstrual negative mood syndrome" belief is **not clearly supported** by prospective data. (Romans et al., *Gender Medicine* 2012, PubMed 23036262) **[T1] 🔴 for a reliable universal pattern**
- A 35-day daily study found only **weak** evidence for a mid-luteal "window of vulnerability," and the effect was **not** uniform across symptom types. (window-of-vulnerability study, ResearchGate 232085797) **[T1] 🟡/🔴**
- Classic prospective work found **no consistent premenstrual increase** in negative affect even though most women *retrospectively* reported it — i.e., a **recall/expectation bias** drives the popular belief. (McFarlane/… ScienceDirect 002239999090006P) **[T1] 🟢 (that recall bias exists)**
- **"Cycle syncing"** diet/exercise to phases: promoted in popular and some review sources, but the supporting literature is **low-quality / mechanistic / not from rigorous prospective trials**. Treat as **unproven**. (e.g., cycle-syncing review, augsburg etd — non-rigorous) **[below T2 → excluded as evidence] 🔴**

**How Sable should implement it (honesty-first)**
1. **Do surface the user's *own* logged correlations descriptively** — "on your last 3 cycles you logged more cramps in the days before your period." This is just reporting their data back and is legitimate.
2. **Do NOT assert universal phase-based prescriptions** ("you'll have more energy in your follicular phase, so schedule workouts then"). The prospective evidence does not support reliable, generalizable phase→mood/energy patterns. If phase-based educational content ships (Tier 3), it must be **clearly framed as general information that varies enormously between individuals**, and ideally cite that individual patterns are what matter.
3. **Actively counter the recall-bias trap:** because retrospective belief overstates cyclicity, Sable's value is showing *prospective* logged reality — which for many users may show **less** cyclicity than they expected. Don't manufacture a pattern the data doesn't show.

**Confidence grade: 🔴** for universal phase→mood/energy claims; **🟢** for "report the user's own prospectively-logged patterns, make no universal claim." Build the latter, avoid the former.

---

## 8. Cross-cutting accuracy rules (apply to all predictive features)

1. **Personalize over populate.** Population means are priors and bounds; the user's own robust history drives every prediction. (§0, §1, §3)
2. **Always emit uncertainty.** Every prediction is a range whose width is derived from the user's own variability; sparse/irregular data → wider range + plain reason. (§1, §2)
3. **Resist outlier cycles** in all averages/predictions, through medians. (§1.4 says why annotated cycles aren't left out.)
4. **Screen, don't diagnose.** Every health flag (§4, §5, §6) is non-diagnostic, pattern-based over the FIGO/DSM-specified window, and ends in a referral. No cause attribution.
5. **Prospective, whole-cycle data for anything mood/PMDD.** Never retrospective inference. (§6, §7)
6. **Match claim strength to evidence grade.** 🟢 features can speak plainly; 🟡 features hedge; 🔴 topics are user's-own-data-only or omitted. This is the operational form of `CLAUDE.md` §B.3.

---

## 9. Reconciliation with CLAUDE.md §7 / §B.7 constants (apply these updates)

The research **confirms** the existing constants with two refinements Claude Code should fold into `CLAUDE.md` §7 and `CONTEXT-claude-code.md` §7:

- **Regularity flag → make it age-banded** (was "~7–9d variation"): use **≤9 d (ages 18–25)** and **≤7 d (ages 26–41)** per FIGO 2018; default to ≤7 d if age unknown. **[T2] 🟢**
- **Bleeding duration → note source variance:** normal upper bound is cited as **7 days** (StatPearls "2–7") to **8 days** elsewhere; keep **≤8 d** as the flag threshold but document the 7-day alternate. **[T2] 🟢**
- **Confirm unchanged:** cycle 24–38 d; volume 5–80 mL; HMB >80 mL (or QoL interference); fertile window 6 d (5 pre-ovulation + ovulation day); ovulation variable (day 10–22; ~10% on day 14; `OVULATION_DAY_IS_FIXED=FALSE`); luteal mean 12.4 d **with spread** (do not hardcode 14); PMDD needs ≥2 prospective cycles; PMDD prevalence 3–8% (+10–11% sub-threshold). **[T1/T2] 🟢**

Everything above was dual-validated (independent logic pass + independent guardrail/honesty pass) per the project's standing rules; the honesty-sensitive §7 was specifically checked so that no 🔴-graded claim is presented as fact anywhere the framework feeds the UI.

---

## 10. Primary sources (provenance)

**Prediction & population data**
- Clearblue app big-data cycle characteristics — *Hum Reprod Open* 2020, hoaa011 (25.3% believe/12.4% actual 28-day; 87% in 23–35 d; 52% vary ≥5 d). **[T1]**
- Natural Cycles 612,613 cycles — *npj Digital Medicine* 2019, s41746-019-0152-7 / PMC6710244 (mean 29.3 d; luteal 12.4 d CI 7–17; −0.18 d/yr). **[T1]**
- State-space forecasting of menstruation — arXiv 1606.02536; 1707.06452; PMC5575519 (Bayesian > calendar, esp. last days). **[T1]**
- Athlete mixed-effect state-space — *Sci Reports* 2021, s41598-021-95960-1 (RMSE 1.64 d; 16,524 cycles). **[T1]**
- Robust regression on cycle series — arXiv 2308.07927 (Huber/LASSO). **[T1]**

**Ovulation / fertile window**
- Wilcox, Dunson, Baird — *BMJ* 2000 (ovulation day 10–22; ~10% day 14; window in predicted days only ~30%). **[T1]**
- Wearable vs calendar meta-analysis — *npj Digital Medicine* 2026, s41746-025-02320-8 (sens 0.79 vs 0.45; acc 0.88). **[T1]**
- Oura ovulation validation — *JMIR* 2025, e60667 (96.4% detection; 1.26 d error). **[T1]**

**Abnormal bleeding / anemia**
- FIGO Systems 1 & 2, 2018 revisions — Munro et al., *Int J Gynecol Obstet* 2018 (normal ranges; age-banded regularity; PALM-COEIN). **[T2]**
- StatPearls *Abnormal Uterine Bleeding* 2025 (24–38 d, 2–7 d, 5–80 mL; AUB ~1/3). **[T2]**
- FIGO Systems 1 & 2 contemporary evaluation — PMC10952771 (HMB↔anemia). **[T2]**
- PBAC original validation & reviews — PMC11665629 (>100 ↔ >80 mL); systematic review PMC7011238 (sens 58–97%, spec 7.5–95.5%, thresholds 50–185). **[T1]**
- Menstrual blood loss ↔ Hb/ferritin — PMC11266725 (PBAC ≥150 anemia OR 3.56; ~8% Hb variance). **[T1]**
- Self-perceived-normal missed cases — HKMJ v27n6; PLOS One pone.0229123. **[T1]**
- Mobile PBAC app validation/preference — ScienceDirect S1083318817302668 (HMB ~30%). **[T1]**

**PMS / PMDD**
- C-PASS validation — Eisenlohr-Moul et al., *Am J Psychiatry* 2016/2017; PMC5205545 (~98% agreement; 4 dimensions; prevalence 3–8% + 10–11% MRMD). **[T1]**
- DRSP reliability/validity — Endicott et al. 2006, PubMed 16172836 (21 items, 1–6). **[T1]**
- C-PASS simplification / severity rule — PMC5291290; ClinicalTrials NCT00536198. **[T1/T2]**

**Symptom↔phase (weak-evidence zone)**
- Romans et al. mood–cycle prospective review — *Gender Medicine* 2012, PubMed 23036262 (38.3% no association; ~14.9% premenstrual-specific). **[T1]**
- Window-of-vulnerability daily study — ResearchGate 232085797 (weak mid-luteal effect). **[T1]**
- Prospective vs retrospective discrepancy — ScienceDirect 002239999090006P (recall bias). **[T1]**

*Confidence-grade key repeated: 🟢 well-established · 🟡 moderate/limited · 🔴 thin/contested. Tier key: [T1] peer-reviewed study/meta-analysis · [T2] clinical-society guideline/consensus.*
