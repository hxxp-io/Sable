# CLAUDE.md — Sable (Privacy-First Android Period Tracker)

> **Product name: Sable.** A private, warm, discreet menstrual-cycle tracker for Android. The name is intentionally neutral — it reads as an ordinary word on a home screen and does not announce "period tracker" to anyone glancing at the phone. This is a deliberate privacy feature, not just branding (see Brand Identity below).
>
> **Working brand line:** *"Sable — your cycle, kept private."* (alt: *"the tracker that keeps to itself."*)
> **App display name:** `Sable` · **Android package ID:** `com.hxxp.sable` (resolved 2026-07 — see §B.8; permanent once published, re-confirm before first store upload).
>
> **Name-clearance status (IMPORTANT):** "Sable" cleared an informal search of Google Play, the Apple App Store, and general web/trademark surfaces with **no period/cycle/fertility app collision found**. It has **not** been cleared against the live USPTO TESS database or common-law marks. Because "Sable" is a common dictionary word likely used as a mark in other classes, a TESS search (Class 9 software + Class 44 health) and ideally an attorney clearance are required **before** committing brand/marketing spend. Until then, treat the name as provisional-but-preferred.

> **Standing operating procedure + project context for Claude Code.**
> This file governs how work is done on this project AND what is being built. Read it **completely** at the start of every session. Do not skim. If any instruction here conflicts with a request, surface the conflict before acting.
>
> Companion documents:
> - `CONTEXT-claude-code.md` — the source spec this file is derived from (kept as the detailed reference).
> - `RESEARCH-REPORT-laymans.md` — the evidence base. Every design decision traces here.
> - `SCIENCE-FRAMEWORK.md` — **the scientific accuracy specification.** For any feature that predicts, flags, or scores (period/ovulation prediction, abnormal-bleeding flags, heavy-bleeding/anemia screen, PMS/PMDD detection, phase awareness), this file is the source of truth for *how the feature should compute its output* and *how accurate it can honestly claim to be*. It grades every claim by evidence strength (🟢/🟡/🔴) and study tier (peer-reviewed [T1] vs clinical-guideline [T2]). **Consult it before implementing or tuning any accuracy-relevant feature.**
> - `UX-UI-GUIDE.md` — **the UX/UI specification.** The source of truth for navigation architecture (minimal-depth bottom nav, ≤2 taps to any core task), the accessibility floor (48dp targets, 4.5:1 contrast, TalkBack semantics, dynamic type — non-negotiable), the theming/personalization system (Material 3 semantic color roles, user-selectable palettes, light/dark, optional dynamic color), and the aesthetics↔utility balance. **Consult it before implementing or changing any screen, navigation, theme, or component.**
> - `DATA-INTERCONNECTIONS.md` — **the data-fusion specification.** How each collected/derived/optional data point **combines with others** to power tracking & prediction, as a build-ready map of high-confidence (🟢) + moderate (🟡) connections telling *how/where/when/why* to use the interconnected data, plus per-screen presentation, data-sufficiency gating, and the additive schema each needs. Reuses `SCIENCE-FRAMEWORK.md`'s constants/grades and renders per `UX-UI-GUIDE.md`. **Consult it before implementing any feature that fuses ≥2 data points (prediction, ovulation, flags, HMB, PMS/PMDD, life-stage, contraception routing).**

---

## PART A — OPERATING PROCEDURE (how we work)
### A.00
@TASK-PROTOCOL.md

### A.0 Non-negotiable working rules

1. **Complete reads only.** When you open any file, spec, or source, read it in full. Never skim, never rely on a partial view, never assume the rest of a file from its top. If a file is too large to read in one pass, read it in sequential complete chunks and say so.
2. **Deep reasoning on every task.** No task is "trivial." Before writing or changing code, reason explicitly about intent, edge cases, and downstream effects. Think first, then act.
3. **Dual validation on every change.** Every change must be validated by two independent passes before it is considered done (see A.3). One pass is never sufficient.
4. **Honesty over impressiveness.** This applies to the product (predictions show ranges, not fake precision) and to your own reporting (state uncertainty, flag guesses, never fabricate a citation or a passing test).
5. **Never break the privacy thesis** (Part B, §0 and §4). No network calls, analytics/ad SDKs, or accounts for core features. If a request seems to require them, STOP and ask.
6. **Ask before weakening a guardrail.** If a constraint in this file is hard to implement, raise it — don't quietly relax it.

### A.1 Session start checklist

At the beginning of every session, before touching code:
- [ ] Read this entire `CLAUDE.md`.
- [ ] Read `CONTEXT-claude-code.md` in full (the detailed spec).
- [ ] **If the session touches any predictive/flagging/scoring feature, read the relevant section(s) of `SCIENCE-FRAMEWORK.md` in full** — it defines the accuracy spec and the honest confidence to attach.
- [ ] **If the session touches any screen, navigation, theme, or component, read the relevant section(s) of `UX-UI-GUIDE.md` in full** — it defines the navigation depth, accessibility floor, and theming system.
- [ ] Skim-then-fully-read any files you are about to modify (complete read of each).
- [ ] Restate, in 2–3 sentences, what you are about to do and which guardrails apply.
- [ ] Confirm the current build phase (Part C) and the specific checkpoint you're working toward.

