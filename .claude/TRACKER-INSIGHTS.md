# TRACKER-INSIGHTS.md — Deeper insights from the daily-tracker data (Task 8 determination)

> **What this is.** A determination of whether — and how — the *additional* daily-tracker data in the
> three tracker groups ("How you're feeling" / STATUS, "Activity", "Movement") can be turned into
> **deeper, honest health & menstruation insights** for the user. It is grounded in `SCIENCE-FRAMEWORK.md`
> (accuracy spec) and `DATA-INTERCONNECTIONS.md` (data-fusion spec), extended with primary-source web
> research, and it reuses those files' evidence grades: **🟢 well-established · 🟡 moderate · 🔴 thin/contested**;
> tiers **[T1]** peer-reviewed primary/meta-analysis · **[T2]** clinical-society guideline.
>
> **This is an analysis/roadmap, not a source-of-truth spec and not an implementation.** It does not modify
> `SCIENCE-FRAMEWORK.md` / `DATA-INTERCONNECTIONS.md`; §7 lists the recommended edits to those files for
> **human approval** before they are folded in. Every insight here inherits the honesty rule (§B.3): the app
> **never diagnoses**, predictions are **ranges + confidence**, weak-evidence topics are **report-only**, and
> every flag ends in *"consider mentioning this to a clinician."*

## 0. Bottom line

**Yes — there is substantial, honest insight value in this data, and much of it is already anticipated by the
specs.** The determination:

- The **STATUS** group (mood + symptoms) is already the clinically load-bearing input for the single
  highest-value insight in the whole app — the **prospective PMS/PMDD-type read-out** (🟢 [T1], C-PASS) — and
  its honest **null result** ("no clear pattern"). These should ship first.
- The biggest **net-new, well-evidenced** opportunities the specs don't yet capture are: **menstrual-migraine
  perimenstrual clustering** (🟢), a **migraine-with-aura × combined-contraception safety nudge** (🟢, needs one
  schema field), a **cyclical digestion/GI + Bristol pattern** (🟢/🟡), a **pregnancy-positive prediction-pause**
  routing rule (🟢 design, high safety value), and **dual-hormone LH "High vs Peak"** window handling (🟢).
- The **`ACTIVITY_EVENT` daily tracker is the missing data substrate** the fusion spec repeatedly marks
  "⚠ NOT IN SCHEMA" (the daily-tag half of `cycle_tags` behind outlier-downweighting R5/F1 and the biometric
  data-quality gate F5). **Several currently-unwireable fusion connections become buildable with no new schema.**
  *(Two caveats: F2 is the **weight-change** pathway — its input is the separate weight feature, subject to that
  surface's eating-disorder-safety guardrails, NOT the activity tags; and DI's free-text `cycle_note` is still
  genuinely not in schema — the "want to note why?" prompt in A9 needs a small note table.)*
- The **Movement** group's honest use is **conservative and safety-first**: training-load *context* on a
  persistent low-frequency/absent-cycle flag (RED-S/FHA-adjacent), never a "train with your cycle" prescription
  (🔴, trivial effect — McNulty 2020).
- A firm **DO-NOT list**: universal "cycle-syncing" phase→mood/energy/performance claims, libido as an
  ovulation/"safe-day" detector, and discharge → yeast/BV/STI *diagnosis*. These are the exact
  impressive-but-dishonest features the brand thesis forbids.

Nothing here needs a network call, an account, or (except the biometric data-quality gate) Health Connect —
it is all on-device logic over data Sable already collects.

## 1. Master table

Verdict key: **READY** = buildable with the current data model (sequence into the Insights/prediction phases);
**LATER** = needs the fertility/prediction engine, careful copy, or a small schema add; **DO-NOT** = too weak
or unsafe to assert. Compound verdicts combine these: **READY→LATER** = data present but gated behind an engine that
doesn't exist yet; **(gated)/(conservative)/(with BBT)/(as driver)** are the qualifier in parentheses.
*(Row IDs S#/A#/M# are local to THIS document. The `A#` here are Activity-group insights and are unrelated to
DATA-INTERCONNECTIONS.md's own A1–A6 prediction-engine IDs — don't conflate them.)*

