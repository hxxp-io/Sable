# UX-UI-GUIDE.md — Sable

> **Purpose.** This file is the UX/UI specification for Sable. It defines the navigation architecture, accessibility floor, theming/personalization system, and the aesthetics↔utility balance the app must hit. It is evidence-grounded (sources in §8) and written so Claude Code can implement directly against it.
>
> **Companion to** `CLAUDE.md` (this expands §B.1 stack, §B.6 Display & UX, and the §B.0.1 brand identity), `SCIENCE-FRAMEWORK.md` (how predictions/flags must *read* honestly — the UI must render those honestly), and `RESEARCH-REPORT-laymans.md` (why women want a calm, discreet, non-"shouting" tracker).
>
> **Evidence-grade key:** 🟢 well-established (platform guideline or multiple studies) · 🟡 reasonable/mixed · 🔴 thin (judgment call — validate with users). **Non-negotiable** items are marked; the rest is strong guidance.

---

## 0. The five UX principles that govern every screen

Derived from the research and Sable's privacy/honesty thesis. When a design choice is unclear, resolve it toward these.

1. **Minimal depth.** Every core task reachable in **≤2 taps** from the home screen. Flat top-level structure; progressive disclosure for anything advanced. **[🟢 — see §1, §3]**
2. **Glanceable first.** The home screen answers "what's happening now" at a glance; detail is on demand. Glanceability is the highest-severity failure point in health apps — do not bury the answer under charts. **[🟢 — §5]**
3. **One-tap logging.** The most frequent action (log period/flow/symptom) is a single tap from home. Logging friction is the main reason tracking lapses. **[🟢 — §3]**
4. **Aesthetics *and* utility — both, deliberately.** A visually calm, polished UI measurably raises both satisfaction *and* task performance — but good looks must never paper over a broken flow. Beauty is a feature; it is not a substitute for the flow working. **[🟢 — §6]**
5. **Accessible and discreet by default.** WCAG-compliant (contrast, target size, screen-reader, dynamic type) and visually non-"period-shouting" — the two are compatible and both are non-negotiable for Sable's audience (teens→perimenopause, some with disabilities). **[🟢 — §2, §4]**

---

## 1. Navigation architecture — minimal depth  → expands CLAUDE.md §B.6

**Decision: a Material 3 bottom navigation bar with 3–4 top-level destinations.** **[🟢 platform guideline]**

Material 3 guidance is explicit: a bottom navigation bar is for **3–5 top-level destinations of equal importance**; fewer than 3 → use tabs; more than 5 → tap targets crowd and you should use a drawer/rail instead. For a focused tracker, **3–4 is the sweet spot** — it keeps depth flat and every primary surface one tap away.

**Recommended destinations (start with 3, allow a 4th):**
1. **Today / Home** — glanceable now-state + one-tap logging (the default landing screen).
2. **Calendar** — logged history + predicted range on a month view.
3. **Insights** — the four vital-sign trends, correlations, and the non-diagnostic flags.
4. *(optional 4th)* **Settings/You** — theme selection, app lock, export/delete, privacy screen. If kept to 3 destinations, place Settings behind a top-app-bar icon instead.

**Rules (from the platform guidance):** **[🟢]**
- Each bottom-nav icon leads **directly to a destination** — never opens a menu or dialog.
- Destinations are **top-level and of equal importance**; use a **cross-fade** transition between them (not a lateral slide, which implies peer-sequence).
- Tapping the active destination scrolls it to top; the bar is **persistent** across primary screens.
- **Don't** combine bottom nav with tabs on the same content (creates transition confusion); if a screen needs sub-views (e.g. Insights → per-metric), use tabs *within* that screen only.
- Reserve a **FAB or a prominent home button** for the single most important action (log today) if one-tap logging isn't already surfaced on Home.

**Depth budget (non-negotiable):** Home → log = **1 tap**. Home → any top-level destination = **1 tap**. Any core task (log, see next-period range, open doctor export) = **≤2 taps**. Deeper flows (editing a past cycle, fertility body-signal entry) may go further but must be progressively disclosed, never front-loaded.

---

## 2. Accessibility floor (non-negotiable)  → satisfies CLAUDE.md §B.6 #6, §B.0.1

These are hard minimums, not aspirations. Sable's users span teens to perimenopause and include people with motor, vision, and cognitive disabilities.

