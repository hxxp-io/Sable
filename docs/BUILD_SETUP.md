# Sable — Build & Test Setup

> **Status (2026-07-02): the project now COMPILES and its tests PASS on real hardware.** The Phase-1
> foundation — previously authored on a machine without the Android SDK and never compiled — was
> brought up on a fully-provisioned toolchain this session. Real results:
> - **JVM unit tests: 18/18 green** (`ClinicalConstantsTest` 6, `CycleCalculationsTest` 12) via `:app:testDebugUnitTest`.
> - **Instrumentation tests: 4/4 green** on an API-36 emulator via `:app:connectedDebugAndroidTest`
>   (`SableDatabaseEncryptionTest`, `DatabaseKeyManagerTest` ×2, `SableMigrationTest`).
> - **Room schema JSON generated + committed:** `app/schemas/com.hxxp.sable.data.db.SableDatabase/1.json`.

## 1. Toolchain on this machine

Everything lives under `tools/` (self-contained, not on PATH):

- **Android SDK** (`tools/android-sdk`): `cmdline-tools;latest` (rev 20.0), `platform-tools` (adb 37.0.0),
  `platforms;android-36`, `build-tools;36.0.0`, `emulator` (36.6.11), `system-images;android-36;google_apis;x86_64`.
- **Gradle 9.6.1** (`tools/gradle-9.6.1-all/gradle-9.6.1/bin/gradle.bat`) — required by AGP 9.x.
- **JDK for the build:** builds were run on **Temurin JDK 25** (`C:\Program Files\Eclipse Adoptium\jdk-25.0.3.9-hotspot`).
  AGP 9.2.0 accepts JDK 25 (Gradle 9.6.1 supports JDK ≤ 26). Android Studio's **JBR 21** is the
  preferred build JDK, but it was transiently missing `jbr/lib/jvm.cfg` during this session (Studio
  appeared to be repairing/updating its runtime), so JDK 25 was used. Either works.
- **git** 2.55; **Android Studio** (provides the JBR + IDE + emulator UI). Genymotion was dropped (paid).

`local.properties` (gitignored) points Gradle at the SDK:
```
sdk.dir=C:/Users/rhysf/Documents/GitHub/Sable/tools/android-sdk
```

## 2. Version reconciliation — what the `[VERIFY]` pins resolved to

The Phase-1 catalog had several unverified pins. Reconciled against live metadata + a real build:

- **AGP 9.0+ has BUILT-IN Kotlin.** The standalone `org.jetbrains.kotlin.android` plugin is **removed**
  (it errors: "no longer required … not compatible with the new DSL"). Removed from both build scripts.
- **Kotlin pinned to 2.2.10** = AGP 9.2.0's bundled KGP (from its POM `kotlin-gradle-plugin:2.2.10`).
  We align the whole Kotlin toolchain to this AGP-tested version rather than forcing a newer Kotlin via
  buildscript override (bleeding-edge; docs have gaps). Conservative, matched-set choice.
- **KSP `2.2.10-2.0.2`** (was a non-existent `2.4.0-2.0.2`). KSP kept the coupled `<kotlin>-<ksp>` scheme
  through Kotlin 2.2.x (it went independent at 2.3.0). `2.2.10-2.0.2` is exactly the KGP-matched KSP the
  AGP 9 notes cite.
- **`android.disallowKotlinSourceSets=false`** in `gradle.properties` — AGP-sanctioned flag so KSP can
  register its generated sources under built-in Kotlin (KSP uses the legacy `kotlin.sourceSets` DSL).
- **kotlinx-serialization-core forced to 1.8.1** (constraints block in `app/build.gradle.kts`). Room
  2.8.4's `room-migration` needs serialization 1.8.1; AGP built-in Kotlin injects a strict 1.7.3 that,
  via AGP consistent resolution, downgraded core to 1.7.3 while json stayed 1.8.1 → `AbstractMethodError`
  in `MigrationTestHelper`. The override aligns them. (This is why the migration test now passes.)
- **coreKtx 1.15.0, activityCompose 1.9.3, coroutines 1.9.0, androidx.test ext/core/runner** —
  all resolved and passed compile + tests → marked `[VERIFIED-BY-BUILD 2026-07-02]`.

## 3. Building & testing

Run with the bundled Gradle (avoids re-downloading a distribution) and an explicit JDK:
```bash
export JAVA_HOME="C:\\Program Files\\Eclipse Adoptium\\jdk-25.0.3.9-hotspot"   # or the Android Studio JBR
GRADLE="C:\\Users\\rhysf\\Documents\\GitHub\\Sable\\tools\\gradle-9.6.1-all\\gradle-9.6.1\\bin\\gradle.bat"

# JVM unit tests (pure clinical/cycle logic — no device):
"$GRADLE" :app:testDebugUnitTest

# Assemble debug APK:
"$GRADLE" :app:assembleDebug

# Instrumentation tests (encrypted DB, Keystore, SQLCipher native, MigrationTestHelper — needs a device):
"$GRADLE" :app:connectedDebugAndroidTest
```
The committed **wrapper** (`gradlew`/`gradlew.bat`) also works but downloads `gradle-9.6.1-bin` on first use.

## 4. Emulator (for instrumentation tests)

```bash
export ANDROID_SDK_ROOT="C:\\Users\\rhysf\\Documents\\GitHub\\Sable\\tools\\android-sdk"
SDK="$ANDROID_SDK_ROOT"
# One-time: create the AVD
"$SDK/cmdline-tools/latest/bin/avdmanager.bat" create avd -n sable_test \
    -k system-images;android-36;google_apis;x86_64 -d pixel
# Boot headless (WHPX acceleration; boots in ~30s on this machine):
"$SDK/emulator/emulator.exe" -avd sable_test -no-window -no-audio -no-boot-anim -no-snapshot -gpu swiftshader_indirect &
"$SDK/platform-tools/adb.exe" wait-for-device
# then run :app:connectedDebugAndroidTest
```
Note: the emulator has **no StrongBox** (`setIsStrongBoxBacked(true)` throws `StrongBoxUnavailableException`);
`DatabaseKeyManager` falls back to TEE — the instrumentation tests exercise that fallback and pass.

## 5. Room schema JSONs (Part F.3 — data integrity)

Room exports versioned schema JSONs to `app/schemas/<db-fqcn>/<version>.json` on compile. The v1 schema
(`app/schemas/com.hxxp.sable.data.db.SableDatabase/1.json`) is generated and **committed** — migrations
and `MigrationTestHelper` validate against it. `androidTest` reads them as assets (see `app/build.gradle.kts`).

## 6. Not yet done (blocked on human decisions — CLAUDE.md §B.8)

- **`applicationId`** — set to **`com.hxxp.sable`** (§B.8 `com.<developer>.sable`; developer "hxxp",
  confirmed 2026-07). Permanent **once published**; nothing is published yet so it's still changeable
  until the first store upload. The code namespace + Kotlin package have also been renamed to
  `com.hxxp.sable` (the `com.example.sable` placeholder is fully gone).
- **Release signing config** — still needed: create/secure a keystore, wire a **gitignored** signing
  config (the keystore is never committed) before any store upload.
- **git push / publish** — commits are on local `main` (`c9f5a92`, `2e133d8`). The GitHub repo
  `hxxp-rhys/Sable` is not published yet and GitHub Desktop's OAuth token isn't shared with the git CLI,
  so **push/publish must be done via GitHub Desktop ("Publish repository")** or by authenticating the CLI.
- **Launcher icon** — the committed adaptive icon is a discreet placeholder; the real brand icon is a design task.