| # | Insight | Data type(s) | Grade | In spec? | Verdict |
|---|---|---|---|---|---|
| S1 | Premenstrual **mood/symptom read-out** (PMS/PMDD-type tiers) | MOOD + SYMPTOM | 🟢 [T1] | Yes (SF §6; DI D1–D6) | **READY** |
| S2 | Honest **null** result ("no clear pattern") | MOOD/SYMPTOM | 🟢 [T1] | Yes (DI D5) | **READY** |
| S3 | Cyclic **physical** premenstrual pattern (dysmenorrhea framing) | SYMPTOM | 🟢 [T1/T2] | Yes (DI D3) | **READY** |
| S4 | **Menstrual-migraine** perimenstrual clustering | SYMPTOM (migraine/headache) | 🟢/🟡 [T2/T1] | **NEW** | LATER |
| S5 | **Migraine-with-aura × combined-contraception** safety nudge | SYMPTOM + contraception | 🟢 [T2/T1] | **NEW** (needs aura field) | LATER |
| S6 | **Cyclical digestion / GI + Bristol** pattern | DIGESTION + STOOL | 🟢/🟡 [T1] | **NEW** | LATER |
| S7 | **Cervical-mucus** fertile-window opener | DISCHARGE | 🟢/🟡 [T1/T2] | Yes (DI B3; SF §2) | LATER |
| S8 | Mucus/LH-confirmed ovulation → **tighter period** prediction | DISCHARGE / OVUL. TEST | 🟢 [T1] | Yes (DI B4/B5) | LATER |
| S9 | Hot flashes + cycle change → **perimenopause context** | SYMPTOM + age | 🟡 [T2] | Partial (DI E4) | LATER |
| S10 | Acne → **PCOS-pattern** / premenstrual-acne descriptive | SYMPTOM | 🟡 [T2/T1] | Yes / new-minor | LATER |
| S11 | Fatigue+dizziness + heavy flow → **anemia corroboration** | SYMPTOM | 🟡 [T1/T2] | Yes (DI §4C) | LATER |
| S12 | **Periovulatory libido** (descriptive of own logs) | SEX DRIVE | 🟡 [T1] | **NEW** | LATER |
| S13 | Abnormal-discharge **"worth mentioning"** (soft, non-classifier) | DISCHARGE | 🟡/🔴 | **NEW** | LATER (conservative) |
| S14 | **Intermenstrual-bleeding** context (mid-cycle spotting) | DISCHARGE_SPOTTING | 🟡/🔴 | Yes (SF §4; DI §5) | LATER (conservative) |
| A1 | LH-surge **fertile-window sharpening** (2-day band) | OVULATION TEST | 🟡 [T1/T2] | Yes (DI §4) | LATER |
| A2 | **High(estrogen) vs Peak(LH)** dual-hormone window | OVULATION TEST | 🟢 [T1/device] | **NEW** | LATER |
| A3 | LH → personal **luteal length → tighter period** (LUFS-caveat) | OVUL. TEST + period | 🟡 [T1] | Extends DI B4 | LATER |
| A4 | LH **limitation guard** (often-positive → less reliable) | OVULATION TEST | 🟢 [T2] | **NEW** | LATER |
| A5 | **Pregnancy-positive → pause predictions** (engine routing) | PREGNANCY TEST | 🟢 (design) | **NEW** (R4 analogue) | READY→LATER |
| A6 | Late period + negative test → **retest guidance** | PREGNANCY TEST | 🟢 [T2] | **NEW** | LATER |
| A7 | **Conception-awareness** note (unprotected sex in fertile window) | SEXUAL ACTIVITY | 🟢/🔴 | **NEW** | LATER (conception-gated) |
| A8 | Never-endorse **withdrawal**; non-judgmental STI-neutral logging | SEXUAL ACTIVITY | 🟢 [T1/T2] | **NEW** (copy rule) | **READY** |
| A9 | Life-events **outlier attribution + downweighting** (per-tag graded) | ACTIVITY_EVENT | 🟢 + per-tag | Yes (DI R5/F1/F2) | READY→LATER |
| A10 | Life-events **biometric data-quality gate** (BBT confounders) | ACTIVITY_EVENT | 🟢 [T2] | Yes (DI F5) | LATER (with BBT) |
| M1 | Training-load **context** on FIGO frequency/absence flag (RED-S/FHA-adjacent) | FITNESS + cycle | 🟢 mech / 🟡 attribution | Hook (DI §4) | READY (gated) |
| M2 | Movement as **outlier-downweighting** context | FITNESS | 🟡 | Yes (DI R5) | READY→LATER |
| M3 | Personal **activity↔symptom** correlation (descriptive) | FITNESS × symptom | 🟡 | NEW | LATER |
| — | Universal **"cycle-syncing"** phase→mood/energy/performance | any | 🔴 | Forbidden (SF §7; DI §5) | **DO-NOT** |
| — | **Libido as ovulation / "safe-day"** detector | SEX DRIVE | 🔴 | — | **DO-NOT** |
| — | Discharge → **yeast/BV/STI diagnosis** classifier | DISCHARGE | 🔴 | — | **DO-NOT** |
| — | Cycle-length claims from **alcohol/party/meditation/therapy/date-night** | ACTIVITY_EVENT | 🔴 | — | **DO-NOT (as driver)** |

---

## 2. "How you're feeling" (STATUS) — mood, symptoms, digestion, stool, discharge, sex drive