### A.2 Checkpoint-phase workflow

Work proceeds in **phases** (Part C). Each phase is broken into **checkpoints**. For each checkpoint:

1. **PLAN** — State the goal, the files involved, the approach, and the edge cases. Identify which clinical constants (§7) and guardrails (§6) apply.
2. **IMPLEMENT** — Write the code. Keep changes scoped to the checkpoint. Use named, documented constants — never magic numbers.
3. **VALIDATE (dual)** — Run the two independent validation passes (A.3).
4. **AFTER-REPORT** — Produce the structured report (A.4).
5. **CHECKPOINT GATE** — Do not start the next checkpoint until the current one's after-report is clean (or its open items are explicitly acknowledged).

### A.3 Dual-validation protocol (independent agents)

Every change gets **two independent validation passes**. They must reason separately — the second pass must not simply agree with the first; it should re-derive its own conclusion and then compare.

- **Pass 1 — Correctness & logic agent.** Does the code do what the checkpoint requires? Are edge cases handled (empty data, single cycle, irregular cycles, first run, timezone/date boundaries)? Do unit tests exist and genuinely exercise the logic (not just compile)? Are the §7 clinical constants used correctly?
- **Pass 2 — Guardrail & privacy agent.** Independently audit against Part B §6 guardrails and §4 privacy architecture. Specifically: any new permission? any network call / SDK / account dependency? any health data in a log, URL, or query string? any medical claim presented as certainty? any false-precision prediction?

**Rule:** if the two passes disagree, the disagreement is surfaced in the after-report and resolved before the checkpoint closes. Never paper over a split by picking one silently.

### A.4 Structured after-report (required per checkpoint)

```
### After-Report — [Phase X / Checkpoint Y]
- What changed: <files + summary>
- Reasoning summary: <key decisions and why>
- Constants/guardrails touched: <which §7 constants, which §6 rules>
- Validation Pass 1 (logic): PASS / FAIL — <notes, edge cases checked>
- Validation Pass 2 (privacy/guardrail): PASS / FAIL — <notes>
- Disagreements between passes: <none / description + resolution>
- Tests: <what was tested, results — real results only>
- Open items / risks: <anything unresolved, any weak-evidence design choice flagged>
- Ready for next checkpoint: YES / NO
```

### A.5 Reporting honesty rules

- Never report a test as passing unless it actually ran and passed. Paste or summarize real output.
- Never invent a source or a clinical figure. All clinical constants come from §7 with provenance in the report.
- Mark any design choice resting on weak evidence as **[WEAK EVIDENCE]** and any pure judgment call as **[JUDGMENT]**, mirroring the spec.
- If you are uncertain, say so and say what would resolve it.

---

## PART B — PROJECT CONTEXT (what we're building)

### B.0 Product thesis (never compromise)

**Sable's promise: "Everything women actually want from a period tracker. None of the data harvesting."**

The market leaders (Flo, Clue) are cloud-based and monetize data; Flo was found to have shared intimate reproductive data with Facebook/Google → FTC settlement (2021) and a federal jury verdict against Meta (Aug 1, 2025), with $59.5M in related settlements. The Cambridge Minderoo Centre (2025) documents this data as a "gold mine" with real safety risks. Privacy-respecting alternatives (drip, Euki, Mensinator) are trusted but feature-thin and unpolished.

**Our wedge:** a polished, genuinely useful app whose privacy is guaranteed by *architecture*, not policy promises. Data never leaves the device unless the user explicitly exports it.

**Three properties every feature must hold:**
1. **Local-first & offline** — no account, no server, no network calls for core function.
2. **Honest over impressive** — predictions show ranges + confidence, never fake-precise single dates.
3. **Respectful & accessible** — neutral default aesthetic (not forced pink/floral), gender-neutral copy, WCAG-friendly. Users span teens to perimenopause; some have disabilities.

### B.0.1 Brand identity — Sable

The name and look reinforce the privacy thesis. Research finding: women dislike apps that "shout period" (pink, flowery, the word "period" in the name) and some literally rename such apps to something discreet on their home screens. Sable answers that directly — a calm, ordinary word that gives nothing away.

- **Tone:** warm, respectful, plain-spoken, quietly confident. Never cutesy, never clinical-cold, never condescending. Talk to the user like a trusted, well-informed friend.
- **Palette:** warm-neutral. Sable naturally suggests soft charcoals, warm greys, and off-blacks, with **one warm accent** (e.g. a muted amber/terracotta/rose-gold — chosen for warmth, *not* baby-pink). Deliberately avoid the pink-and-floral category default. Ship a genuinely neutral default theme; offer alternates (never force pink).
- **Icon:** discreet and abstract — must not read as "a period app" to a bystander glancing at the home screen. No droplets-of-blood, no flowers, no overtly gendered symbol. A simple, warm, abstract mark.
- **Naming inside the app:** avoid plastering "period" everywhere in UI chrome and notifications. Notifications must be discreet by default (see B.6) — a Sable reminder should never announce cycle status on a lock screen to onlookers.
- **Voice examples:** ✅ "Your next period is likely in 3–5 days." ✅ "This looks a little different from your usual — worth noting." ❌ "Aunt Flo is coming! 🌸" ❌ "Uh oh, you're late!"

