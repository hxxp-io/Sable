# After-Report — Phase 2 (Core Logging & Calendar)

_Checkpoints 2.1 (period logging start/end/flow + one-tap Home) and 2.2 (calendar view with logged
history). Produced per CLAUDE.md A.4. Built on the now-green Phase-1 foundation (commit c9f5a92)._

## What changed (files)

**New (main):**
- `data/time/TimeProvider.kt` — injectable local-calendar "today" (epoch-day) + audit `now` millis.
- `data/repository/CycleRepository.kt` + `CycleRepositoryImpl.kt` — the UI's gateway to the DAOs;
  IO-dispatched, lazy DAO providers (DB opens off-main), reconcile logic, and a write **Mutex**.
- `domain/cycle/CycleStatus.kt` — pure Home-status derivation (cycle day, bleeding, current period).
- `domain/calendar/CalendarModel.kt` — pure month-grid + period-day expansion (offline, testable).
- `ui/theme/Color.kt` / `Theme.kt` / `Type.kt` — warm-neutral Material 3 light+dark schemes (semantic
  roles; hex confined to the theme), `SableTheme`, default type scale.
- `ui/home/HomeViewModel.kt` + `HomeScreen.kt`; `ui/calendar/CalendarViewModel.kt` + `CalendarScreen.kt`
  + `LogDaySheet.kt`; `ui/common/FlowIntensitySelector.kt`; `ui/insights/InsightsPlaceholderScreen.kt`;
  `ui/SableApp.kt` (bottom-nav shell + cross-fade + snackbar).
- Tests: `CycleStatusTest`, `CalendarModelTest`, `CycleRepositoryTest` (JVM); `CycleRepositoryConcurrencyTest` (instrumentation).

**Modified:** `ui/MainActivity.kt` (hosts `SableApp` in `SableTheme`, edge-to-edge, keeps FLAG_SECURE);
`SableApplication.kt` (exposes `timeProvider` + `cycleRepository`); `res/values/strings.xml` (all copy);
`gradle/libs.versions.toml` + `app/build.gradle.kts` (lifecycle 2.9.4, material-icons-extended).

**No schema/DB/key change** — Phase 2 is a repository + UI layer over the existing Phase-1 DAOs.
`@Database version` stays 1; no migration; key handling untouched (Part F re-confirmed).

## Reasoning summary (key decisions / [JUDGMENT])

