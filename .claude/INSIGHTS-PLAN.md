# INSIGHTS-PLAN.md — build plan for the Insights page (prioritized phases + tasks)

> **What this is.** The internal, prioritized implementation plan for Sable's **Insights** page — the
> "understand my body" payoff (UX-UI-GUIDE §5). It documents every phase and task so the work can be
> referenced during build. It is grounded in the code as it exists today, the source-of-truth specs
> (`SCIENCE-FRAMEWORK.md`, `DATA-INTERCONNECTIONS.md`, `UX-UI-GUIDE.md`, `CLAUDE.md`, `TRACKER-INSIGHTS.md`),
> and deep research (a forward-prediction determination, an IA/dataviz/accessibility determination, and
> competitive teardowns of Flo, Clue, Natural Cycles, Oura, and Ovia).
>
> **Two jobs the page must do (the user's framing):** give a **complete, honest picture of what's
> happening** (retrospective + current-state) and offer **limited, honest forward prediction** (what's
> likely coming, as ranges + confidence — never false precision). Every item below inherits the honesty
> rule (§B.3): never diagnose; ranges not points; weak-evidence topics are report-own-data-only; every
> flag ends "consider mentioning this to a clinician"; fertile output always carries the non-contraception
> caution; on-device only.
>
> This is a plan, not an implementation. Each task ships through the normal checkpoint workflow
> (plan → implement → dual-validate → after-report → gate).

## 0. Current state (what exists vs. what's missing)

**Exists / reusable (verified in code):**
- `CycleCalculations` — the four FIGO axes (cycle length/frequency, `cycleLengthVariationDays`+`isRegular`,
  `bleedingDurationDays`+`isDurationNormal`, `isFlowVolumeNormalMl`/`pbacIndicatesHmbScreen`). **The
  `isXNormal`/variation/PBAC functions are unit-tested but wired to NO UI yet** — ready for Insights.
- `PeriodPredictionEngineImpl` → `NextPeriodPrediction(likely/earliest/latest, confidence, basedOnCycleCount,
  expectedCycleLengthDays, reason)`. Predicts only the immediate next period.
- `CyclePhaseCalculator` (back-counted ovulation), `CycleStatus` (current cycle day / bleeding).
- `WeightStats` (an analytics-object precedent); `WeightChart` + `TemperatureChart` (Canvas chart patterns);
  the cycle wheel's a11y + Oklab tone-separation + shrink-to-fit label discipline.
- DAOs: period/flow/tracker/symptom **date-range fetches** (no GROUP BY/aggregation — done in Kotlin).
- `ClinicalConstants` (all thresholds incl. `AUB_REFERENCE_WINDOW_MONTHS=6`).

**Missing:**
- Any Insights ViewModel / screen (only `InsightsPlaceholderScreen`, a two-`Text` stub).
- A **cycle-history aggregator** (list of past cycles with length+duration+flow) — the closest thing is
  inline math in `HomeViewModel`.
- Any consumer of the FIGO `isXNormal`/variation/PBAC functions.
- The **non-diagnostic flag engine** (constant exists, logic does not).
- Any consumer of `contraception_type` (stored, zero consumers — the masking gate is unbuilt).
- The **symptom severity logging** loop: `symptom_logs`/`symptom_definitions`/`SymptomDao` exist (with a
  `severity` Int), but there is **no repository/ViewModel/UI**, so the C-PASS/PMDD substrate isn't collected.

## 1. Design principles (apply to every task)

**Information architecture (IA):** one vertically-scrolling column of heading-navigable `Card`s in a fixed
order — **Summary → Trends → Flags → Deeper analyses** — with the **Doctor-summary** action pinned near the
top. The Insights summary is the **aggregate "typical cycle"** (avg length ± variation, avg duration, typical
flow, regularity) — **NOT** a duplicate of the Cycle tab's live "days-until" countdown (that's the wheel's
job). Progressive disclosure: compact card → tap → detail (never front-load). Sub-views use **in-screen
tabs inside a detail screen only**, never a second tab bar (UX §1). ≤2 taps to any core task.