**Touch targets** **[🟢 WCAG 2.2 SC 2.5.8 + Material]**
- Every interactive element ≥ **48×48dp** (Material/Android standard; WCAG 2.2 minimum is 24dp but 48 is the platform floor).
- In Compose, use `Modifier.minimumInteractiveComponentSize()` (or rely on Material components like `IconButton`, `Button`, `Checkbox`, which enforce it when their click handler is non-null). A visually 24dp icon is fine **if** its touch target is expanded to 48dp.
- Adjacent small targets: **≥8dp** spacing so their 48dp touch regions don't overlap.

**Contrast** **[🟢 WCAG 2.2 SC 1.4.3]**
- Body text ≥ **4.5:1** against its background; large text (≥18pt/24px, or 14pt bold) ≥ **3:1**.
- Never rely on faint placeholder or disabled-state text below these ratios (the single most common health-app contrast failure).
- Material 3's tonal `on*`-pairs (`onPrimary` on `primary`, etc.) are contrast-safe by construction — use them and never hand-pick foreground colors that break the pair.

**Screen reader (TalkBack)** **[🟢]**
- Every non-text interactive element has a meaningful `contentDescription`; decorative-only images pass `null`.
- Use semantic actions (`Modifier.semantics { onClick(label = "…") }`) so TalkBack announces *what an action does*, not a generic "button."
- Let Material components merge child semantics (icon+label announce as one) rather than fragmenting.

**Dynamic type & layout** **[🟢]**
- Respect the user's system font scale (sp units, no fixed-px text); layouts must not clip or truncate when text scales up. **Don't** shrink text to force single lines in navigation labels.
- Support both orientations and don't lose functionality at large font sizes.

**Motion & input** **[🟡]**
- Honor reduced-motion preferences; keep the cross-fade subtle.
- Support Android **predictive back** for modal surfaces.

**Verification:** run TalkBack and Accessibility Scanner on every screen before a phase is "done"; this is part of the dual-validation guardrail pass.

---

## 3. Core user flows (minimal, progressive)  → expands CLAUDE.md §B.6 #1–3

**Progressive disclosure** (Nielsen, the established pattern for low-error minimal-depth UIs): show the common thing immediately, reveal advanced options only on request. **[🟢]**

- **Log period (most frequent):** one tap from Home opens a fast log (start/end today by default, flow intensity optional). No mandatory long form. Advanced fields (clots, products, a "why different?" note) are disclosed behind a "more" affordance, never required.
- **See prediction:** the next-period **range + confidence** is *already on Home* — not a task the user has to initiate. (Ties to `SCIENCE-FRAMEWORK.md` §1 — always a range, width from the user's own variability.)
- **"How you're feeling" on Today and in the calendar's day sheet** (owner's decision, 2026-12): one line per category with what is logged and a square +, which opens that category's options in a dialog. Two taps instead of one, in exchange for a much shorter screen; the other tracker groups keep their open grids.
- **Daily symptom/mood log:** quick-add of a few defaults with severity; the full DRSP-style set (for the PMS/PMDD feature) is opt-in depth, not the default surface. (Ties to `SCIENCE-FRAMEWORK.md` §6 — prospective, whole-cycle.)
- **Doctor export:** a **first-class button** in Insights/Settings, not buried. **[🟢]**
- **Onboarding:** step-by-step progressive disclosure, minimal — lead with the **privacy statement in plain words** ("Your data stays on this phone. No account. No ads. No tracking. Export or delete anytime."), then the minimum to start logging. Don't gate the app behind a long setup.

**Anti-patterns (excluded):** mandatory account/onboarding walls; multi-screen forms for a single log; hiding the primary action; dark-pattern upsells (also excluded by `CLAUDE.md` brand rules).

---

## 4. Theming & personalization — easy to implement  → expands CLAUDE.md §B.1, §B.0.1

**Why this is genuinely low-effort:** Material 3 treats color as **semantic roles** (`primary`, `secondary`, `tertiary`, `surface`, `error`, + their `on*` pairs) rather than literal colors. The entire app references roles, never hex. A user-selectable theme is therefore just **swapping which `ColorScheme` object is passed to `MaterialTheme`**, driven by a stored preference — no per-screen changes. **[🟢]**