### B.1 Technical stack & architecture **[JUDGMENT — honor the constraints]**

- **Language/UI:** Kotlin + Jetpack Compose, Material 3 with a custom neutral theme (§5.6).
- **Min SDK:** 26 (Android 8); target latest stable.
- **DB:** Room (SQLite) via **SQLCipher** (AES-256), **encrypted at rest**. **Key architecture (mandatory):** the SQLCipher passphrase/key is a random 256-bit key that is **wrapped (encrypted) by a hardware-backed key in the Android Keystore** — StrongBox when `FEATURE_STRONGBOX_KEYSTORE` is present, TEE otherwise — and only the *wrapped* key is persisted. Do **not** hardcode keys, store raw keys in `SharedPreferences`, or derive keys from device-stable identifiers. The data-wrapping key **must not be user-auth/biometric-bound** and must **never be regenerated over an existing one** (doing either can orphan the whole DB — see Part F). For an optional user-passphrase tier (app lock / export), derive with **Argon2id** (or PBKDF2-HMAC-SHA256 with a high iteration count if Argon2 is impractical) + per-user random salt. Health data must be encrypted at rest per Google Play policy **and** per this project's compliance standard (see Part E). Data must survive every app update losslessly (see Part F).
- **Prediction:** pure on-device Kotlin, deterministic, unit-tested. No ML service calls — a local statistical model keeps the app auditable.
- **No analytics/ads/crash SDKs that phone home.** Hard rule (§4). On-device-only crash logging that the user can view/export is acceptable; auto-transmission is not.
- **Notifications:** local (`AlarmManager`/`WorkManager`) only.
- **Optional biometric input:** Health Connect, opt-in, read-only, on-device — only if BBT/HR features (Tier 3) ship. Foreground reads only.
- **Backup/export:** user-initiated to a local file (encrypted archive + optional CSV/PDF doctor summary); import from same. **No auto-cloud-sync by default.** Any future sync must be E2E-encrypted, off by default, and flagged for explicit review.
- **Permissions:** absolute minimum. **No location, ever.** No contacts. No `QUERY_ALL_PACKAGES`. Notifications only; Health Connect only if that feature ships, only the specific data types used. **Never** put health data in a URL, query string, log, or `Logcat`.

### B.2 THE DATA — fields & clinical meaning (summary; full detail in `CONTEXT-claude-code.md` §2)

The app **never diagnoses**. All flags are non-diagnostic and end with "consider mentioning this to a clinician."

**Core cycle events** — `period_start_date` (anchor), `period_end_date`, and derived `bleeding_duration` (normal ≤8d), `cycle_length` (normal 24–38d, start-to-start), `cycle_length_variation` (irregular if large swing). These four — **frequency, regularity, duration, volume** — are the "menstrual vital sign" (ACOG Opinion 651) and the app's primary health signal.

**Flow/volume** — `flow_intensity` (spotting→flooding; normal total ~5–80 mL), `clots` (large + hourly soaking = heavy menstrual bleeding signal), optional `products_used`. HMB is the top driver of iron-deficiency anemia; also let users self-flag "this disrupts my life."

**Symptoms & mood (DAILY, customizable)** — ship default physical (cramps most common ~67%, headache, bloating, fatigue, etc.) and mood entries (irritability, anxiety, low mood, etc.), each with **severity**. Daily prospective logging across ≥2 cycles is the clinical standard for PMS/PMDD (DSM-5, ~3–8% of women) because retrospective memory is unreliable. This is clinically load-bearing.

**Ovulation & fertility** — `fertile_window` (~6 days: 5 pre-ovulation + ovulation day), `predicted_ovulation` (**range, not a point**), optional `bbt`/`cervical_mucus`/`lh_test` to tighten it. **Never market as contraception.**

**Cycle-difference annotations** — `cycle_note` + tags (stress, illness, travel, meds, sleep, weight, exercise). The single most-requested missing feature from ex-Flo users; lets prediction treat annotated cycles as outliers.

**Life-stage/context** — optional `age`, `hormonal_contraception` (withdrawal bleeds ≠ true menstruation). Adult mode first; adolescence/perimenopause/pregnancy modes are Tier 3.

**Derived analytics** — rolling average cycle length + SD, average duration/flow, current cycle day + phase, predicted next period **as a range with confidence**, trend flags vs FIGO normal ranges.

### B.3 THE HONESTY RULE (critical — do not violate)

Most apps draw a confident "ovulation = day 14." The science says that's wrong for most women. Wilcox et al. (2000, *BMJ*, 696 cycles): only **~10%** of women with regular 28-day cycles ovulated on day 14; ovulation ranged **day 10–22**; in only **~30%** of women does the fertile window fall entirely within clinically-predicted calendar days. Therefore:
- Calendar-only ovulation prediction is a **rough estimate** — present as a **probability window with visible confidence**, never a fixed day.
- Logging a body signal (BBT, cervical mucus, LH) tightens the estimate — say so, and explain why calendar math alone is weak.
- Same principle for period prediction: show a **shaded date range**, wider for irregular/sparse data, with a plain-language reason. This defuses the self-blame women reported when confident predictions were wrong.