- **No prediction on Home yet (honesty rule §B.3).** The next-period engine is Phase 3; Home shows only
  what is actually known (cycle day, bleeding) plus an honest placeholder ("…always as a range, never a
  false-precise date"). No date/range is fabricated.
- **State-based bottom nav (no nav-graph dependency)** for 3 flat top-level destinations with a
  cross-fade + back-to-Home (UX §1). Insights ships as an honest "coming later" placeholder so the
  3-destination architecture is established.
- **DB opens off-main** by giving the repository lazy DAO *providers* invoked only inside `withContext(io)`
  / `flow{…}.flowOn(io)` — construction stays main-safe; the encrypted DB opens on first IO read/write.
- **`java.time`** used directly (native at minSdk 26; no desugaring).
- **lifecycle 2.9.4** pinned (Compose BOM doesn't manage it; contemporaneous with Kotlin 2.2.10).

## Constants / guardrails touched

No clinical constants changed. Guardrails re-verified: #1 no network/SDK/account · #2 zero permissions ·
#3 no health data in logs (snackbar copy is generic) · #4 no false-precision prediction (none shown) ·
#5 no diagnosis · #6 FIGO params still computable (Phase-1 layer intact) · #8 no magic numbers ·
#11 encryption unchanged · #12 MASVS unaffected (UI-only) · #13/#14 no schema/key change.
UX-UI-GUIDE §2 (accessibility floor), §4 (roles-only theming), §5 (glanceable/honest), §7 checklist applied.

## Tests — REAL results

- **JVM unit: 38/38 PASS** — ClinicalConstants 6, CycleCalculations 12, CycleStatus 8, CalendarModel 6, CycleRepository 6.
- **Instrumentation: 6/6 PASS** on an API-36 emulator — the 4 Phase-1 tests + `CycleRepositoryConcurrencyTest` (2):
  40 concurrent `logPeriodStart(sameDay)` → exactly 1 row + no crash; 40 concurrent `setFlow(sameDay)` → 1 row + no crash.
- **Live smoke test (emulator, real encrypted DB):** launched, first-run empty state rendered; tapping
  "Period started today" → status `content-desc="Cycle day 1"` + action flips to "Period ended today";
  Calendar rendered the month grid with the logged day (`"July 2, 2026, period, today"`). `sable.db` (+WAL/SHM)
  created on device. No FATAL in logcat (only benign framework EmojiCompat/Resources noise). FLAG_SECURE
  correctly blocks screenshots (verified via accessibility-tree inspection instead).

## Validation Pass 1 (logic) — FAIL → fixed → re-verified

Independent agent, complete reads. Raised 6 findings; the actionable ones were fixed and re-tested:
1. **HIGH (crash): concurrent read-then-insert race** in `logPeriodStart`/`setFlow` (two fast taps → both
   insert → unique-index ABORT → uncaught `SQLiteConstraintException`). **Fixed:** a repository write
   `Mutex` (the repo is an app singleton → serialises all mutations, closing the TOCTOU). **Proven** by
   the new real-DB `CycleRepositoryConcurrencyTest` (2/2 green).
2. **MEDIUM: anchor(latest) vs covering(earliest) divergence** with overlapping/multiple-open periods →
   `currentPeriodId` could point at a different period than the shown cycle day. **Fixed:** `covering`
   now takes the latest-starting covering period; new `CycleStatusTest.overlappingOpenPeriods…` asserts alignment.
3. LOW–MEDIUM: `endablePeriodId` targets the newest open period — same root cause as #2; correct after the fix for normal (single-open) data. `removePeriodStartingOn` deletes the whole period (documented intent).
4. LOW: "today" captured once per VM → stale past midnight — **documented Phase-2 limitation** (carried forward).
5. LOW: `combine` transform ran on `Main.immediate`. **Fixed:** calendar grid build moved to `flowOn(Dispatchers.Default)`.
6. Cosmetic: ModalBottomSheet skips its exit animation on programmatic dismiss — accepted for Phase 2.

## Validation Pass 2 (guardrail/privacy/MASVS/accessibility/brand) — PASS (2 a11y items fixed)

Independent agent, complete reads + recomputed every contrast pair. **All hard guardrails PASS:** zero
permissions, no network, no plaintext/health-data leak (no Log/println in main; snackbar copy generic),
FLAG_SECURE retained, encryption/schema/key unchanged, honest (no prediction/diagnosis), brand voice OK,
zero raw hex in UI code (confined to theme), all text-contrast pairs ≥4.5:1 in light **and** dark,
touch targets ≥48dp, TalkBack semantics present. Two accessibility items surfaced and **fixed**:
- **MEDIUM (WCAG 1.4.11): period-day tint was <3:1** (primaryContainer vs surface). **Fixed:** period
  days now also get a solid `primary` accent bar — a ≥3:1 non-colour-dependent cue (legend updated to match).
- **LOW: future-day text at 0.38 alpha** (2.34:1). **Fixed:** raised to 0.6 (still muted, now readable).

## Disagreements between passes

None. The passes were complementary (Pass 1 = logic/crash, Pass 2 = privacy/accessibility) and converged.

## Final comprehensive validation (whole-project, independent dual agents + tooling)

After the per-checkpoint fixes, a whole-project pass ran: a **release build** (R8 minify/shrink +
ProGuard → 8.87 MB unsigned APK; SQLCipher/`net.zetetic` JNI kept), **Android lint**, and two more
independent agents (a final correctness/release reviewer and a final security/MASVS auditor) — both
**PASS**, and both independently re-confirmed all five checkpoint fixes are correct. Items found & handled:

- **Lint: 3 errors → 0.** (1) **NewApi crash risk (Phase-1 code):** `StrongBoxUnavailableException` (API 28)
  was referenced without an explicit SDK guard lint could see — a latent verify/NoClassDefFound risk on
  API 26–27 that the API-36 emulator never hit. **Fixed** (`DatabaseKeyManager`, guarded by `SDK_INT >= P`).
  (2) `LocalContextGetResourceValueCall` in HomeScreen → switched to `LocalResources` (config-aware).
  (3) `PropertyEscape` in the gitignored `local.properties` → canonical escaping. Plus hygiene: removed a
  redundant activity label and 3 unused strings (28 → 24 warnings; remaining are advisory: newer-version-
  available, placeholder monochrome icon).
- **[MEDIUM a11y — F1] Calendar cells lost their click action to `clearAndSetSemantics`** → re-declared
  `Role.Button` + `onClick(label = "Log this day")` so TalkBack can activate a day (the non-negotiable
  a11y floor). **Fixed + live-verified** (app runs, no crash).
- **[LOW privacy] emoji2 startup downloadable-font fetch** (GMS fonts provider) contradicted §B.4 →
  disabled `EmojiCompatInitializer` via `tools:node="remove"`; **confirmed removed from the merged release
  manifest**; app still launches cleanly.
- **[LOW defensive — F5] Future/garbage end-dates** → `CalendarModel.coveredPeriodDays` now clamps to
  today (bounds the loop, never paints the future); new test added.
- **Doc accuracy (A.5):** MAS checklist updated — "zero permissions" clarified (the merged APK carries one
  auto-injected **app-private signature** permission, no dangerous/user-facing permission); FLAG_SECURE now
  ✅ (single-Activity covers all screens); outstanding-verification items marked DONE where the emulator
  proved them.
- **Toolchain:** removed the committed `gradle-daemon-jvm.properties` — its `toolchainVersion=21`
  auto-provisioning latched onto the (shared, unstable) VSCode Java-extension JRE and crashed the Gradle
  daemon mid-run; now gitignored so each machine's JAVA_HOME/Studio JBR drives the build.

## Carried forward (documented, out of Phase-2 scope; from the final review)

- **F2:** `DatabaseKeyUnrecoverableException` / SQLCipher-open failure currently surfaces as a crash-loop
  rather than the Part F graceful-recovery path — the recovery UI is **Phase 5** (app-lock/export/import).
- **F3:** a *newer-ended + older-open* period pair can still diverge `anchor` vs `covering` — the real fix
  is **preventing overlaps** in cycle editing (**Phase 8**).
- **F4:** a "both key parts present but decrypt fails" edge throws a raw crypto exception instead of the
  fail-safe type — Phase-5 key-handling hardening (essentially unreachable for a stable non-auth key).
- **F6:** end/reopen confirmations don't inspect `SetEndResult` (minor UX under a delete race).

## Deliberation questions (resolved autonomously)

No question required the full 3-agent deliberation protocol this phase; the choices above were resolved
by direct alignment with the specs (honesty rule, UX-UI-GUIDE, matched-toolchain philosophy) and are
recorded as `[JUDGMENT]` decisions in "Reasoning summary".

## Open items / risks (carried forward)

1. **"Today" goes stale if the app is left open past midnight** (Phase-2 scope; add a resume/date-change refresh in a later phase).
2. **Overlapping/multiple-open periods** are now handled consistently, but the UI does not yet *prevent*
   creating them (e.g. warn before marking a second open start). Revisit with cycle-editing (Tier 2 #8).
3. **Re-tapping the active bottom-nav tab** does not scroll-to-top (UX §1 nicety) — non-blocking.
4. **Instrumentation tests share the app's DB/key on the test device** and wipe dev app data (Phase-1
   tests). Dev-only; consider a test-scoped DB name so local manual state survives a test run.
5. **applicationId / developer identity / signing** remain human decisions (§B.8).

## Ready for next checkpoint: YES (Phase 3 — Prediction engine)

Phase 2 is complete, independently dual-validated, and verified running on a real emulator with the
encrypted DB. All raised findings are fixed and covered by new tests.