**Architecture (implement exactly this):**
- **Never hardcode `Color(0xFF…)` in UI code.** All color comes from `MaterialTheme.colorScheme.*` roles (and a small set of custom semantic tokens if needed, e.g. a "flag/attention" color, added via the theme, not inline). This is what makes theme-swapping trivial and keeps contrast safe.
- Define **named `ColorScheme`s** (light + dark for each) as data, e.g. a `data class` of role→Color or direct `lightColorScheme(...)`/`darkColorScheme(...)` builders. Generate them with the **Material Theme Builder** from Sable's warm-neutral seed so all roles + `on*` pairs are contrast-correct by construction.
- The app-level `SableTheme` composable selects the scheme:
  1. Read the user's **stored theme preference** (persisted in the encrypted store).
  2. Read light/dark via `isSystemInDarkTheme()` (or the user's explicit light/dark/system override).
  3. If preference = "Dynamic (Material You)" **and** `Build.VERSION.SDK_INT >= S` (Android 12+), use `dynamicLightColorScheme`/`dynamicDarkColorScheme(context)`; **else fall back** to a bundled static scheme. Always provide the static fallback so the app looks intentional on every device.
  4. Pass the chosen scheme to `MaterialTheme`. Done — the whole UI re-themes.

**Theme options to ship (all easy given the above):** **[🟢 mechanism / 🟡 exact set]**
- **Light / Dark / Follow-system** (the baseline expectation).
- **A small set of curated warm-neutral palettes** consistent with the brand (soft charcoal/greige + one warm accent — amber/terracotta/rose-gold; deliberately **not** forced pink). 3–5 curated options is plenty and keeps the picker glanceable.
- **Optional Dynamic Color (Material You)** on Android 12+, off by default if it fights the brand — offer it, don't force it.
- **Never force pink/floral** (brand rule). A genuinely neutral default is the ship default.

**Personalization is utility, not vanity:** chronic-tracking UX research finds customizability/personalization is a core driver of *sustained engagement* — so the theme picker earns its place, but keep it simple (a settings screen with a live preview), not a sprawling customizer.

**Accessibility guard on theming:** every shipped palette (including any custom token) must pass the §2 contrast ratios in both light and dark. Because roles carry `on*` pairs from the Theme Builder, this is mostly automatic — but verify, especially any custom "attention/flag" color used for the non-diagnostic flags.

---

## 5. Home screen & information architecture — glanceable  → expands CLAUDE.md §B.6 #1, #4

**Glanceability is the highest-leverage surface** — mHealth usability studies rank readability/glanceability among the most severe failure points, and it's where a tracker lives or dies. **[🟢]**

**Home = "what's happening now," calm, not a wall of charts:** **[🟢 principle / 🔴 exact layout — validate]**
- Top: current **cycle day + phase**, and **days-until-next-period as a labeled range with confidence** (never a false-precise single date — `SCIENCE-FRAMEWORK.md` §1/§B.3).
- Primary action: **one-tap log** (period/flow/symptom), visually prominent.
- Everything else is progressive: charts, history, fertility detail live one tap away in Calendar/Insights.

**Insights tab = the "understand my body" payoff (depth on demand):**
- The four FIGO vital-sign trends (frequency, regularity, duration, volume), the user's own logged correlations, and **non-diagnostic flags that each explain *why* and end with "consider mentioning to a clinician."** (Flag thresholds + honesty from `SCIENCE-FRAMEWORK.md` §4–§7.)
- **Honesty in the UI:** weakly-evidenced content (e.g. phase-based mood/energy) is shown only as the user's *own* logged pattern, never asserted as a universal fact (`SCIENCE-FRAMEWORK.md` §7). The UI must not manufacture certainty the science doesn't support.

**Notifications = discreet by default** (brand + privacy): a reminder must never reveal cycle status on a lock screen to onlookers. Generic wording; user-customizable. **[🟢 brand rule]**

---

## 6. The aesthetics↔utility balance — maximize both, honestly

This is the requirement's crux, and the evidence gives a clear, non-hand-wavy stance.

**Aesthetics have real, measured utility — build for beauty deliberately:**
- A controlled experiment (N=281) found a visually appealing app significantly raised **both perceived usability *and* objective task performance** (more questions answered correctly) versus an unaesthetic variant. So polish is not decoration — it improves how well people actually use the app. **[🟢 Perrig et al. 2023]**
- The **aesthetic-usability effect** (NN/g): users perceive good-looking interfaces as easier to use. Sable should earn that goodwill with a calm, cohesive, warm-neutral look. **[🟢]**

**But aesthetics must not mask broken flows — the hard caveat:**
- The same aesthetic-usability effect **hides real usability problems** and can suppress issue discovery in testing. So a pretty screen is never evidence the flow works. **[🟢 NN/g]**
- **"Aesthetic & minimalist design" is the single most-violated heuristic in mHealth apps (21% of found problems)** — meaning the common failure is *cluttered, non-minimal* health UIs. Minimalism here is a usability requirement, not a style preference. **[🟢]**

**Operational rule for Sable:** **maximize aesthetics *through* minimalism and clarity, and validate utility independently of how good it looks.** Concretely — a cohesive Material 3 look with the warm-neutral palette, generous spacing, one clear primary action per screen, restrained typography and color (color carries meaning, not noise); **and** every flow verified by task-based testing + the accessibility checks in §2, so beauty never hides a broken path. Aesthetics and utility are maximized together, not traded off — but when they genuinely conflict, **utility and accessibility win** (they're non-negotiable; the specific visual is judgment).

---

## 7. Implementation checklist (per screen, before "done")

- [ ] Reachable in ≤2 taps from Home; primary action one-tap. **[§0, §1]**
- [ ] All color via `MaterialTheme.colorScheme` roles — **zero raw hex** in UI code. **[§4]**
- [ ] All interactive targets ≥48dp (or `minimumInteractiveComponentSize()`), ≥8dp apart. **[§2]**
- [ ] Text/background contrast ≥4.5:1 (≥3:1 large); respects system font scale, no clipping. **[§2]**
- [ ] `contentDescription`/semantics on every interactive element; passes TalkBack + Accessibility Scanner. **[§2]**
- [ ] Works in light, dark, and every shipped palette (contrast re-checked in each). **[§4]**
- [ ] Predictions/flags render as ranges/non-diagnostic-with-why per `SCIENCE-FRAMEWORK.md`; no false precision, no unearned certainty. **[§5, §6]**
- [ ] Advanced options progressively disclosed, not front-loaded; no mandatory long forms. **[§3]**
- [ ] Notifications discreet (no cycle status on lock screen). **[§5]**
- [ ] Dual-validated (logic pass + accessibility/honesty pass) per `CLAUDE.md` A.3.

---

## 8. Sources (provenance)

**Navigation (platform guidelines — authoritative for Android)**
- Material 3 Navigation bar guidelines — m3.material.io/components/navigation-bar (3–5 destinations; equal importance; icons → destinations).
- Material Design "Understanding navigation" & Bottom navigation — m2.material.io / m1.material.io (3–5 rule; >5 → drawer; cross-fade; don't mix with tabs; active-tap scrolls to top).
- Material 3 Navigation rail guidelines — m3.material.io/components/navigation-rail (compact windows use a bottom bar).

**Accessibility (WCAG 2.2 + Android/Compose)**
- Android Developers — Minimum touch target size / Make apps more accessible / Compose accessibility & API defaults (48dp; `minimumInteractiveComponentSize()`; semantics).
- CVS Health *android-compose-accessibility-techniques* — MinimumTouchTargetSize (48dp target, 24dp spacing rule; WCAG SC 2.5.8/2.5.5 mapping).
- Android Accessibility Help — Touch target size (48dp ≈ 9mm; 8dp spacing).
- WCAG 2.2 SC 2.5.8 Target Size (Minimum, 24px, AA, Oct 2023); SC 1.4.3 Contrast (4.5:1 / 3:1) — via TetraLogical, TestParty, mobile-a11y guides.

**Theming (Material 3 in Compose)**
- Android Developers — Material Design 3 in Compose / Theming codelabs (semantic color roles; `isSystemInDarkTheme()`; `dynamicLight/DarkColorScheme`; static fallback; Material Theme Builder export; contrast-safe tonal palettes).
- Practitioner references (colorScheme role guide; tenant/runtime theme-switching; dynamic-theme setup) — corroborate the swap-a-ColorScheme pattern and "never hardcode hex."

**Aesthetics ↔ usability & health-app UX (studies)**
- Perrig, Ueffing, Opwis & Brühlmann, *Frontiers in Psychology* 2023 (N=281): aesthetics ↑ perceived usability **and** objective performance. **[T1]**
- Nielsen Norman Group — Aesthetic-Usability Effect (good looks perceived as usable; also masks real problems).
- mHealth usability heuristic evaluation of 36 apps — arXiv 2004.07044 (aesthetic/minimalist design = most-violated heuristic 21%; readability/glanceability high severity). **[T1]**
- "Tracking Chronic Diseases via Mobile Health Applications: Which UX Aspects Are Key?" — MDPI *Healthcare* 2025 / PMC12733319 (personalization & customizability drive sustained engagement). **[T1]**
- Nielsen — Progressive disclosure (established minimal-depth/low-error pattern).

*Grade key: 🟢 platform-guideline or multi-study established · 🟡 reasonable/mixed · 🔴 judgment (validate with users). [T1] = peer-reviewed study.*