> **⚠ Substrate reconciliation (read first).** There are **two parallel mood/symptom systems** in the schema:
> 1. **`symptom_logs` + `symptom_definitions`** (Tier-1 #3, customizable, **with a `severity` Int** 1–4 / DRSP 1–6)
>    — its own doc-comment says *"this table is the substrate for [PMS/PMDD] analysis."* This is the **severity-based
>    C-PASS/PMDD engine's input**, and DI §1 names it (not the tracker enums) as the PMS/PMDD substrate.
> 2. **`tracker_logs` `MOOD`/`SYMPTOM`** (Tasks 2–4 quick-select) — **presence-only, no severity** (`TrackerLogEntity`
>    is `(date, category_code, option_code)`; adding options is "code-only, never a schema change").
>
> **Consequence for this determination:** the severity-graded read-outs below (**S1, S2, S3**) run off
> **`symptom_logs`**, *not* the tracker quick-tags — they are READY because that severity system exists, not because
> the tracker data carries severity. The **tracker `MOOD`/`SYMPTOM` presence** tags can *corroborate* (a "was it
> logged that day" signal) but cannot drive the severity tiers. **Presence-only** insights that genuinely run off the
> tracker data are **S4 (migraine timing)** and **S6 (digestion/stool)** — and DIGESTION/STOOL/DISCHARGE/SEX_DRIVE
> exist **only** in `tracker_logs`, so those are pure tracker-data wins. A team decision is needed on whether/how the
> two systems merge or stay separate (see §7).

### S1 · Premenstrual mood/symptom read-out (the flagship) — 🟢 [T1] — READY
- **User sees (Insights):** a non-diagnostic, tiered card, e.g. *"In your logs, irritability tended to be higher
  in the days before your period, across 3 of your last 4 cycles. This describes your logs, not a diagnosis —
  consider mentioning it to a clinician."* Tiered "emerging → consistent".
- **Inputs / fusion:** **`symptom_logs` severity** (mood + physical, from the `symptom_definitions` catalog — *not*
  the tracker MOOD/SYMPTOM presence tags, which have no severity) + the **observed** `period_start` anchor (luteal
  −7..−1 vs follicular +4..+10 frames); `contraception_type` gates it. Tracker MOOD/SYMPTOM presence may corroborate.
- **Compute / gating:** the C-PASS per-symptom booleans (relative elevation, absolute severity, follicular
  clearance, ≥2-day duration) with the ≥5-symptoms-incl-≥1-mood gate; frames anchored **only off observed
  periods, never predicted onset**; ≥3/7 days logged per window, ≥2 valid frames before any person-level
  statement (lags one cycle by construction).
- **Evidence:** 🟢 **[T1]** Eisenlohr-Moul, C-PASS, *Am J Psychiatry* 2017 (PMC5205545, ~98% agreement with expert
  diagnosis); Endicott DRSP 2006 (PMID 16172836); **[T2]** DSM-5-TR.
- **In spec:** yes — SCIENCE-FRAMEWORK §6; DATA-INTERCONNECTIONS D1–D6.
- **Honesty/UX:** prospective-only (a user's self-label is context, never an input); never states "PMDD";
  separate PMDD-type (luteal-only) from all-cycle symptoms; **rescale** C-PASS's DRSP 1–6 thresholds to Sable's
  1–4 severity first (see §7). Only DSM-5 **core-affective/physical** symptoms feed the tiers — **positive** moods
  (happy/calm/energetic/confident/loving) are explicitly *not* scored (they support the null read-out, not a claim).

### S2 · Honest null — 🟢 [T1] — READY
- **User sees:** an equal-prominence card: *"Your logs so far don't show a clear premenstrual pattern — that's
  common and completely normal."*
- **Evidence:** 🟢 **[T1]** Romans et al., *Gender Medicine* 2012 (PMID 23036262): ~38% of prospective studies
  found no mood↔phase association; recall bias inflates the belief.
- **Honesty/UX:** this is a **feature, not an empty state** — it actively counters the recall-bias trap; render it
  first-class, not greyed out. (DI D5.)

### S3 · Cyclic physical premenstrual pattern — 🟢 — READY
Same C-PASS frame engine as S1; the **all-physical** branch (cramps/bloating/breast-tenderness cluster premenstrually
with no core-affective mood) is framed as a physical/dysmenorrhea pattern, not routed to the mood read-out. DSM-5-TR
treats physical symptoms as a distinct entity. (DI D3.)

### S4 · Menstrual migraine — 🟢 [T2/T1] — NEW — LATER
- **User sees:** *"Your migraines have clustered in the days just before and at the start of your last few periods.
  Headaches that reliably track the menstrual window are a recognized pattern (menstrual migraine). It's worth
  mentioning to a clinician — some treatments are timed to this window."*
- **Compute:** over ≥2–3 completed cycles, test whether migraine/headache days fall in the ICHD-3 perimenstrual
  window **day −2 to +3** in **≥2 of 3 cycles** (mirrors ICHD-3's own operational rule); descriptive proportion,
  never a diagnosis. Reuses the S1 prospective-frame machinery.
- **Evidence:** 🟢 (the perimenstrual-migraine **phenomenon**) / 🟡 (**individual attribution** over just 2–3 cycles)
  **[T2]** ICHD-3 menstrual-migraine criteria; **[T1]** Verhagen et al., *Cephalalgia* 2022 (PMC9535967); mechanism =
  perimenstrual estrogen withdrawal. ICHD-3 itself requires prospective diary documentation over ≥3 cycles — exactly
  what Sable logs. This is a **presence-based** insight, so it runs off the tracker `SYMPTOM_MIGRAINE/HEADACHE` tags
  (severity not required).
- **Why NEW/valuable:** migraine is a tracked option with **no consumer today**; well-evidenced; near-zero
  incremental cost once S1's engine exists.

### S5 · Migraine-with-aura × combined-hormonal-contraception safety nudge — 🟢 [T2/T1] — NEW (needs a field) — LATER
- **User sees (fires once, dismissible):** *"Migraine with aura together with an estrogen-containing method is
  something clinicians usually review — worth a conversation at your next visit."*
- **Evidence:** 🟢 **[T2]** ACOG/WHO MEC classify migraine-with-aura as category 4 (unacceptable risk) for combined
  hormonal contraception; **[T1]** ~6× ischemic-stroke risk for aura-migraine + CHC (AJOG 2016). *(Contraindication
  data derive from higher-dose historical formulations → frame as "worth reviewing," never "stop your pill.")*
- **Gap:** there is **no "aura" data point** today (`SYMPTOM_MIGRAINE` can't distinguish aura). Needs one optional
  additive nullable field (§7) + a `contraception_type` consumer. Highest clinical value of any single-field add.
- **Honesty/UX:** edges toward advice — *"worth discussing,"* never *"stop."* Not repeated nagging.
- **⚠ Requires explicit human + clinical/legal sign-off before build.** This is the one item that crosses from
  data-reflection toward clinical safety guidance; copy must never imply present/personal risk or a medication
  change (the MEC contraindication is population-level, derived from higher-dose historical formulations — pin the
  exact primary cite). Highest-value safety feature, but do not ship without review.

### S6 · Cyclical digestion / GI + Bristol pattern — 🟢/🟡 [T1] — NEW — LATER
- **User sees:** *"Your digestion tends to change around your period — you've logged looser stools and more bloating
  in the days just before and during your last few periods. This is common and linked to the same natural chemicals
  (prostaglandins) that drive period cramps."* Optional Bristol-type mini-trend.
- **Evidence:** 🟢 (that a perimenstrual GI shift exists) / 🟡 (individual magnitude). **[T1]** Bernstein et al.,
  *BMC Women's Health* 2014 (PMC3901893): bloating 62% pre / 51% during, diarrhea 24%/28%, constipation 15%/10% in
  156 healthy women; prostaglandin mechanism. *(Retrospective cross-sectional → lead with the user's own prospective
  logs; use population figures only as educational context.)*
- **Why NEW:** DIGESTION and STOOL have **zero** spec connections today — the cleanest net-new STATUS insight, low
  evidence-risk if kept descriptive. Bristol is a validated scale, so a stool-type trend is legitimate to chart.
- **Honesty/UX:** descriptive + educational only; persistent/severe/**blood-in-stool** → standard clinician nudge,
  never reassurance; never "your period causes IBS."

### S7 / S8 · Cervical mucus (discharge) → fertile window & tighter period — 🟢/🟡 — LATER (opt-in fertility)
Egg-white/watery discharge is a **prospective opener** of the fertile window (TwoDay/Billings), fusing with the
calendar and, if logged, BBT/LH; disagreement **widens** the band (never averages). Mucus/LH/BBT-confirmed ovulation
then yields the user's **own luteal length**, tightening the *next-period* prediction (the DI B4 payoff — never
hardcode a 14-day luteal). Evidence: **[T1]** Ecochard *BJOG* 2001; Arévalo *Fertil Steril* 2004 (TwoDay, PMID
15482764); Wilcox *BMJ* 2000; luteal-vs-follicular variance (Hum Reprod 2024, PMC11532606). **Hard rule:** the
non-contraception caution on every fertile output (already enforced on the cycle graphic). In spec: DI B3–B5, SF §2.

### S9–S13 (LATER, mostly 🟡)
- **S9 Perimenopause context** — hot flashes + a persistent ≥7-day consecutive-cycle swing in a peri-age user *off*
  hormonal methods → warm life-stage *context*, never "you are perimenopausal." 🟡 **[T2]** STRAW+10 (PMC3340903);
  SWAN. Gated by contraception masking (DI E6). Partial in DI E4.
- **S10 Acne** — persistent oligomenorrhea + acne → PCOS **screening pattern** (🟡 **[T2]** Rotterdam / 2023 Int PCOS
  Guideline; DI has `pcos-oligomenorrhea-plus-androgen-symptom-pattern`); premenstrual-acne flare is a minor
  descriptive add (🟡 **[T1]**). Never measures androgens → pattern-only.
- **S11 Anemia corroboration** — perimenstrual fatigue (+dizziness) raises the *salience* of the HMB iron nudge;
  **fatigue alone never triggers anything.** 🟡 (DI §4C). Rides on the HMB screen.
- **S12 Periovulatory libido** — descriptive of the user's own logs only ("many, not all"), **contraception-gated**
  (effect abolished on hormonal methods). 🟡 **[T1]** Roney & Simmons 2013; Arslan et al. (preregistered, n=872).
  Never a fertility/ovulation predictor. NEW.
- **S13 Abnormal-discharge** — clumpy/"unusual" logged persistently → a soft, optional *"worth mentioning to a
  clinician."* 🟡/🔴 — **no validated app screen exists**; build as passive availability, **never an automated
  yeast/BV classifier** (high false-positive/anxiety risk). Sensitive territory.
- **S14 Intermenstrual-bleeding (mid-cycle spotting)** — persistent `DISCHARGE_SPOTTING` **outside** the period →
  non-diagnostic *"bleeding between periods is worth mentioning to a clinician"* context. IMB is a flag-worthy FIGO
  pattern (SF §4; DI §5 `imb-times-ovulation-window-context`). **Honesty caveat:** light **peri-ovulatory** spotting
  is often benign, so the copy must not alarm — but timing must **never suppress** a persistent-IMB nudge. Note:
  spotting is *also* representable via the flow log (`FlowIntensity`); decide one authoritative capture to avoid
  double-counting. 🟡/🔴 — LATER (conservative).

---

## 3. "Activity" — ovulation (LH) test, pregnancy test, sexual activity, life events

### A1–A4 · Ovulation (LH) test
- **A1 Fertile-window sharpening (🟡 [T1/T2], LATER):** a positive/peak LH → *"ovulation is likely in the next
  ~1–2 days — your most fertile time is now (this is an estimate, not reliable for preventing pregnancy),"* placing a
  **2-day band, never an hour** (Direito *Fertil Steril* 2013: surge begins ~36 h before, peaks ~12 h before
  ovulation, individually variable). Prospective-only — never render "ovulation confirmed" from LH alone. **The
  inline non-contraception caution is mandatory on this and A2's forward-fertility copy** (DI §0.3). In DI §4.
- **A2 High(estrogen) vs Peak(LH) — 🟢 [T2], NEW, LATER:** the enum already carries both `OVULATION_HIGH` and
  `OVULATION_PEAK` — treat them as **distinct** signals (dual-hormone tests: E3G rise = window *opening*; LH surge =
  imminent ovulation), not synonyms. Low-hanging, directly mapped, currently collapsed to one meaning.
- **A3 LH → luteal length → tighter period (🟡 [T1], LATER):** extends DI B4 to LH-only users. **Caveat lowering to
  🟡:** an OPK *predicts* the surge, it does not *confirm* egg release (luteinized-unruptured-follicle) — so anchor
  on **LH + subsequent temp-rise concordance** and gate on ≥2–3 concordant cycles; never a fixed 14-day luteal.
- **A4 Limitation guard (🟢 [T2], NEW, LATER):** OPKs positive across many days → gentle *"ovulation tests can stay
  positive for other reasons; if yours often are, they may be less reliable for you — worth mentioning."* (PCOS /
  perimenopause cause frequent false positives.) Pattern + nudge, never a diagnosis.

### A5 · Pregnancy-positive → pause predictions — 🟢 (design) — NEW — READY→LATER (highest-value gap)
*(Data is present today; the low-cost part is a boolean state gate, but it needs new engine-routing that doesn't exist
yet and is itself recommendation §7.4 — so it is gated behind the prediction engine, like A9, not literally build-now.)*
- **User sees:** on `PREGNANCY_POSITIVE`, Sable **stops** "your period is late" countdowns and fertile output and
  shows: *"You logged a positive pregnancy test. Sable will pause cycle predictions. A clinician can confirm and
  guide next steps."* Optional pregnancy/pause mode.
- **Why:** an app that keeps predicting "you're late" over a logged positive is both wrong and distressing. This is
  the exact analogue of DI's **R4 contraception routing** — a state that branches the engine *before* cycle math
  runs. Low complexity, high honesty/safety value.
- **Honesty/safety:** never date the pregnancy, assess viability, or attempt ectopic detection — general "confirm
  with a clinician" copy. **NEW** — no pregnancy-state routing exists; recommend adding it (§7). Full pregnancy mode =
  Tier 3.

### A6 · Late period + negative test → retest guidance — 🟢 [T2] — NEW — LATER
Once past the personal prediction band with a logged negative/faint/inconclusive: *"A very early test can read
negative even when pregnant. If your period is still late in ~a week, consider retesting with first-morning urine —
and if it stays late, it's worth mentioning to a clinician."* Escalate to a clinician nudge on **repeated negatives
with an ongoing absent period** (candidate secondary amenorrhea — screen, don't diagnose). Reassurance-first; a
single late cycle is never a flag (SF §4 6-month/majority window). Evidence: **[T2]** Mayo/Cleveland Clinic (false
negatives > false positives; first-morning urine; retest after missed period).

### A7 / A8 · Sexual activity
- **A7 Conception-awareness (🟢/🔴, LATER, conception-gated):** for users **trying to conceive**, a neutral note that
  logged `SEX_UNPROTECTED` fell in the *estimated* (wide, ~±3.44-day) fertile window. **Must never read as
  contraception / a "safe day"** (hard rule) and **must not alarm** users not trying to conceive → gate behind a
  conception context, else lean DO-NOT.
- **A8 Withdrawal honesty + non-judgmental logging (🟢 [T1/T2], READY — copy rule):** log withdrawal/protected/
  unprotected/etc. neutrally; **never present withdrawal as reliable contraception** (typical-use failure ~18–22%;
  Trussell/Guttmacher, CDC). No STI risk-scoring (out of scope, alarmist). This is purely how the tracker's copy is
  written — cheap, principle-only.

### A9 · Life-events outlier attribution + downweighting — 🟢 + per-tag — READY→LATER
The core connection (attribute an unusual cycle to a logged factor; **down-weight**, never delete, that outlier cycle
in prediction) is already specified (CLAUDE.md Tier-2 #8; SF §1.4/§8.3; DI R5/F1). **The `ACTIVITY_EVENT` tracker is
the daily-tag `cycle_tags` substrate DI marks "⚠ NOT IN SCHEMA"** — so this is wireable with no new schema (the
free-text `cycle_note` for the "want to note why?" prompt still needs a small note table; F2 weight-change is out of
scope here — it reads the weight surface, not these tags). The **NEW**
contribution is the **per-tag evidence grade** (do not manufacture attributions for non-driver tags):

| Tag | Grade | Handling |
|---|---|---|
| Vaccination | 🟢 [T1] Edelman *BMJ Med* 2022 (+~0.71 d/dose, resolves next cycle) | single-cycle exclusion; re-baseline |
| Illness/fever | 🟡 [T1-extrapolated] | transient single-cycle exclusion |
| Stress | 🟡 [T1] (follicular delay / blunted LH surge; but reviews find stress↔*irregularity* not consistent length) | asymmetric **long-biased** downweight; attribute cautiously |
| Travel / shift work | 🟡 [T1] shift-work meta-analysis OR≈1.30 for irregularity | transient for a trip; partial re-baseline + regularity note if chronic |
| Poor sleep | 🟡 [T1] insomnia ~2.05× odds of new irregularity | moderate downweight/context |
| New medication | 🟡 [T2] | **structural breakpoint** — re-segment history, don't blend; exclude NSAID days from volume |
| Alcohol | 🔴 length / 🟢 biometric exclusion (BioCycle PMC4588737: hormone changes, no regularity effect) | weak length driver; legit BBT data-quality exclusion |
| Party / worked-late | 🔴 | proxies (≈alcohol+late night / ≈poor sleep+stress); annotation only |
| Meditation / therapy / date-night | 🔴 | "life-texture" annotations; available for opt-in own-data correlation; **never** "meditation regulates your cycle" |

Never silently delete a cycle (guard against discarding a genuine 60-day perimenopausal cycle — DI A1); always show
the raw value + a user override; an **untagged** outlier becomes a gentle "want to note why?" prompt.

### A10 · Life-events as the biometric data-quality gate — 🟢 [T2] — LATER (with BBT)
Temperature readings on days marked fever/illness/alcohol/travel/poor-sleep are **greyed and excluded** from
thermal-shift ovulation detection (standard fertility-awareness "mark and disregard" confounders; DI F5/R7). Again
sourced from `ACTIVITY_EVENT`, no new schema.

---

## 4. "Movement" — fitness / physical activity

**Data reality:** `FITNESS` (multi-select) logs *which* activity types, not duration/intensity/HR/energy. Sable can
honestly derive only **frequency** and a crude **intensity-mix proxy** (HIIT/running/strength/team-sport/swimming/
cycling = higher; walking/yoga/pilates = lower). It **cannot** compute energy availability (no intake) or true
training load. So every Movement insight keys on an **observed outcome** (cycle pattern, logged symptoms), with
fitness as **context**, never the trigger.

**Governing frame — the dose–response split:** *moderate/recreational* activity is **protective** (less PMS,
dysmenorrhea; doesn't impair cycles — PMID 1555899; PLOS One pone.0169728); only *high-volume + low-energy-
availability* disrupts the HPO axis (luteal defect, oligomenorrhea, FHA, RED-S). Sable's audience is overwhelmingly
recreational, so the disruption insight applies to a **minority** and must be conservative — **never pathologize
normal exercise.**

### M1 · Training-load context on the FIGO frequency/absence flag (RED-S/FHA-adjacent) — 🟢 mech / 🟡 attribution — READY (gated)
- **User sees:** when the existing FIGO **frequency/absence** machinery detects a *persistent* long/skipped pattern
  over the ~6-month window **and** the same months show frequent/high-intensity Movement, the standard clinician-
  nudge card gains a context sentence: *"…during a stretch when you logged a lot of higher-intensity activity. Heavy
  training — especially without eating enough to match it — can affect ovulation and periods. This isn't a diagnosis;
  it's worth mentioning to a clinician."*
- **Compute/gating:** trigger keys **only** on the cycle-pattern outcome over the FIGO 6-month/majority window (SF
  §4) — never on activity alone; fitness only *attaches* the context when a sustained high-load run overlaps.
  Suppressed under hormonal contraception (E6). **No energy-availability number** (the 30 kcal/kg cutoff is contested
  — PMC5820163 — and Sable lacks intake data anyway).
- **Evidence:** 🟢 mechanism/safety **[T2]** IOC 2023 REDs consensus (PMID 37752011), Endocrine Society FHA guideline
  2017; 🟡 Sable's *attribution* (sees activity presence, not load/intake).
- **In spec:** hook exists — DI §4 `exercise-training-load-tag-reds-adjacent-flag` (🟡) + sibling F2. The **`FITNESS`
  category supersedes the assumed single "exercise" tag** (richer, removes a ⚠ NOT-IN-SCHEMA dependency).
- **Honesty:** never name RED-S/FHA/"female athlete triad"; never reassure a persistent absence as "normal for active
  people" (amenorrhea → bone-loss risk); "*can* affect," not "*is* causing." **Highest-value Movement use.**

### M2 · Movement as outlier-downweighting context — 🟡 — READY→LATER
A cycle whose length is a statistical outlier **and** coincides with an atypical spike in the user's own Movement is
**down-weighted** (long-biased), distinguishing **transient** (one intense week → single-cycle downweight) from
**chronic** (sustained → hand to M1, don't keep discarding). Folds into the DI R5 outlier engine.

### M3 · Personal activity↔symptom correlation (descriptive) — 🟡 — LATER
Strictly personal readback ("in your logs, you tended to record cramps on fewer of the days you also logged
activity"), **null result equally prominent.** *Treatment* evidence that exercise reduces pain/PMS is strong
(**[T1]** Cochrane Armour 2019, PMID 31538328) **but** a severe confounder makes an *observational* read-out only 🟡:
**reverse causation** — symptoms suppress activity (**[T1]** PMID 38704099). So: **descriptive only**, association
language ("tended to"), never "exercise reduces *your* symptoms." A separate, clearly-labeled *general* educational
note is acceptable but never framed as a Sable-detected finding or a prescription.

### DO-NOT · "Train with your cycle" / phase-based performance — 🔴 — report-only at most
The popular "cycle-syncing your workouts" claim. **[T1]** McNulty et al., *Sports Medicine* 2020 (PMID 32661839):
phase effect on performance is **trivial** (largest −0.14), high between-study variation, low-quality evidence →
*"general guidelines … cannot be formed."* The only permissible artifact is a neutral, opt-in overlay of the user's
**own** logged workouts vs their phases, with a null-first result and an explicit "phase effects are individually
variable and, at population level, trivial" note. **No** "best phase to train," no phase-training notifications.
(SF §7; DI §5; guardrail #9.)

---

## 5. Cross-cutting honesty guardrails (apply to every insight above)

1. **Never diagnose.** Every flag is a non-diagnostic *pattern* + "consider mentioning this to a clinician."
2. **Prospective-only, lags one cycle.** Read-outs anchor on **observed** periods, never predicted onset; a user's
   retrospective self-label is context, never an input.
3. **Null results are first-class**, rendered with equal prominence (counters recall bias).
4. **Ranges, not certainty**; weak-evidence topics (libido, phase-performance, cycle-syncing) are **report-your-own-
   data only**, never universal claims.
5. **Contraception masking gate runs first** — under hormonal methods, bleeding reflects the method; suppress
   bleeding/ovulation-dependent flags (DI E6). `contraception_type` currently has **zero consumers** — wiring it is
   the highest-leverage prerequisite.
6. **Context, never trigger** for weak signals (fitness, most life-events): the flag keys on the observed outcome.
7. **Insights tab, not Home**; on-device only; no new permissions (Health Connect only for the optional BBT gate).
8. **Doctor-summary export** should aggregate every tripped flag with its "why" — a first-class use of this data.
9. **De-dup overlapping concepts across categories.** Several ideas are logged in two places — bloating
   (`SYMPTOM_BLOATING`/`DIGESTION_BLOATED`), nausea (`SYMPTOM_NAUSEA`/`DIGESTION_NAUSEOUS`), cramping
   (`SYMPTOM_CRAMPS`/`DIGESTION_CRAMPING`), stress (`MOOD_STRESSED`/`ACTIVITY_STRESS`), sleep
   (`SYMPTOM_INSOMNIA`/`ACTIVITY_POOR_SLEEP`), libido (`SEX_DRIVE_HIGH`/`SEX_HIGH_LIBIDO`). Pick one authoritative
   category per concept so a frame engine (esp. the C-PASS ≥5-symptom PMDD gate) can't double-count or miss it.
10. **Day-level tags → cycle-level use needs an explicit rollup.** `ACTIVITY_EVENT`/`FITNESS` are **per-day** rows;
    R5/F1 downweighting is **per-cycle**, so define which cycle a tagged day belongs to (aggregate to the enclosing
    cycle). F5 (biometric data-quality gate) uses them at **day** granularity — no rollup needed there.

## 6. Prioritized roadmap (suggested)

- **Now / next (Phase 4 → 6, current data model):** build the shared **prospective luteal-vs-follicular frame
  engine** (S1/S2/S3), then reuse it for **S4 menstrual migraine** and **S6 cyclical GI**. Add **A5 pregnancy-pause
  routing** and **A8 withdrawal/STI-neutral copy** (cheap, safety). Wire **A9 life-events downweighting** into the
  prediction/outlier engine and **M1 training-load context** onto the FIGO frequency flag (both gated, conservative).
- **Then (Phase 8, Tier 2 / fertility):** discharge + LH fertility (S7/S8, A1–A4), **A6 retest guidance**, **A7
  conception-awareness** (conception-gated), **A10 biometric data-quality gate** (with BBT), the 🟡 life-stage/
  screening cards (S9–S13), and **M3** descriptive activity↔symptom.
- **Schema/prereq work:** wire the `contraception_type` router (R4); add the **migraine-aura** sub-flag (enables S5);
  rescale severity 1–4 vs DRSP 1–6; add **pregnancy-state routing**.
- **Never build (as claims):** universal cycle-syncing, phase-performance prescriptions, libido→ovulation/"safe-day",
  discharge→infection diagnosis, cycle-length claims from alcohol/party/meditation/therapy/date-night.

## 7. Recommended edits to the source-of-truth specs (for human approval — NOT applied here)

These fold this determination back into the load-bearing specs. Left for the human to review because those files
govern real accuracy claims:

1. **DATA-INTERCONNECTIONS.md §1/§9 — resolve the "⚠ NOT IN SCHEMA" `cycle_tags`:** note that the implemented
   `ACTIVITY_EVENT` daily tracker *is* the annotation substrate for R5/F1/F2/F5; update those connections to source
   from it (removes the phantom dependency) and add the **per-tag evidence grades** (§3 A9 table here).
2. **DATA-INTERCONNECTIONS.md §4 — promote `exercise-training-load-tag-reds-adjacent-flag`** from a one-liner to a
   full build-spec entry now that `FITNESS` supplies frequency + a crude intensity-**mix proxy** (activity types, not
   measured load — no duration/HR/energy); keep 🟡 attribution + the "never names RED-S" constraint.
3. **DATA-INTERCONNECTIONS.md §3B — add a High(estrogen)-vs-Peak(LH) connection** (A2) and an **LH→luteal-length**
   extension with the LUFS caveat (A3).
4. **DATA-INTERCONNECTIONS.md — add a pregnancy-state routing rule** (A5), analogous to R4 contraception routing:
   `PREGNANCY_POSITIVE` branches the engine to suspend period/fertility predictions.
5. **New consumers for existing-but-unused data:** MIGRAINE/HEADACHE (S4), DIGESTION+STOOL (S6), SEX_DRIVE (S12),
   DISCHARGE_CLUMPY/UNUSUAL (S13), **DISCHARGE_SPOTTING (S14 — intermenstrual-bleeding context, SF §4 / DI §5
   `imb-times-ovulation-window-context`)** — each currently has zero spec connection.
6. **Schema (additive/nullable, Part F migration + MigrationTestHelper):** an optional **migraine-aura** sub-flag
   (S5). No other new field is required — the rest reuse existing tracker/symptom data.
7. **SCIENCE-FRAMEWORK.md §6 — record the DRSP 1–6 → Sable 1–4 severity rescale** the PMDD tier depends on.
8. **Reconcile the two mood/symptom systems (see §2 callout):** decide whether the severity-less `tracker_logs`
   MOOD/SYMPTOM quick-tags and the severity-bearing `symptom_logs`/`symptom_definitions` catalog stay separate
   (tracker = quick presence log; symptom_logs = the C-PASS engine's severity substrate) or merge. S1/S2/S3 and the
   DRSP rescale all depend on `symptom_logs`, not the tracker enums.

## 8. Provenance

Determined via three parallel evidence passes (STATUS / Activity / Movement), each reading `SCIENCE-FRAMEWORK.md`
and `DATA-INTERCONNECTIONS.md` in full plus the `TrackerCategory.kt` data model, and verifying claims against primary
sources. Key citations: C-PASS (PMC5205545); DRSP (PMID 16172836); Romans 2012 (PMID 23036262); ICHD-3 + Verhagen
2022 (PMC9535967); ACOG/WHO MEC + aura-CHC stroke (AJOG 2016); Bernstein GI 2014 (PMC3901893); Ecochard 2001; Arévalo
TwoDay 2004 (PMID 15482764); Wilcox *BMJ* 2000; luteal variance (PMC11532606); Direito LH 2013; Edelman vaccine 2022;
shift-work meta-analysis (2023); insomnia/irregularity (Springer 2018); BioCycle alcohol (PMC4588737); IOC REDs 2023
(PMID 37752011); Endocrine Society FHA 2017; McNulty performance 2020 (PMID 32661839); Cochrane exercise/dysmenorrhoea
(PMID 31538328); reverse-causation review (PMID 38704099); Roney & Simmons 2013. Full URLs are in the research task
transcripts. *This document makes no medical claims to users; it is an internal build-planning artifact.*
