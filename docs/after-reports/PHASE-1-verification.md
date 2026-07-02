# After-Report — Phase 1 (Verification / Toolchain Bring-Up)

_Follow-on to `PHASE-1-foundation.md`. That report authored the foundation on a machine with **no
Android SDK/Gradle/git** — nothing had been compiled or tested. This session provisioned the toolchain
(Android SDK + Gradle in `tools/`, git, Android Studio's emulator) and **brought the foundation up to a
real, green build**. Produced per CLAUDE.md A.4._

## What changed (files)

Build configuration only — **no product logic (`src/main`) was modified.** Changes were required to
make AGP 9 / the current toolchain actually compile the Phase-1 code:

- `gradle/libs.versions.toml` — KSP `2.4.0-2.0.2` (non-existent) → **`2.2.10-2.0.2`**; Kotlin `2.4.0` →
  **`2.2.10`** (= AGP 9.2.0's bundled KGP); removed the `kotlin-android` plugin alias (AGP 9 built-in
  Kotlin); marked the previously-`[VERIFY]` AndroidX/test pins `[VERIFIED-BY-BUILD]`.
- `build.gradle.kts` + `app/build.gradle.kts` — removed the `org.jetbrains.kotlin.android` plugin
  (AGP 9.0+ built-in Kotlin makes it an error); added a `constraints {}` block forcing
  `kotlinx-serialization-core` to **strictly 1.8.1** (Room 2.8.4's `room-migration` needs 1.8.1).
- `gradle.properties` — added `android.disallowKotlinSourceSets=false` (AGP-sanctioned flag so KSP can
  register generated sources under built-in Kotlin).
- `app/src/main/res/xml/backup_rules.xml` — legacy rule now excludes the whole `database` domain (parity
  with `data_extraction_rules.xml`; covers the `.premigration.bak` sidecar). _(From Pass-2 finding.)_
- Generated + now committed: `app/schemas/com.example.sable.data.db.SableDatabase/1.json`, the Gradle
  wrapper (`gradlew`, `gradlew.bat`, `gradle/wrapper/gradle-wrapper.jar`), `gradle/gradle-daemon-jvm.properties` (pins daemon JDK 21).
- `.gitignore` — exclude `tools/` (multi-GB local SDK/Gradle) and `.claude/scheduled_tasks.lock`.
- `docs/BUILD_SETUP.md` — rewritten to reflect the now-compiled/tested reality + exact toolchain + commands.
- `local.properties` (gitignored) — created with `sdk.dir`.

## Reasoning summary (key decisions)

The Phase-1 pins were bleeding-edge and internally inconsistent with AGP 9's new built-in-Kotlin model.
Rather than fight it with buildscript overrides, we aligned the whole Kotlin toolchain to the exact
versions AGP 9.2.0 is built and tested against (KGP 2.2.10 → Compose plugin 2.2.10 → KSP 2.2.10-2.0.2) —
the conservative, matched-set choice consistent with the project's own philosophy (it chose Room 2.8.4
over the 1-day-old 3.0.0). See the deliberation section for the alternatives weighed.

## Constants / guardrails touched

No clinical constants changed. Guardrails re-verified green by the dual pass: #1 no network/SDK/account,
#2 zero permissions, #3 no health data in logs/URLs, #8 constants-only, #11 encryption at rest, #12
MASVS, #13 no destructive migration, #14 key never invalidated/overwritten. Part F.5 backup-exclusion
strengthened (legacy rule parity).

## Tests — REAL results (executed this session)

- **JVM unit (`:app:testDebugUnitTest`): 18/18 PASS** — `ClinicalConstantsTest` 6, `CycleCalculationsTest` 12. 0 failures/errors/skipped.
- **Instrumentation (`:app:connectedDebugAndroidTest`) on an API-36 emulator: 4/4 PASS** (timestamp 2026-07-02T04:57:03) —
  `SableDatabaseEncryptionTest.encryptedRoundTrip_persistsAcrossReopen_andIsNotPlaintext`,
  `DatabaseKeyManagerTest.firstRun_createsKey_andIsExistenceGuarded`,
  `DatabaseKeyManagerTest.existingDbButNoKeyMaterial_failsSafe_doesNotReKey`,
  `SableMigrationTest.createV1EncryptedSchema_validates`.
- **`:app:assembleDebug`: BUILD SUCCESSFUL** → `app-debug.apk` (19.4 MB). Clean Kotlin compile (no `w:`/`e:`).

## Validation Pass 1 (logic) — PASS

Independent agent, complete reads. Hand-re-derived all 18 unit-test expectations (correct); confirmed
constants match §B.7 + SCIENCE §3/§9; schema `1.json` matches all five entities' tables/columns/indices/
FKs; the four build-config changes are internally consistent (Kotlin 2.2.10 = Compose 2.2.10; KSP
Kotlin-part = 2.2.10) and carry no app-runtime risk (app has zero `@Serializable`/serialization usage, so
the 1.8.1 override touches only the test classpath). No bugs/off-by-ones/fake tests found.

## Validation Pass 2 (guardrail/privacy/MASVS/Part E/F) — PASS

Independent agent, complete reads + tree-wide grep. Confirmed: zero permissions; no network/telemetry
path (serialization-core adds none); no plaintext leak (no `Log`/`println` in `src/main`); SQLCipher
AES-256 + hardware-wrapped CSPRNG key, non-auth/biometric-bound, existence-guarded, fail-safe; no
destructive migration anywhere; backup exclusions correct; FLAG_SECURE; release not debuggable + minified.
Build-config changes are **security-neutral** (compile-time only; no effect on the shipped APK's posture).

## Disagreements between passes

None. Both returned PASS and converged. Pass 2's backup-rules parity note was applied immediately.

## Deliberation decisions (resolved autonomously per user instruction)

**Q1 — KSP version (pinned `2.4.0-2.0.2` did not resolve).**
- Options: (a) find the real KSP for Kotlin 2.4.0; (b) accept AGP's matched KSP.
- Finding: KSP left the coupled `<kotlin>-<ksp>` scheme at Kotlin 2.3.0 (independent 2.3.x line after).
- Decision: mooted by Q2 — aligned to Kotlin 2.2.10, whose matched KSP is **`2.2.10-2.0.2`** (verified on Maven Central; cited by the AGP 9 notes).

**Q2 — AGP 9 built-in Kotlin: force Kotlin 2.4.0 or adopt AGP's bundled 2.2.10?**
- Options: (a) force KGP 2.4.0 via buildscript classpath override + KSP 2.3.9 + Compose 2.4.0 (bleeding-edge; AGP docs have documented gaps for Compose/KSP on the override path; KSP 2.3.9 built against Kotlin 2.3.20); (b) adopt AGP 9.2.0's built-in Kotlin 2.2.10 and align Compose + KSP to it (AGP-tested matched set); (c) downgrade to AGP 8.x + the classic `kotlin-android` plugin (but AGP 8.x needs Gradle 8.x — not the installed Gradle 9.6.1).
- Decision: **(b)** — the matched, AGP-tested set (Kotlin/Compose 2.2.10 + KSP 2.2.10-2.0.2), verified against the AGP 9.2.0 POM. No feature needs Kotlin 2.4.0; a data-integrity foundation should not ride override-path bleeding edge.

**Q3 — Build JDK: Android Studio JBR 21 or Temurin JDK 25?**
- Options: (a) JBR 21 (AGP-preferred); (b) Temurin JDK 25 (only other JDK present).
- Finding: the JBR became transiently unusable mid-session (`jbr/lib/jvm.cfg` missing — Studio appeared to be repairing its runtime). AGP 9.2.0 **accepts JDK 25** (Gradle 9.6.1 supports JDK ≤ 26).
- Decision: **(b) Temurin JDK 25** for this session's runs; the committed `gradle-daemon-jvm.properties` pins the daemon to **JDK 21** for portable future builds. Both verified to produce green builds.

**Q4 — kotlinx-serialization mismatch (MigrationTestHelper `AbstractMethodError`).**
- Options: (a) downgrade Room's json to 1.7.3 (won't work — Room's serializers are compiled against 1.8.1); (b) force serialization-core **up to 1.8.1** to match json 1.8.1, overriding AGP's injected strict 1.7.3; (c) disable AGP consistent resolution.
- Decision: **(b)** — a direct consumer `strictly("1.8.1")` on `serialization-core` (in `app/build.gradle.kts`), which propagates to the test classpath via consistent resolution. 1.8.1 is backward compatible with 1.7.3; the migration test goes green with it and only with it.

## Open items / risks (carried forward)

1. **[Pass-1 note] `cycleLengthVariationDays` is unwindowed** — correct as a pure primitive, but the
   Phase-6 flagging caller MUST feed it a ~12-month reference window (FIGO/SCIENCE §3), or it will
   over-flag "irregular." Track for Phase 6.
2. **[Pass-1 note] `makeSafetyCopies` overwrites an existing `.premigration.bak`** — harmless at v1 (no
   migrations; Room wraps each migration in a transaction). Revisit when the first real `Migration` is authored (Phase 8).
3. **[Pass-2 note] True-delete (Phase 5) must also remove `sable.db.premigration.bak`** — housekeeping
   (it's ciphertext, unrecoverable once the key is destroyed).
4. **`applicationId` / developer identity / release signing** — reserved for the human (§B.8). Placeholder `com.example.sable` remains.
5. **git remote / push / production update** — no remote configured; store release is a §B.8 human gate.
6. **JBR health** — if Android Studio's JBR self-repairs, prefer it (JDK 21) over JDK 25 for builds.

## Ready for next checkpoint: YES (Phase 2 — Core logging & calendar)

The Foundation now compiles and is green (18 JVM + 4 instrumentation) on a real emulator, independently
dual-validated. The environment blockers from `PHASE-1-foundation.md` are cleared.