**Accessible charts — the mandatory four-layer stack** (Canvas is invisible to screen readers, so this is
non-negotiable, and it fixes a real current gap — the existing `weight_chart_a11y`/temperature strings say
only "chart, N entries from date to date," conveying no data):
1. **Visible text takeaway** above every chart ("Your cycles have averaged 29 days over 6 cycles — steady,
   within the typical range").
2. **A rich `contentDescription`** on the collapsed Canvas stating shape+stats (latest, min, max, mean,
   direction, count, caveat) — built from the same numbers that draw the chart (one source of truth).
3. **A data-table equivalent** (date/cycle → value rows, each a merged ≥48dp focusable node) — always-present
   or a "View as table" toggle. This is the WCAG cornerstone; ship it before the per-point overlay.
4. *(P2)* per-point focusable overlay for exploratory reading.
Also: axis/legend/unit labels are **real composable `Text`** (Canvas `drawText` doesn't scale with font and
is invisible to a11y); no tap-tooltip as the sole value source.

**Honest charting:** draw the **FIGO normal-range as a labeled reference band** (defuses self-blame; never
auto-scale cycle length to exaggerate a 2-day swing); **round honestly** ("29 days," not "29.34"); **never
fabricate a trend from one/two points**; distinguish series/states by **more than color** (label + line
style + shape + position — Sable's monochrome themes make hue unreliable anyway); ≥3:1 non-text contrast
verified across all 9 palettes × light/dark; all marks from `MaterialTheme.colorScheme` roles (no hex).

**Uncertainty:** any prediction = a **labeled shaded band + plain-language range + confidence word +
"based on your last N cycles"** + the "estimate" clarifier (and the non-contraception caution on any fertile
surface) — the meaning lives in **text**, the shading is redundant (opacity is invisible to AT).

**Empty / null states are first-class:** "log N more to unlock X" as neutral progress (never a shaming
lock/nag); a **null result is an insight** ("no clear pattern — that's common and normal"), rendered with
equal prominence (counters recall bias). Every feature declares a data-sufficiency minimum (R2).

**Language discipline (from Clue, matches our guardrails):** "typical/common/unpredictable," **never
"abnormal"** (Flo/NC use "abnormal"/atypical — we stay warmer). Frame irregularity as "predictions are less
useful" + user control, not a verdict. Every flag ends "consider mentioning this to a clinician."

**Anti-patterns (forbidden — flag in dual-validation):** red/green "fertile/safe day" coloring; single-date
period/ovulation prediction; dual-axis charts (manufacture spurious correlation); color-only flag states;
truncated Y-axis without the normal band; tap-tooltip as sole value source; "cycle-syncing" phase→mood/energy
prescriptions; streaks/gamified logging pressure/"you missed a day"; false-precision stats; sonification/
animation-only insights.

**Privacy/perf:** precompute all stats/series/strings in the domain+VM layer off the UI thread; no network;
FLAG_SECURE already covers Insights (it's inside `SableApp`); no health values in logs; no chart bitmap
cached to disk.

## 2. Cross-cutting prerequisites (unblock multiple phases — schedule early)

- **PRE-A · Cycle-history aggregator (domain).** A pure `CycleHistory`/`CycleAnalytics` object: periods+flow
  → an ordered list of completed cycles (`start`, `length`, `bleedingDuration`, per-cycle flow summary) +
  rolling averages, personal range (min–max), variation, regularity (age-banded via `regularityVariationMaxDays`).
  Wires the currently-unused `CycleCalculations` functions. Single source of truth for charts, tables, spoken
  strings, and flags. **Blocks: everything.** (Phase 0.)
- **PRE-B · `contraception_type` router (E6 masking gate).** Wire the stored-but-unused `contraceptionTypeCode`
  so bleeding/ovulation-dependent flags and forward copy relabel/suppress on hormonal methods (withdrawal
  bleed ≠ menstruation). **Blocks: the flag engine + honest forward copy.** (Phase 2, ideally started in Phase 0.)
- **PRE-C · Reconcile the two mood/symptom systems + build severity logging.** Decide whether the severity-less
  `tracker_logs` MOOD/SYMPTOM quick-tags and the severity-bearing `symptom_logs`/`symptom_definitions` catalog
  stay separate or merge, then build the missing `symptom_logs` repository/VM/UI (app Phase 4). **Blocks: the
  PMS/PMDD read-out (Phase 4 here).** (See `TRACKER-INSIGHTS.md` §2/§7.8.)
- **PRE-D · Fix the thin chart a11y strings** (`weight_chart_a11y`, temperature) to the Layer-2 data-summary
  standard, and extract the reusable accessible-chart-card component. **Blocks: honest charts.** (Phase 0.)

---

## 3. The phased plan

Priority within each phase: **P0** = the page can't ship honestly/accessibly without it; **P1** = high value,
needs an engine/careful copy; **P2** = polish / Tier-2-3 / higher over-claim risk.

### Phase 0 — Foundation, shared infra, honest empty page (P0)
*Goal: a real, accessible Insights screen that is useful even with thin data, plus the shared analytics + chart
infrastructure everything else reuses.*
- **0.1 Cycle-history aggregator (PRE-A)** — the `CycleHistory`/`CycleAnalytics` domain object; pure,
  unit-tested (empty / 1 cycle / regular / irregular / ongoing-period edge cases). *Deliverable:* the data
  model + rolling stats. *Acceptance:* correct lengths/durations/variation vs hand-computed fixtures.
- **0.2 InsightsViewModel + real InsightsScreen scaffold** — replace the placeholder; heading-navigable card
  scroll (LazyColumn); wires periods/flow/profile Flows → aggregator. *Acceptance:* renders sections in the
  §1 order; TalkBack heading-jump works; source order = focus order.
- **0.3 Accessible chart-card component (PRE-D)** — reusable `InsightChartCard` = text takeaway + Canvas +
  data-table toggle + rich contentDescription (Layers 1–3). Fix `weight_chart_a11y`/temperature to the same
  standard. *Acceptance:* a captureToImage render + a TalkBack/semantics test asserting the description
  carries stats (min/max/mean/direction), and the table is reachable.
- **0.4 Data-sufficiency gating + honest empty/"still learning" states** — a first-class pattern ("2 of 3
  cycles logged — one more unlocks your trends"); the null-result card style. *Acceptance:* thin-data render
  shows progress, not a blank/greyed panel.
- **0.5 Start PRE-B (`contraception_type` router)** — at least the read + a `maskingActive` flag the flag
  engine and forward copy can consult. *Acceptance:* profile change flips the flag; no behavior yet if none.

### Phase 1 — Complete-picture: current-state summary + four FIGO vital-sign trends (P0)
*Goal: the retrospective "what's happening" core — the four vital signs as first-class trends (this is where
Sable beats Flo/Oura/Clue, who really only chart cycle length).*
- **1.1 "Your typical cycle" summary card** — aggregate stat tiles: avg cycle length ± variation, avg period
  duration, typical flow, regularity read-out (warm "typical/common", age-banded, never "abnormal"). Each tile
  a merged semantics node ("Average cycle length, 29 days, within the typical range"). *Not* a countdown.
- **1.2 Cycle-length (frequency) trend chart** — line/dot over real calendar time with the FIGO 24–38-day
  band as a labeled reference region. Reuse `WeightChart`'s time-accurate X (gaps truthful); do **not**
  auto-scale Y without the band.
- **1.3 Regularity/variation view** — a "typical range" interval (median ± variation) or dot plot of each
  cycle around the median, with the age-banded threshold (≤9 d 18–25 / ≤7 d 26–41) as a labeled marker. No
  single "regularity %."
- **1.4 Bleeding-duration trend** — small bar chart, days/period, with the ≤8-day "prolonged" reference line.
- **1.5 Flow/volume trend** — ordinal per-cycle encoding (spotting→flooding by height/label, not color); never
  a fake continuous mL line. (PBAC volume estimate later, with the HMB screen.)
- **1.6 Cycle-history list** — scrollable past cycles (length/duration/flags), each row a merged node. (Ribbon
  view = P1/Phase 6.)
*Evidence:* the four axes are the ACOG/FIGO "menstrual vital sign" (guardrail #6). *Acceptance:* each chart
passes the four-layer a11y stack + normal-range band + honest rounding; renders correctly across themes.

### Phase 2 — Non-diagnostic flags + HMB/anemia screen (P0/P1)
*Goal: the "worth mentioning to a clinician" half of Phase-6 — the safety-relevant, honesty-critical layer.*
- **2.1 Finish PRE-B (contraception masking gate, E6)** — the gate runs FIRST; under hormonal methods the
  bleeding/ovulation flags are suppressed/relabeled.
- **2.2 Flag engine (domain)** — FIGO out-of-range over the **6-month/majority window** (`AUB_REFERENCE_WINDOW_MONTHS`),
  per axis (frequency <24/>38, prolonged >8 d, irregularity beyond the age band, absent/skipped). **Never a
  single odd cycle.** Emits stable flag codes + a "why" reason code. Pure, unit-tested.
- **2.3 Flag cards (UI)** — each: warm non-diagnostic statement + the **"why"** + **"consider mentioning this
  to a clinician,"** icon+text (not color-only). *"This looks a little different from your usual — worth
  noting."* Never "abnormal."
- **2.4 HMB / anemia screen** — PBAC/flow → **word-form odds** ("heavier than the typical range") + a gentle
  ferritin/iron nudge; ≥2 co-logged IDA symptoms escalate the copy (ties to `TRACKER-INSIGHTS` S11). Fatigue
  alone never triggers.
*Evidence:* SF §4/§5; DI §3C. *Acceptance:* a single out-of-range cycle does NOT flag; a persistent pattern
does; masking gate verified; copy is non-diagnostic with a clinician nudge.

### Phase 3 — Limited forward prediction on Insights (P1)
*Goal: honest foresight — "what's likely coming," always as ranges + confidence. Additive to the cycle wheel
(which owns the current cycle). See `TRACKER-INSIGHTS.md` forward research F1–F7.*
- **3.1 (F1) Next-period forecast card** — surfaces the existing engine output with the **full plain-language
  "why"** ("based on your last 8 cycles, which vary by ~a day → a fairly tight estimate") + a "how we predict"
  disclosure. ~1.5–2 day RMSE ceiling; STILL_LEARNING below 3 cycles. *No new engine work.* (Cheapest, highest
  anchor value — could lead Phase 3.)
- **3.2 (F3a) Cycle-day line + honest late re-centring** — a countdown that **re-centres daily** instead of
  freezing; past the expected date: *"running a little longer than usual — about X in 10 of your past cycles
  had started by now,"* never "you're late"; far past → a gentle skip prompt. A single late cycle is never a
  flag. *This is Sable's most humane differentiator* (targets the documented anxiety/self-blame harm).
- **3.3 (F2) Multi-cycle forward calendar (next 1–3, widening band)** — each future period a shaded band that
  **visibly widens** (~√k) with distance; confidence steps down; **cap at 3 cycles**; suppress past cycle 1 for
  irregular/high-SD users ("too variable to forecast further out"). New "iterate-and-widen" engine helper.
  Respects contraception routing.
- **3.4 (F4a) Fertile-window forecast (calendar-only band)** — a shaded ~6-day window with an ovulation
  *range* marker, explicitly low-confidence (calendar error ≈3.44 d; ovulation spans days 10–22), the
  mandatory non-contraception caution, and "logging a body sign gives an earlier, more personal read." Never a
  single ovulation day. (Biometric tightening = Phase 6.)
- **3.5 (F6) Premenstrual window heads-up** — a gentle, dismissible "your usual premenstrual days are coming
  up (~12–15 Jul)" from the predicted onset − `PREMENSTRUAL_WINDOW_DAYS`; a *timing* nudge only (no symptom
  prescription); suppressed under hormonal contraception. Kept distinct from the diagnostic PMS/PMDD read-out.
*Acceptance:* every predicted quantity renders as band+range+confidence+estimate; multi-cycle bands widen and
cap; fertile output carries the caution; late copy never accuses.

### Phase 4 — Symptom/mood patterns + PMS/PMDD read-out (P1/P2) — depends on PRE-C
*Goal: the "understand my body" symptom payoff. **Hard dependency:** severity logging (`symptom_logs`) must be
built + the two-system reconciliation resolved (PRE-C).*
- **4.1 Shared prospective symptom-frame projector (domain)** — the C-PASS-style luteal-vs-follicular frame
  machinery (relative elevation / absolute severity / follicular clearance / ≥2-day duration; R2/R6 gates).
  Built once, reused by 4.2 and the forward "what's likely this week."
- **4.2 PMS/PMDD provisional→consistent read-out + honest null** — anchored **only off observed periods** (DI
  D2), lags one cycle, coverage-progress card, never states "PMDD," separates PMDD-type (luteal-only) from
  all-cycle; the null "no clear pattern — common and normal" is first-class. (Requires the DRSP 1–6 → Sable
  1–4 rescale.)
- **4.3 (F5) "What's likely this week" (forward, own-data)** — the honest replacement for universal "cycle
  story": *"in 3 of your last 4 cycles you logged cramps + low mood in the couple of days before your period…"*
  projected onto the F1 onset; hedged; **must NOT feed the diagnostic read-out** (forward-projected vs
  observed-anchored). Null first-class.
- **4.4 Symptom-frequency + presence-based pattern cards** — most-frequent symptoms, timing relative to
  period; the presence-based tracker-data insights that don't need severity (menstrual-migraine timing S4,
  cyclical digestion/Bristol S6 from `TRACKER-INSIGHTS.md`).
*Acceptance:* prospective-only; null equal-prominence; forward projection clearly separate from the diagnostic
tier; weak-evidence framing on anything mood/phase.

### Phase 5 — Doctor-summary export (P1)
*Goal: the first-class "take it to a clinician" payoff (Tier-2 #10; a real gap vs Clue's JSON-only export and
Ovia's raw spreadsheets).*
- **5.1 Doctor-summary generator** — a human-readable **PDF/CSV** aggregating the four vital-sign stats +
  charts (or their data tables) + **every tripped flag with its "why."** Reuses the aggregator + flag engine.
- **5.2 First-class placement** — a prominent labeled action near the top of Insights (and in Settings/Backup),
  ≥48dp, "Create doctor summary," ≤2 taps.
- **5.3 Plaintext-artifact honesty** — explicit, user-initiated; a brief honest note that this file is
  unencrypted and leaves Sable's protection once shared; kept **distinct** from the passphrase-encrypted
  backup (Part E/F).
*Acceptance:* export contains stats+flags+why; is human-readable; the honesty note shows; no silent generation.

### Phase 6 — Deeper / Tier-2-3 + whitespace + polish (P2)
- **6.1 (F4b) Biometric tightening of the fertile window** — fuse `BbtLogEntity` (retrospective, **past-tense
  confirm/close only** — R1) and later LH/mucus (additive nullable schema) to narrow ovulation and *say why*;
  the B4/B5 luteal back-calc → tighter *period* prediction. Non-contraception line always.
- **6.2 (F7) Predicted-symptom calendar overlay** — soft, distinct-from-logged-data marks that fade with
  uncertainty, cap ~1 cycle ahead, null cycles show nothing. Build only after F5's copy patterns are proven.
- **6.3 Cycle-history ribbon + calendar heat-maps** — a per-cycle phase ribbon (labeled, non-color-only, with
  the fertile "estimate" caution); heat-maps with per-cell semantics.
- **6.4 "Year / period in review"** — an honest, on-device personal recap (**whitespace: no competitor has a
  personal one** — Clue/Ovia only publish aggregate population blogs). Warm, non-comparative, DE-safe (no
  streaks/rankings).
- **6.5 Life-stage context cards** — perimenopause (hot flashes + variability, off hormonal methods), PCOS
  pattern (oligomenorrhea + androgen symptom) — screening-pattern only, never a diagnosis (DI E4/E5;
  `TRACKER-INSIGHTS` S9/S10).
- **6.6 Pregnancy-positive → pause predictions routing (A5)** — suspend period/fertile forecasts on a logged
  positive (needs a state gate + human/clinical sign-off; `TRACKER-INSIGHTS` §7.4).
- **6.7 (Layer 4) per-point focusable chart overlay** — exploratory a11y reading, after the table ships.

---

## 4. Priority summary + recommended build order

| Phase | Theme | Tier | Blocked by |
|---|---|---|---|
| 0 | Foundation: aggregator, real screen, accessible chart infra, empty states | **P0** | — |
| 1 | Complete picture: summary + four vital-sign trends | **P0** | Phase 0 |
| 2 | Non-diagnostic flags + HMB screen | **P0/P1** | 0, PRE-B |
| 3 | Limited forward prediction (F1/F3a/F2/F4a/F6) | **P1** | 0, 1 (+ PRE-B for copy) |
| 4 | Symptom/mood patterns + PMS/PMDD | **P1/P2** | **PRE-C (severity logging)** |
| 5 | Doctor-summary export | **P1** | 1, 2 |
| 6 | Biometrics, overlay, ribbon, year-in-review, life-stage, pregnancy routing | **P2** | varies |

**Recommended order:** Phase 0 → Phase 1 → (wire PRE-B) → Phase 2 → Phase 3 → Phase 5 → Phase 4 (once severity
logging exists) → Phase 6. Rationale: 0/1 deliver a genuinely useful, accessible page fast off data we already
collect; flags (2) are safety-relevant and need only the aggregator + contraception gate; forward prediction (3)
mostly surfaces the existing engine; doctor export (5) is a first-class payoff that reuses 1+2; the richest
symptom work (4) is deliberately last because it's gated on building the severity-logging loop (PRE-C).

**Fastest useful slice (if you want one shippable increment first):** Phase 0 + tasks 1.1–1.2 + 3.1 — a real
Insights page with the typical-cycle summary, the cycle-length trend, and the next-period forecast card, all
accessible. Everything else layers on.

## 5. Competitive positioning (what to match, beat, and never copy)

- **Beat on completeness:** give **all four vital signs first-class trends** — Flo/Oura/Clue really only nail
  cycle length; none give a first-class flow-volume trend.
- **Beat on honesty:** **confidence bands, not a single ovulation day** (Flo/Ovia show a point; Ovia a 1–10
  daily "Fertility Score"); **warm "typical/different-from-usual," never "abnormal"** (Flo/NC label "abnormal"/
  atypical); Clue's language discipline is the model to adopt and exceed with explicit non-diagnostic flags.
- **Beat on price/privacy:** keep the **insight layer free** (Flo/Clue/Oura/Ovia paywall or sponsor-gate their
  best analytics) and **on-device** (no population benchmarking — Flo/Ovia benchmark against harvested data,
  which we structurally reject; reframe as personal-baseline + published clinical ranges).
- **Beat on export:** a **real doctor-ready PDF/CSV** (Clue exports raw JSON; Ovia raw spreadsheets).
- **Whitespace:** a **private, on-device "year/period in review"** — no competitor offers a personal one.
- **Match (honestly):** Natural Cycles' explicit **"insufficient data" state** (their Brown Days), Oura's
  **estimate→confirmed** ovulation language and **retrospective** temperature honesty, Clue's **personal-
  baseline** framing and **turn-off-predictions-for-irregular** control.
- **Never copy:** NC's **red/green "safe day"** contraception framing (color-only + false precision + brand-
  excluded); any device-privileged **binary certainty** a calendar-first app can't honestly earn; "cycle-
  syncing" phase prescriptions.

## 5b. Phase 2 follow-ups raised by dual validation (logged, not yet built)

These came out of the independent validation of the flag engine (both validators PASSed the shipped
increment; these are the agreed *next* refinements to that surface, not defects in it):

- **F2-a · Life-stage cards are the compensating control for the age gate.** The engine now suppresses
  FREQUENCY/REGULARITY when the user's age is known and outside FIGO's validated 18–41 band, because
  adolescent/perimenopausal variability is expected physiology (E4/E5) and the age-band fallback is
  *conservative for a label but anti-conservative for a flag*. But `SCIENCE-FRAMEWORK.md` §4 also notes
  AUB is "most often at menarche and perimenopause" — so **until the E4/E5 life-stage cards ship, those
  two groups have no timing-axis coverage at all** (DURATION still fires, which limits exposure). E5
  carries an explicit safety valve worth porting: **any single ≥90-day gap → referral, NOT subject to the
  6-month/majority window.** Track the gate and the cards as one unit.
- **F2-b · Gate on window COVERAGE, not cycle count.** The floors are counts, which are a proxy for "a
  majority of the preceding 6 months". The proxy is exact for long cycles (2 × 90 d ≈ 99% of the window)
  but degrades for short ones (3 × 23 d = 69 d ≈ 38% — a majority of the *sample*, not of the *window*).
  This conflation pre-dates the axis-aware floors and is not a false claim (the copy always states its own
  sample: "3 of your last 3"), but the clean fix is to require the judged cycles to span a substantial
  fraction of the window OR meet the count floor.
- **F2-c · Absent / infrequent-bleeding flag (§4 lists it).** Cycles beyond ~120 days leave <2 completed
  cycles in a 6-month window, so the infrequent axis goes quiet at that extreme. The proper cover is a
  dedicated flag — which needs a design that can distinguish "no periods" from "stopped logging", the
  genuinely hard part.
- **F2-d · The self-consistent under-logger** (e.g. only ever logs every other period) cannot be detected
  by skip-exclusion, because their median *is* the skipped length. Honest framing ("patterns Sable noticed
  in what you've logged") is the current mitigation; no better one exists without more data.

## 5c. Phase 3 follow-ups raised by dual validation (logged, not yet built)

- **F3-0 · ✅ FIXED (repair pass, 2026-07-16, human-authorized "fix any mistakes").** Implemented as a
  SPLIT, not a blind swap: `PREDICTION_SHRINKAGE_KAPPA_MEAN = 0.25` (the EB-derived σ²within/σ²between)
  for the expected-length blend, while the band/SD blend keeps a deliberately slower schedule
  (`PREDICTION_SHRINKAGE_KAPPA_SD = 4.0`) because a sample SD from 2–3 cycles is mostly noise and the
  mean-optimal weight would collapse early bands to the floor. Net effect: window CENTRES move to the
  evidence-correct place (12×40d user: 37→40 ✅, locked by `consistentLongCycledUser_windowContainsHerActualDate`);
  band widths and confidence tiers are byte-identical to before. The forecast card's prior-dominance
  disclosure retired itself as designed (removed, with its string and tests); the shift note remains for
  the drift case (F3-d) with corrected wording. F3-a is thereby dissolved except for the drift residual.
  Original finding preserved below for the audit trail:
  **`PREDICTION_SHRINKAGE_KAPPA = 4.0` contradicts the project's own priors by ~16× — the ROOT
  cause of F3-a, and the highest-value fix on this list.**
  Both validators converged on this independently (one via the symptom, one via the maths), and it was
  re-derived a third time before logging. Under the standard normal–normal empirical-Bayes model the
  shrinkage weight is `w = n/(n + σ²_within/σ²_between)` — so κ is not a free parameter, it *is*
  `σ²_within/σ²_between`. From the constants **already declared in this file**
  (`POP_WITHIN_WOMAN_SD_DAYS = 2.6`, `POP_BETWEEN_WOMAN_SD_DAYS = 5.2`, both cited to Bull/Natural Cycles
  npj Digit Med 2019): **κ = 2.6² / 5.2² = 0.25**. The code uses **4.0**, treating the population as 16×
  more homogeneous than its own evidence base says. It is backwards on its face: between-woman spread is
  *twice* within-woman spread, so a user's own cycles are highly informative about her own mean and `w`
  should approach 1 quickly.
  | n | w (κ=4.0, coded) | w (κ=0.25, derived) |
  |---|---|---|
  | 1 | 20% | 80% |
  | 3 | 43% | 92% |
  | 12 | 75% | 98% |
  Consequence (executed): a user with **12 flawless 40-day cycles** is predicted at **37.3 d** — outside
  her own ±2 band — and told "very consistent / Confidence: high". With κ=0.25 the engine predicts 39.8 d.
  A sweep of perfectly-consistent users across the FIGO-normal 24–38 d range × n=3..12 leaves **23/150
  bands excluding the user's own true cycle length**, and these are CENTRE errors, so widening the band
  cannot reach them. κ is pre-existing, marked `[JUDGMENT]` and self-described as "not themselves
  trial-validated", and Phase 3.1 only renders it — so it did not block that checkpoint. **Do not change
  it as a side effect of a UI task**: it moves the centre of every prediction in the product, so it wants
  its own checkpoint, a `SCIENCE-FRAMEWORK.md` §1 cross-check against the cited papers, and the human's
  sign-off. Fixing it would also dissolve most of F3-a.
- **F3-a · ✅ DISSOLVED by F3-0 (repair pass, 2026-07-16), except the drift residual now covered under
  F3-d.** With κ_mean = 0.25 the prior's pull on the centre is ≤ ~2 days at n=1 and under a day from n=2,
  well inside the ±2-day band floor — so the bias the band couldn't express no longer materially exists,
  and the count-gated `insights_forecast_prior_note` described below was REMOVED as dead honesty-UI (its
  gate `n ≤ κ` is unreachable at κ=0.25). The observable-gap shift note remains for the drift case.
  Original finding for the audit trail:
  **The band expresses variance but not shrinkage BIAS — engine-level, needs a §1 cross-check.**
  `expectedLength = w·(personal median) + (1−w)·POP_MEAN_CYCLE_LENGTH_DAYS`, `w = n/(n+κ)`, but the band's
  half-width derives from `effectiveSd` — *variance only*. The prior's systematic pull on the window's
  CENTRE, `(1−w)·(personalCenter − 29.3)`, is never added to the width. Executed consequences: a user with
  **six perfectly consistent 40-day cycles** gets reason=REGULAR, **confidence=HIGH**, window `+34..+38` —
  and is actually due `+40`. A user with three consistent **24-day** cycles (squarely FIGO-normal) gets a
  window that *opens after she is already due*. Pre-existing and shared with Home's wheel; the forecast
  card mitigates it in copy only (the `insights_forecast_prior_note` shown while `n ≤ κ`, and no claim that
  the band is at its floor). **The real fix is engine-level** — add the bias term to the band width, or cap
  shrinkage when `|personalCenter − 29.3|` is large — and it changes a predictive algorithm, so it belongs
  against `SCIENCE-FRAMEWORK.md` §1 with the human, not as a UI patch.
- **F3-b · ⚠ PARTIALLY BUILT (R4 mode router shipped 2026-07-16, human-directed).** Progestin-only-class
  methods (POP/hormonal IUD/implant/injection) now get NO date guess on Home's wheel or the Insights
  forecast (dedicated honest states); ALL hormonal methods stop rendering the fertile/ovulation/phase ring
  (E6 anovulatory); combined-class masked copy says "withdrawal bleed". REMAINING: (a) the true
  pack-cadence model for combined methods needs pack settings (21/7 vs 24/4 vs continuous + pack anchor) —
  new schema + UI, deferred; with κ_mean corrected, the personal-median window approximates the pack
  cadence to within a day [JUDGMENT]. (b) A5's progestin-only "red-flag routing" (persistent heavy/
  prolonged breakthrough bleeding on a method → clinician nudge) — the masked PROLONGED flag partially
  covers this; a dedicated route is follow-up. Original finding below for the audit trail:
  **R4: hormonal methods need their own prediction model, not a relabelled natural-cycle one.**
  DATA-INTERCONNECTIONS R4 is explicit: progestin-only methods → point prediction **disabled**, replaced by
  "bleeding is often unpredictable on this method"; combined pill → a **pack-cadence** model labelled
  "scheduled withdrawal bleed" (the natural-cycle band is "needlessly vague" for her). Today both Home and
  the Insights forecast show the natural-cycle band with a word swap. Related: a masked user's estimate is
  still shrunk toward `POP_MEAN_CYCLE_LENGTH_DAYS`, an **ovulatory** population mean that R4 says does not
  apply to withdrawal bleeds. Pre-existing on Home; the forecast card is the second surface, so build R4
  rather than let it accrete.
- **F3-d · ⚠ PARTIALLY FIXED (repair pass, 2026-07-16).** The misattributed sentence is corrected: the
  shift note now names recency as the cause ("this window leans on your most recent ones") — true in the
  drift case — and no longer promises the window will move back toward the all-history number. The chart
  takeaway's false "recent" ("Your recent cycles have run…" over ALL history) was also fixed ("Your
  cycles have run…"). REMAINING: the two cards still *compute* "typical" differently (all-history median
  vs recency-windowed engine estimate); aligning them is a UX/product decision (windowing the summary
  changes displayed values app-wide). Original finding for the audit trail:
  **The two cards disagree about what "typical" means — a drifted user gets a misattributed note.**
  `CycleHistoryCalculator.typicalCycleLengthDays` medians **all** logged cycles (no recency window, no skip
  filter), while the prediction engine windows to `PREDICTION_RECENCY_WINDOW_CYCLES` (12) and drops skips.
  They usually agree, but when an old regime outnumbers the new one *and* falls outside the engine's
  window they diverge: e.g. 20 × 35-day cycles followed by 12 × 28-day ones → the summary card says
  "Typical cycle length: **35 days**" while the engine correctly predicts **28**. The forecast card's
  shift note then fires and tells her *"Sable hasn't leaned fully onto your own pattern yet… It keeps
  shifting toward you as you log more"* — **both clauses false**: the engine HAS tracked her current
  pattern, and the window is right. Importantly this is smaller than the bug the note exists to cover: the
  *window is correct*, only its explanation is misattributed — a confusing sentence, not a confident wrong
  date. The real fault is the two cards using different definitions of "typical" (pre-existing since Phase
  0/1); the note merely makes the disagreement audible, and it fires exactly where the screen genuinely
  does contradict itself. Fix by either windowing `CycleHistory`'s median to the same recency constant so
  both cards agree, or by softening the note to state the observable without the causal claim ("…this
  window sits a little off that because Sable leans on your most recent cycles"). NOTE: unlike the rest of
  the shift/prior gate, this branch is **not** retired by fixing κ (F3-0).
- **F3-c · The straddling window (3.2/F3a).** `windowHasPassed` is binary, but Home has three states — its
  wheel already pins the "any day now" case when `likely ≤ today ≤ latest`. Until the full late re-centring
  lands, a card whose window straddles today still reads "is likely to start between [past] and [future]".
  Known gap, scoped to 3.2 with the rest of the re-centring.

## 6. Open decisions / dependencies to resolve with the human

1. **PRE-C — two mood/symptom systems:** merge or keep separate, and build the missing `symptom_logs`
   repository/VM/UI. Gates all of Phase 4. (`TRACKER-INSIGHTS.md` §2/§7.8.)
2. **Multi-cycle horizon (F2/3.3):** confirm the 3-cycle cap + √k widening (both `[JUDGMENT]`) and
   suppress-past-cycle-1 for irregular users.
3. **Pregnancy-state routing (6.6/A5):** needs a new engine gate + clinical/legal sign-off before build.
4. **Flag thresholds vs. the AUB 6-month window:** confirm we require the majority-of-cycles pattern (not a
   single cycle) for every axis, and the age-band defaults when age is unknown.
5. **LH/cervical-mucus schema (6.1):** additive nullable tables needed for the full fertile-tightening story;
   BBT exists but isn't fused yet.

## 7. Provenance

Grounded in: the live code (`CycleCalculations`, `PeriodPredictionEngineImpl`, `CyclePhaseCalculator`,
`CycleStatus`, `WeightStats`/`WeightChart`, `InsightsPlaceholderScreen`, the entities/DAOs, `ClinicalConstants`);
the specs (`SCIENCE-FRAMEWORK.md` §1/§2/§4/§6/§7, `DATA-INTERCONNECTIONS.md` §3/§7/§8 + R1/R2/R4/R6/E6,
`UX-UI-GUIDE.md` §1/§2/§5/§6, `CLAUDE.md` §B.3/§B.6/Part C-6/Part D/E/F, `TRACKER-INSIGHTS.md`); a forward-
prediction determination (F1–F7 with honesty ceilings + DO-NOTs); an IA/dataviz/accessibility determination
(the four-layer chart stack, chart-type matrix, anti-patterns); and competitive teardowns of Flo, Clue,
Natural Cycles, Oura, and Ovia (retrospective surfaces, regularity read-outs, export, paywalls, honesty).
This document makes no medical claims to users; it is an internal build-planning artifact.