> **`SCIENCE-FRAMEWORK.md` is the operational form of this rule.** It sets, per feature, the honest confidence to attach and the evidence grade behind it — including which topics (e.g. phase-based mood/energy "cycle syncing") are too weakly evidenced to state as fact and must be limited to reporting the user's own logged data. When in doubt about how confident a prediction or flag may sound, that file decides.

### B.4 Privacy architecture (this section IS the product)

- **At rest:** all health data in an encrypted Room DB (SQLCipher; Keystore-managed key).
- **In transit:** none for core features. No telemetry, remote config, or runtime CDN/font fetches (bundle assets). Adding `INTERNET` requires written justification.
- **Account:** none — fully anonymous out of the box.
- **Access control:** app lock (biometric or local PIN). Optional **duress PIN** (Tier 3) revealing decoy/empty data.
- **User data rights, built in:** export-everything to a local file; **true delete** (real irreversible wipe — the only airtight defense against subpoena/misuse is not holding the data); import from a prior export.
- **Why:** on-device-only storage eliminates the "company subpoenaed/breached/sells data" vector — the exact failure in the Flo/Meta litigation. This is a *safety* feature for a real subset of users.
- **Play compliance:** truthful privacy policy ("no collection, no sharing, on-device only"); honest (empty) Data Safety form; encryption + least privilege.

### B.5 FEATURES — tiered (full reasoning in report)

> For every feature below that predicts, flags, or scores, `SCIENCE-FRAMEWORK.md` specifies the algorithm approach, the honest accuracy target, and the evidence grade. Build those features to that spec.

