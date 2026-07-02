# After-Report — Phase 1 (Foundation)

_Checkpoints 1.1 (data model + encrypted Room DB + §7 constants), 1.2 (unit-test scaffolding),
1.3 (data-integrity foundation). Produced per CLAUDE.md A.4._

## What changed (files)

**New project — greenfield.** The repo previously contained only `.claude/` docs; this session created the Android app skeleton and the entire data/crypto foundation.

- **Build system:** `settings.gradle.kts`, root `build.gradle.kts`, `app/build.gradle.kts`, `gradle.properties`, `gradle/libs.versions.toml` (version catalog), `gradle/wrapper/gradle-wrapper.properties`, `app/proguard-rules.pro`, `.gitignore`.
- **Manifest & resources:** `AndroidManifest.xml` (zero permissions; `allowBackup=false`), backup-exclusion rules (`data_extraction_rules.xml` + legacy `backup_rules.xml`), `strings/colors/themes` (+ `values-night`), placeholder adaptive launcher icon.
- **Clinical constants (single source of truth):** `data/clinical/ClinicalConstants.kt` — §B.7 values + `SCIENCE-FRAMEWORK.md` §3/§9 refinements (age-banded regularity, no hardcoded 14-day luteal, PBAC screen thresholds), each with provenance + evidence grade.
- **Data model (Room v1):** entities `PeriodEntity`, `FlowLogEntity`, `SymptomDefinitionEntity`, `SymptomLogEntity`, `UserProfileEntity` (+ stable-code `Enums.kt`); DAOs `PeriodDao`, `FlowLogDao`, `SymptomDao`, `UserProfileDao`; `SableDatabase` (`exportSchema=true`).
- **Encryption & keys:** `data/crypto/DatabaseKeyManager.kt` (CSPRNG 256-bit key wrapped by a hardware-backed, non-auth-bound Keystore key; existence-guarded; true-delete) + `DatabaseKeyUnrecoverableException`.
- **Data-integrity core:** `data/db/SableDatabaseFactory.kt` (SQLCipher factory; **no destructive fallback**; pre-migration safety copy w/ rollback) + `data/db/migration/Migrations.kt` (registry + template).
- **Domain logic:** `domain/cycle/CycleCalculations.kt` (four FIGO vital-sign computations, pure/testable) + `domain/prediction/PeriodPredictionEngine.kt` (Phase-3 contract that forces range+confidence at the type level).
- **App shell:** `SableApplication.kt`, `ui/MainActivity.kt` (FLAG_SECURE placeholder).
- **Tests:** JVM `ClinicalConstantsTest`, `CycleCalculationsTest`; instrumentation `SableMigrationTest`, `SableDatabaseEncryptionTest`, `DatabaseKeyManagerTest`.
- **Docs (living artifacts):** `docs/BUILD_SETUP.md`, `docs/SECURITY-MAS-CHECKLIST.md`, this after-report.

## Reasoning summary (key decisions)

- **Dates as epoch-day Longs** (not instants) for calendar events — eliminates timezone/DST boundary bugs; audit timestamps use epoch-millis.
- **Enums persisted as stable Int codes** (append-only), never ordinals/names — refactor-proof storage (Part F).
- **Key architecture** exactly per Part E/F: wrapped key is StrongBox→TEE, never auth/biometric-bound, existence-guarded, and any unrecoverable-with-existing-DB state **fails safe** (throws) rather than re-keying.
- **Prediction contract encodes the honesty rule** structurally (range + confidence + reason; no point estimate).
- **No clinical magic numbers** — all thresholds reference `ClinicalConstants`.

## Constants / guardrails touched

- **§B.7 / SCIENCE §3/§9 constants:** cycle 24–38 d; duration ≤8 d (7-d alternate documented); age-banded regularity ≤9 (18–25) / ≤7 (26–41) / default ≤7; volume 5–80 mL; PBAC >100 screen, ≥150 anemia; fertile window 6 d; ovulation not fixed; luteal 12.4 d (not 14); PMDD ≥2 prospective cycles; DRSP 1–6.
- **Guardrails:** #1 no network/SDK/account ✅ · #2 no location/min permissions (zero declared) ✅ · #3 no health data in logs/URLs ✅ · #4 predictions = range+confidence ✅ (contract) · #6 four FIGO params computable ✅ · #8 constants-only ✅ · #11 encryption at rest ✅ · #12 MASVS ✅ (checklist) · #13 no destructive migration ✅ · #14 key never invalidated/overwritten ✅.