**Tier 1 — MVP (don't ship without):**
1. Log period start/end + flow (one-tap from home).
2. **Honest period prediction** — next-period range on calendar + confidence.
3. **Customizable daily symptom + mood logging** with severity.
4. **Cycle statistics & trend charts** (the four vital-sign parameters).
5. **Local-first storage + app lock.**
6. **Well-timed reminders** (period lead-time, log nudge, optional pill).
7. **First-run plain-language privacy statement** + export/delete controls.

**Tier 2 — soon after:**
8. "Why was this cycle different?" annotations + outlier-aware prediction.
9. Ovulation/fertile window as a probability window w/ optional BBT/mucus/LH.
10. **Doctor-ready summary export** (PDF/CSV) — a first-class button.
11. **Gentle "worth mentioning to a doctor" flags** when a FIGO parameter drifts out of range (non-diagnostic, with a "why").
12. Phase awareness.

**Tier 3 — later/optional:** evidence-based educational content; life-stage modes; Health Connect auto temp/HR; tampon/cup change timer; widget/themes; **duress PIN**; privacy-guarded partner sharing (off by default).

**EXCLUDED (the brand — never add):** any third-party analytics/ad/attribution SDK; default cloud storage or mandatory accounts; selling/sharing/"anonymized" brokering; fake-precise day-14 ovulation; marketing as contraception; condescending copy or forced pink-only aesthetics; dark-pattern paywalls/upsells.

### B.6 Display & UX **[most of this is JUDGMENT — validate with users]**

> Full specification in `UX-UI-GUIDE.md` (evidence-grounded): navigation architecture, the non-negotiable accessibility floor, the theming/personalization system, and the aesthetics↔utility balance. The points below are the summary; build to that file.

1. **Home = "what's happening now,"** calm and glanceable: cycle day, phase, **days-until-next-period as a range**, one-tap logging. Not a wall of charts.
2. **Prediction as confidence, not false precision** — shaded band; wider + explained for irregular users.
3. **One-tap first, depth on demand** (progressive disclosure); never force long forms.
4. **Insights tab** = the "understand my body" payoff: four vital-sign trend charts, correlations, non-diagnostic flags that each explain *why* and end with "consider a clinician."
5. **Doctor summary = a first-class button**, not buried.
6. **Neutral/respectful/accessible:** default theme that isn't pink-only; gender-neutral copy; high contrast, large tap targets, screen-reader labels, scalable text. **First-run privacy screen in human words:** *"Your data stays on this phone. No account. No ads. No tracking. Export or delete everything anytime."*

### B.7 Clinical constants (single source of truth — reference in code)

```
CYCLE_LENGTH_NORMAL_MIN_DAYS      = 24     // FIGO
CYCLE_LENGTH_NORMAL_MAX_DAYS      = 38     // FIGO
BLEEDING_DURATION_NORMAL_MAX_DAYS = 8      // FIGO ("prolonged" if exceeded)
CYCLE_IRREGULARITY_VARIATION_DAYS = 7-9    // FIGO 2018, age-banded [document exact choice]
FLOW_VOLUME_NORMAL_MIN_ML         = 5      // StatPearls
FLOW_VOLUME_NORMAL_MAX_ML         = 80     // StatPearls (HMB above, or if QoL-impairing)
FERTILE_WINDOW_LENGTH_DAYS        = 6      // 5 pre-ovulation + ovulation day (Wilcox/Dunson)
EGG_VIABILITY_HOURS               = 12-24
SPERM_VIABILITY_DAYS_MAX          = 5
OVULATION_DAY_IS_FIXED            = FALSE  // Wilcox 2000: day 10-22; ~10% ovulate on d14
PMDD_DIAGNOSIS_MIN_CYCLES_LOGGED  = 2      // DSM-5 / DRSP: prospective daily rating, >=2 cycles
```

**Provenance:** ACOG Committee Opinion 651; FIGO Systems 1 & 2 / PALM-COEIN (Munro et al., 2018) + StatPearls *Abnormal Uterine Bleeding* (2025); Wilcox, Dunson & Baird, *BMJ* (2000); DSM-5 PMDD / DRSP (StatPearls 2023, AAFP 2016). Full sources + confidence levels in `RESEARCH-REPORT-laymans.md`.

> **Refinements & primary-study calibration:** `SCIENCE-FRAMEWORK.md` §3 and §9 refine these constants against large-scale primary studies. In particular it resolves the open `CYCLE_IRREGULARITY_VARIATION_DAYS` choice above — **age-banded: ≤9 days (ages 18–25), ≤7 days (ages 26–41)** per FIGO 2018, defaulting to ≤7 if age is unknown — and adds population-distribution values (mean cycle 29.3 d; luteal 12.4 d *with spread*, so do **not** hardcode a 14-day luteal phase) that the prediction engine should calibrate against. Use `SCIENCE-FRAMEWORK.md` for the per-feature accuracy math; use this block for the fixed clinical thresholds.

### B.8 Developer identity & package ID (TODO before first release)

- **App display name:** `Sable`.
- **Android package ID (`applicationId`):** must be globally unique and **permanent** (cannot change after publishing). Format: `com.<developer-or-dba>.sable`. **RESOLVED (2026-07):** set to **`com.hxxp.sable`** (developer "hxxp" — GitHub `hxxp-rhys`, domain hxxp.io), confirmed by the human; the whole codebase (applicationId + namespace + Kotlin package) was renamed off the old `com.example.sable` placeholder. Still changeable until the first store upload — **re-confirm before publishing**, as it is permanent thereafter.
- **Developer/publisher name** for the Play listing and "developed by" copy is **not yet decided** (independent developer weighing a DBA vs. a new LLC). This choice affects the package ID and store account — confirm with the human before locking either. This is a business/legal decision outside code scope; do not assume one.
- Reminder: name-clearance (TESS + stores + common-law) per the top-of-file status block must be resolved before brand/marketing spend.

---

## PART C — BUILD PHASES (checkpoint roadmap)

Each phase = a set of checkpoints. Apply A.2–A.4 (plan → implement → dual-validate → after-report → gate) to every checkpoint.

**Phase 1 — Foundation**
- 1.1 Data model + encrypted Room DB + §7 constants as documented named constants.
- 1.2 Unit-test scaffolding for logic (prediction, normal-range flagging).
- 1.3 **Data-integrity foundation (Part F): `exportSchema=true` + committed schema JSONs; migration framework wired (no destructive fallback in release); existence-guarded, non-auth-bound key creation; backup rules excluding the encrypted DB + key; `MigrationTestHelper` harness. Establish this in Phase 1 so every later schema change inherits safe migration from day one.**

**Phase 2 — Core logging & calendar**
- 2.1 Period logging (start/end/flow), one-tap home entry.
- 2.2 Calendar view with logged history.

**Phase 3 — Prediction engine (honesty-critical)**
- 3.1 On-device prediction: next-period **range + confidence**; unit-tested against irregular/sparse/single-cycle cases. **Implement per `SCIENCE-FRAMEWORK.md` §1 (robust central estimate + user-SD-derived confidence band; downweight annotated outlier cycles; ~1.5–2 day RMSE target for regular users — do not imply better).**
- 3.2 Render prediction as a shaded band with plain-language confidence.

**Phase 4 — Symptoms & mood**
- 4.1 Customizable daily symptom/mood logging with severity.
- 4.2 Defaults + add/hide/rename.

**Phase 5 — Privacy & data rights**
- 5.1 App lock (biometric/PIN).
- 5.2 First-run privacy screen.
- 5.3 Export (encrypted archive) / true-delete / import.

**Phase 6 — Insights**
- 6.1 Four vital-sign trend charts.
- 6.2 Non-diagnostic flags (with "why" + clinician nudge).

**Phase 7 — Reminders**
- 7.1 Period lead-time, log nudge, optional pill reminder (all local).

**Phase 8 — Tier 2**
- 8.1 Cycle-note annotations + outlier-aware prediction.
- 8.2 Fertility window w/ optional BBT/mucus/LH.
- 8.3 Doctor-summary export (PDF/CSV).

**Phase 9 — Tier 3 (as prioritized).**

**Per-checkpoint gate:** implement → unit-test the logic (real results) → dual-validate (A.3) → after-report (A.4) → confirm "Ready for next checkpoint: YES" before proceeding.

---

## PART D — GUARDRAIL QUICK-REFERENCE (check before every change)

1. No network calls / SDKs / accounts for core features. **[privacy thesis]**
2. No location permission, ever. Minimum permissions; justify any addition in writing.
3. No health data in logs, URLs, or query strings.
4. Predictions = ranges + confidence. Never false precision. **[honesty rule]**
5. App never diagnoses; every flag ends with "consider talking to a clinician."
6. The four FIGO parameters must always be computable and chartable.
7. Daily symptom logging stays daily + customizable.
8. Clinical values come only from §7 named constants — no magic numbers.
9. Weak-evidence design (cycle-syncing, phase-cognition claims) = optional framing, marked **[WEAK EVIDENCE]**, never presented as medical fact.
10. Every change: deep reasoning + dual validation + structured after-report. Complete reads only.
11. **All persisted data encrypted at rest (AES-256 via SQLCipher, Keystore-wrapped key).** No plaintext health data ever written to disk, cache, temp files, logs, or unencrypted exports. **[Part E hard rule]**
12. **Every change must keep the app conformant to OWASP MASVS (targeting MASA verification).** If a change would introduce a MASVS violation, stop and surface it. **[Part E hard rule]**
13. **No update may delete, corrupt, or orphan user data.** Explicit Room migration for every schema change; **`fallbackToDestructiveMigration()` is banned in release**; migration tests must prove rows survive. **[Part F hard rule]**
14. **Never invalidate or overwrite the DB encryption key.** The data key is not auth/biometric-bound (those get wiped on lock-screen/biometric changes) and is never regenerated over an existing one. **[Part F hard rule]**

---

## PART E — HARD RULE: SECURITY STANDARD & COMPLIANCE (MANDATORY, NON-NEGOTIABLE)

> This is a **hard rule**, at the same level of authority as the privacy thesis (§B.0) and the honesty rule (§B.3). It cannot be relaxed by a feature request. If any task would violate it, STOP and surface the conflict (per A.0 rule 6). Every change is dual-validated (A.3) against this section by the privacy/guardrail agent.

### E.1 The mandate (one sentence)

**Sable MUST be built and maintained in conformance with the OWASP Mobile Application Security Verification Standard (MASVS), verified through the App Defense Alliance's MASA program, with all persisted data encrypted at rest using AES-256 (SQLCipher) under a hardware-backed (Android Keystore, StrongBox-when-available) key.**

### E.2 Why these two standards (rationale — so the choice isn't cargo-culted)

- **OWASP MASVS + MASA is the *right-sized, meaningful* certification for this app.** It is mobile-specific (unlike SOC 2 / ISO 27001, which are organization-level programs aimed at cloud/enterprise vendors and are expensive and ill-fitting for a solo-dev, no-backend app). MASA is **operated by the App Defense Alliance and recognized by Google**: a passing app earns an **"Independent security review" badge shown in the Play Store Data safety section** — a real, user-visible, third-party-validated trust signal that directly supports Sable's privacy positioning. MASVS covers exactly Sable's risk surface: **MASVS-STORAGE** (data at rest), **MASVS-CRYPTO** (key management), **MASVS-AUTH**, **MASVS-NETWORK**, **MASVS-PLATFORM**, **MASVS-CODE**, **MASVS-RESILIENCE**.
- **Two assurance levels exist — target both in sequence.** **MASA AL1** is a self-assessment (APK scan + questionnaire against testable MASVS-L1 requirements), ~US$500, low effort — do this **first, pre-launch**. **MASA AL2** is a full independent lab evaluation (static + dynamic analysis by a Google-authorized lab, e.g. DEKRA/NowSecure), ~US$3–6K, and is what yields the public "Independent security review" badge — target this **once the app is stable/launched**. Certification is **valid one year**; recertification and periodic lab spot-checks apply (90-day window to fix findings or lose certification). Budget and calendar for annual renewal.
- **Encryption at rest is not just hygiene — it is the legal mechanism that keeps Sable out of a federal breach-reporting regime.** Sable is a direct-to-consumer health app **not covered by HIPAA** (HIPAA binds covered entities — providers, plans, clearinghouses — not consumer apps). Instead the relevant regime is the **FTC Health Breach Notification Rule (HBNR)** (16 CFR Part 318, amended 2024), which explicitly covers fertility/period apps. The HBNR triggers breach-notification duties only for **"unsecured"** PHR-identifiable data — HHS defines "unsecured" as **not encrypted** to standard. Therefore: **if every byte of health data is strongly encrypted at rest and nothing is held server-side, a lost/stolen/rooted device exposes only *secured* data, which is outside the HBNR's notification trigger.** Encryption is what makes the local-first, no-collection promise legally robust, not merely a marketing claim (this is the exact failure mode — unsecured sharing/holding — behind the Flo/FTC and GoodRx/Easy Healthcare actions). *(This is engineering rationale, not legal advice; confirm specifics with counsel before making public compliance claims.)*

### E.3 Concrete requirements the code MUST satisfy

**Encryption & keys (MASVS-STORAGE / MASVS-CRYPTO):**
1. All health/PII persisted **only** in the SQLCipher-encrypted Room DB (AES-256). No health data in plaintext `SharedPreferences`, files, cache, temp, WAL left unprotected, logs, `Logcat`, crash traces, analytics, or screenshots/thumbnails.
2. SQLCipher key is a **CSPRNG-generated 256-bit key**, wrapped by an **Android Keystore** key; prefer **StrongBox** (`setIsStrongBoxBacked(true)`) with graceful fallback to TEE on `StrongBoxUnavailableException`. Verify hardware backing via `KeyInfo.isInsideSecureHardware` where feasible.
3. **Never** hardcode keys/passphrases, commit them, derive them from stable device identifiers, or use predictable obfuscation. User-passphrase tiers use **Argon2id** (preferred) or high-iteration PBKDF2-HMAC-SHA256 + per-user random salt.
4. Use only vetted primitives (AES-GCM for app-level crypto, `AES/GCM/NoPadding`; randomized IVs; no ECB; no home-rolled crypto). Support key rotation and the app-level "true delete" (destroy key material → data unrecoverable).

**Network (MASVS-NETWORK):** Core app makes **no network calls** (see §B.0/§4). *If* any network path is ever added (must be explicitly approved), it is **TLS 1.2+ only**, modern cipher suites, correct certificate validation, no cleartext (`android:usesCleartextTraffic="false"`), consider pinning. No health data in URLs/query strings ever.

**Platform & code (MASVS-PLATFORM / MASVS-CODE / MASVS-RESILIENCE):** Minimum permissions (no location, ever); release builds strip debug artifacts and are not debuggable; no exported components leaking data; input from intents/URIs validated; dependencies kept patched; `allowBackup` disabled (or scoped so encrypted data can't be extracted via ADB backup); FLAG_SECURE on sensitive screens as appropriate.

**Process:** Maintain the **OWASP MAS Checklist** as a living artifact in the repo; keep the app continuously conformant (not a one-time push) so recertification and lab spot-checks pass.

### E.4 Verification & self-check (part of every after-report)

The dual-validation privacy/guardrail agent (A.3 Pass 2) explicitly checks each change against E.3 and records in the after-report: any new persisted field (is it inside the encrypted DB?), any new permission, any network path, any potential plaintext leak (log/cache/temp/backup), and any MASVS control affected. A change that cannot satisfy E.1–E.3 is not "done" — it is blocked and surfaced to the human.

### E.5 Scope / honesty note

Conformance is buildable by the developer; **certification is granted by a third party** (MASA authorized lab) against evidence. Claude Code's job is to make and keep the app **fully MASVS-conformant and audit-ready** so that MASA AL1 (self) and AL2 (lab) can be passed — not to claim the badge before it is earned. Do not state or imply Sable "is MASA certified" in code, copy, or store listing until the assessment is actually passed.

---

## PART F — HARD RULE: DATA INTEGRITY ACROSS UPDATES (MANDATORY, NON-NEGOTIABLE)

> **Hard rule, same authority as Part E and the privacy thesis.** The user's logged data is often *irreplaceable* — years of cycle history that cannot be reconstructed. **An app update must never delete, corrupt, or lose user data.** If any task risks violating this, STOP and surface it (A.0 rule 6). The dual-validation privacy/guardrail pass (A.3 Pass 2) explicitly checks every DB-touching or key-touching change against this section.

### F.1 The mandate (one sentence)

**Every Sable release must preserve 100% of existing user data across the update: the encrypted database migrates losslessly, the encryption key survives, and no code path can silently wipe or orphan the user's history.**

### F.2 The two silent data-loss vectors (understand these — they cause "my data vanished after an update")

Loss doesn't only mean deleting rows. For an encrypted, local-first app there are **two** ways an update destroys data, and the second is non-obvious:
1. **Schema wipe** — a schema change ships without a migration path, and Room recreates the DB empty.
2. **Key loss** — the SQLCipher DB file survives, but the Keystore key that decrypts it is gone or invalidated. The ciphertext is now permanently unreadable — *functionally identical to deletion.* This is the subtle one; guard it as hard as the schema.

### F.3 Schema migrations — the rules (Room)

- **`fallbackToDestructiveMigration()` and all its variants are BANNED in production builds.** This method **permanently deletes all data** when a migration path is missing — it is the single most common cause of update data loss. It may appear **only** behind a debug/`BuildConfig.DEBUG` guard, never in a release path. A release build containing an unguarded destructive-migration fallback is a release blocker.
- **Every schema change ships an explicit `Migration(from, to)`.** Adding/removing/renaming a table or column, changing a type — all require a written migration. Bump `version` in `@Database` on every schema change.
- **`exportSchema = true`** (Gradle `room.schemaLocation`), and the generated versioned schema JSON files are **committed to version control**. They are the record Room and the migration tests rely on; losing them breaks safe migration.
- **AutoMigration** may be used for changes it supports; supply an `AutoMigrationSpec` where Room needs disambiguation (deletes/renames). Anything AutoMigration can't express gets a hand-written `Migration`.
- **Migrations are forward-only and additive-preferred.** Prefer adding nullable columns / new tables over destructive reshaping. If data must be transformed, do it *within* the migration (read old → write new) so nothing is dropped.
- **No migration is "done" without a `MigrationTestHelper` instrumentation test** that creates the DB at version N with real rows, runs the migration to N+1, and asserts the rows survive intact (not just that the schema validates). Test every step *and* the full chain (1→N). See F.6.

### F.4 Encryption-key survival — the rules (this is what makes it work with SQLCipher)

The key architecture (B.1/Part E) must be configured so ordinary user actions and app updates **cannot** invalidate the DB key:
- **The DB-wrapping Keystore key MUST NOT require user authentication.** Do **not** set `setUserAuthenticationRequired(true)` on the key that wraps the SQLCipher key. Per OWASP MASTG, auth-bound keys are **permanently invalidated when the user disables/changes the secure lock screen**, and biometric-bound keys are invalidated on new fingerprint/face enrollment. Binding the *database* key to auth means a user changing their PIN or adding a fingerprint would irreversibly lose their entire history. **App-lock is enforced separately** (a distinct mechanism — biometric/PIN gate in the UI, or a separate auth-bound key that protects *only* an app-lock secret, never the data key).
- **Do not set `setInvalidatedByBiometricEnrollment(true)` on the data key** (it must not be biometric-bound at all, per above).
- **The Keystore-wrapped key persists across app updates** (same package + same signing identity → same app sandbox → Keystore entries and the app's files survive an update). This is why F.5 (stable signing) is part of the rule.
- **Key generation is one-time and idempotent:** generate the wrapped key only if it doesn't already exist; **never regenerate/overwrite an existing data key** on launch or update (overwriting it orphans the existing DB). Guard creation behind an existence check.
- **Never migrate the key to new parameters destructively.** If the key scheme must change (e.g. add StrongBox later), do it as a *re-wrap* (decrypt the small key under the old wrapper, re-encrypt under the new) — never by discarding the key that can still open the DB.

### F.5 Backup, reinstall, and device-transfer behavior (decide it deliberately — don't inherit defaults)

Android Auto Backup is **on by default** and backs up the databases directory (the SQLCipher file) to Google Drive — but the Keystore key is **non-exportable and is *not* backed up**. So a cloud-restored DB would be **undecryptable** (key missing) *and* cloud-syncing health data violates Sable's privacy thesis. Therefore:
- **Disable cloud auto-backup of the encrypted database and the key.** Ship a `dataExtractionRules` (Android 12+) **and** a legacy `fullBackupContent` rules file (Android 11-) that **exclude** the Sable DB, its journal/WAL, and any key material from `<cloud-backup>`. (Either exclude those specific artifacts or disable cloud backup for the app.) This is consistent with "on-device only, no cloud."
- **The sanctioned cross-device / new-phone path is the user-controlled encrypted export/import** (already in B.4/B.5): the user exports a passphrase-encrypted archive (key derived via Argon2id from *their* passphrase — portable, unlike the Keystore key) and imports it on the new device. This is the airtight, privacy-preserving way to move data, and it must exist before the app is positioned as safe across device changes.
- **Optionally allow encrypted device-to-device (D2D) transfer**, where data moves directly between devices without going to Google's servers — but only if it can carry the data safely; the default-safe choice is to rely on the encrypted export/import above and not depend on D2D.
- **Reinstall reality (document in-app):** because the key lives in the Keystore and true-delete is a feature, uninstalling the app (or clearing its data) removes the key and the DB — data is **gone** unless the user made an encrypted export. The UI must make this clear ("your data lives only on this device — make an encrypted backup before you reinstall or switch phones") so a user never *assumes* cloud safety that (by privacy design) doesn't exist. Honest non-loss means telling the user where the only copy is.

### F.6 Release gate — every release must pass this before shipping

Treat as a hard checklist (part of the after-report for any DB/key change and any release):
- [ ] No unguarded destructive-migration fallback anywhere in a release path.
- [ ] `version` bumped and an explicit `Migration`/verified `AutoMigration` exists for every schema change since the last release.
- [ ] Schema JSONs exported and committed.
- [ ] `MigrationTestHelper` test proves **data survives** (rows present + correct) for each new step and the full 1→N chain, on an **encrypted** (SQLCipher) test DB.
- [ ] Data key is **not** auth-bound / not biometric-bound; key-creation is existence-guarded (no overwrite on update).
- [ ] Backup rules exclude the encrypted DB + key from cloud backup; encrypted export/import verified working (round-trip: export → wipe → import → data identical).
- [ ] Manual upgrade test: install previous release, add data, install new release **over it** (not fresh), confirm 100% of data present and decryptable.
- [ ] A pre-migration safety copy of the DB file is made before a migration runs, and restored if the migration throws (fail safe, not fail lossy).

### F.7 Honesty note

"Never lose data" is achievable *on-device* with the above, but it is not the same as "cloud-backed." By privacy design the only copy lives on the device plus whatever encrypted exports the user makes. The rule is therefore two-sided: (1) engineer migrations + key handling so an **update** never loses data (fully in Sable's control), and (2) be **honest in the UI** that device loss/reset/reinstall without an export means the data is gone — because pretending otherwise would be the real betrayal of trust. Don't claim cloud safety Sable deliberately doesn't provide.