## Validation Pass 1 (logic) — PASS (with minor items, addressed)

Independent high-effort agent, complete reads. Re-derived unit-test expected values by hand (all correct); confirmed DAO SQL matches column/table names; constants align with SCIENCE §3/§9; key-manager and safety-copy logic sound. Minor items raised → all addressed or documented (see below).

## Validation Pass 2 (privacy/guardrail/MASVS/Part F) — PASS (one MAJOR, fixed)

Independent high-effort agent, complete reads + grep. Confirmed: no network/INTERNET/SDK; zero permissions; `allowBackup=false` + exclusion rules; SQLCipher AES-256 + hardware-wrapped CSPRNG key, non-auth-bound; only wrapped ciphertext persisted; true-delete; destructive fallback never called; pre-migration safety copy; FLAG_SECURE; honesty-rule contract.
- **MAJOR (fixed):** `DatabaseKeyManager.getOrCreatePassphrase` had a create-fresh branch that ignored `databaseFileExists`; a surviving-DB/lost-key edge case (Part F.2) could mint a new key and orphan data. **Fix:** key creation is now gated solely by `!databaseFileExists`; any existing-DB-without-recoverable-key state throws `DatabaseKeyUnrecoverableException`. Re-verified independently across all 8 state combinations — confirmed fixed, no regression.

## Build-consistency Pass 3 (compiler substitute) — PASS

Independent high-effort agent traced the full cross-file graph: manifest↔resource↔code references all resolve; namespace matches package folders; every `libs.*` alias exists; plugin/Room/KSP/Compose wiring coherent; Room indices/FKs reference column names correctly; `.gitignore` keeps `app/schemas/`. No confirmed hard build-breaker in cross-file references.

## Post-fix re-validation (independent, dual) — PASS / one accuracy fix

- **Logic:** PASS — MAJOR fix complete/correct, no regression; suggested a throw-path test (added: `DatabaseKeyManagerTest`).
- **Guardrail:** fetched the actual `sqlcipher-android` **v4.16.0 source** and proved my `clearPassphrase=true` doc claim was **false** (that API is on the old, deprecated artifact; the new `SupportOpenHelperFactory` never clears the passphrase). **Fix:** corrected the KDoc in `DatabaseKeyManager`, `SableDatabaseFactory`, `SableMigrationTest`, and the MAS checklist to state honestly that the key stays resident in memory for the life of the open DB (inherent), is never written to disk, and is not auto-cleared. This removed the "reopen hazard" note (it didn't apply to this artifact).

## Disagreements between passes

None substantive. The three passes converged; the guardrail re-check *strengthened* a claim (correcting a false doc statement) rather than contradicting another pass. Resolved by making the documentation truthful.

## Tests — authored, NOT yet executed (honest status)

**No test has been run and nothing has been compiled** — the authoring machine has **JDK 25 but no Android SDK, Gradle, git, or emulator**. Reporting them as "passing" would violate A.5. What exists:
- JVM logic tests (`ClinicalConstantsTest`, `CycleCalculationsTest`) — pure Kotlin, runnable via `:app:testDebugUnitTest` once the SDK is present; expected values were hand-verified by an independent agent.
- Instrumentation tests (`SableMigrationTest`, `SableDatabaseEncryptionTest`, `DatabaseKeyManagerTest`) — require a device/emulator (Keystore + SQLCipher native).

## Deliberation decisions (resolved autonomously per user instruction)

**Q1. Scope of "begin work" for this session?**
- Options: (a) attempt the whole 9-phase app; (b) build only Phase 1 Foundation, gated + validated; (c) analysis/plan only.
- Decision: **(b)** — the checkpoint-gated workflow forbids racing ahead unvalidated, and Phase 1 is a coherent, self-contained unit. Chose to deliver a complete, independently-validated Foundation.

**Q2. v1 schema scope — minimal core vs full Tier-1 schema?**
- Options: (a) periods+flow+profile only, add symptom tables later via a v1→v2 migration; (b) full Tier-1 schema (incl. symptom catalog/logs) at v1; (c) ship a demo v2 migration now.
- Decision: **(b)** — gives the MVP a coherent, auditable schema in one version and avoids hand-authoring migration SQL that cannot be compile-verified here (a wrong hand-migration is worse than none). The migration *framework* is fully wired for the future; the first real migration + its survival test are authored as a ready template.

**Q3. Room library line — 2.8.4 vs brand-new 3.0.0?**
- Options: (a) Room 3.0.0 (newest, KMP, released the day of this session); (b) Room 2.8.4 (mature, in maintenance).
- Decision: **(b)** — a data-integrity-critical foundation should not ride a one-day-old major release; revisit Room 3 after field time.

**Q4. Persisting the wrapped DB key in SharedPreferences — acceptable?**
- Options: (a) plain SharedPreferences (it's ciphertext); (b) EncryptedSharedPreferences/Jetpack Security; (c) a custom file.
- Decision: **(a)** — only the *wrapped* (AES-GCM ciphertext) key + IV are stored; the raw key never touches disk, and the blob is useless without the non-exportable Keystore key. Extra wrapping adds dependency/complexity for no security gain. Excluded from backup (Part F.5).

**Q5. FLAG_SECURE default-on vs off?**
- Options: (a) on by default (blocks screenshots/recents thumbnails of health data); (b) off; (c) user toggle now.
- Decision: **(a)** now (privacy-first, safety-critical audience), with a user toggle planned for a later phase. `[JUDGMENT]`.

**Q6. General symptom severity scale (1–4) vs DRSP (1–6)?**
- Options: (a) unify on 1–6; (b) 1–4 general + 1–6 for the dedicated PMDD tracker.
- Decision: **(b)** — severity is stored as a plain `Int`, so both fit without a schema change; keeps one-tap logging simple while preserving the clinically-required DRSP path. `[JUDGMENT]`.

## Open items / risks (carried forward)

1. **Nothing compiled/tested** — reconcile on an SDK-provisioned machine (see BUILD_SETUP.md).
2. **`[VERIFY]` version pins** (esp. the KSP `2.4.0-<suffix>`) — a wrong string is a hard resolution failure; verify first.
3. **`MigrationTestHelper` constructor** signature under Room 2.8.x KMP refactor — confirm at first instrumentation build (the String-classname + openFactory form is used; may need the Class-based form).
4. **`app/schemas/1.json`** and **gradle-wrapper.jar/gradlew** are generated on first build — commit `app/schemas/` afterward (Part F.3).
5. **`applicationId`/developer identity/signing** — reserved for the human (§B.8); do not finalize without confirmation.
6. **Placeholder launcher icon** — real brand icon is a design task (§B.0.1).

## Commit / push / production update — BLOCKED (surfaced, not bypassed)

The closing instruction asked to commit, push, and do a production update. Per A.0 rule 6 (surface, don't quietly relax a guardrail) and the honesty rule, these are **not possible/appropriate right now** and were not faked:
- **git not installed** and repo is not initialized → cannot commit.
- **No remote configured** → cannot push.
- **No Android SDK** → cannot build an APK/AAB → cannot do any store/production update.
- **`applicationId` + developer/publisher identity + release signing are explicit human decisions** (§B.8) → prerequisites for any production release are unmet by design.
- Nothing has been compiled or tested, so a production release would also violate the Part F.6 release gate.

**Recommended next steps for the human:** install Android Studio + SDK (API 36) + git; open the project (generates the Gradle wrapper); reconcile the `[VERIFY]` pins; run `:app:testDebugUnitTest` and `:app:connectedDebugAndroidTest`; commit (incl. generated `app/schemas/1.json`); then decide package ID / developer identity before any store work.

## Ready for next checkpoint: YES (Phase 2), CONDITIONAL

The Foundation is complete and independently dual-validated. Before Phase 2 code is trusted as "working," the project needs one real build on an SDK-equipped machine to compile, run the tests, and generate/commit the schema JSON — the only things this environment could not do.
