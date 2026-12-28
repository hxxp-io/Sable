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
- **Release signing config** — DONE (see §7). Still needed from the human: generate the real upload
  key and supply its credentials via a gitignored `keystore.properties`.
- **git push / publish** — commits are on local `main` (`c9f5a92`, `2e133d8`). The GitHub repo
  `hxxp-rhys/Sable` is not published yet and GitHub Desktop's OAuth token isn't shared with the git CLI,
  so **push/publish must be done via GitHub Desktop ("Publish repository")** or by authenticating the CLI.
- **Launcher icon** — the committed adaptive icon is a discreet placeholder; the real brand icon is a design task.


---

## 7. Release signing (Part E — no key material in version control)

### 7.1 The committed keystore is BURNED — do not use it

`keystore/sable-apk-keystore` (a PKCS#12 containing a private key) was committed in `072676a` and
remained tracked through `fde2494`, i.e. it exists in this repository's git history and on the
GitHub remote. It has now been **untracked** (`git rm --cached`) and `keystore/` is ignored
wholesale, but *untracking does not remove it from history*.

**Treat that key as compromised.** It must never be used to sign a published build:

- Generate a **fresh** upload key (below) before the first store upload.
- Do not reuse the old alias or password.
- **The repo has been public since December 2026, and the key is still in its history**, so anyone can download it.
  No published build was ever signed with it, so it can't be used to fake an update. That holds only while nobody
  signs with it. Purging it (`git filter-repo --path keystore/ --invert-paths`) needs a force-push and breaks
  every existing clone, so it is the owner's decision (see `TODO.md`). GitHub also keeps old commits reachable through
  pull request 1, so ask GitHub Support to remove those copies too.

Nothing in the repo records that key's alias, password, algorithm, or validity, but a password can be guessed, so
assume others can use it. There is nothing to lose by replacing it.

### 7.2 Generating the real upload key

Play App Signing means this key only ever signs *uploads*; Google holds the app signing key. Even so
it authenticates you to your own account — losing it means a Play support request.

```bash
keytool -genkeypair -v   -keystore keystore/sable-upload.jks -storetype PKCS12   -alias sable-upload -keyalg RSA -keysize 4096   -validity 10000   -dname "CN=<publisher name>, O=<publisher name>, C=GB"
```

`-validity 10000` (~27 years) clears Play's requirement that the key stay valid past 22 Oct 2033.
Back the file up somewhere that is **not** this repository.

### 7.3 Supplying the credentials

Local — create `keystore.properties` at the repo root (gitignored; copy `keystore.properties.example`):

```properties
storeFile=keystore/sable-upload.jks
storePassword=…
keyAlias=sable-upload
keyPassword=…
```

CI — set `SABLE_KEYSTORE_FILE`, `SABLE_KEYSTORE_PASSWORD`, `SABLE_KEY_ALIAS`, `SABLE_KEY_PASSWORD`
as repository secrets. `app/build.gradle.kts` reads the properties file first, then the environment.

If neither is present the release build still succeeds but emits an **unsigned** artifact. That is
deliberate (so CI without secrets works), which is why there is a gate:

```bash
gradle :app:verifyReleaseSigning :app:bundleRelease
```

`verifyReleaseSigning` fails with an explanatory message when credentials are missing. Always run it
in the same invocation as `bundleRelease` when the output is intended for upload.

### 7.4 Verifying an artifact before upload

```bash
# The store-required artifact type is the App Bundle, not the APK:
gradle :app:verifyReleaseSigning :app:bundleRelease
# → app/build/outputs/bundle/release/app-release.aab

# Confirm the APK path is genuinely signed (v1+v2+v3):
"$ANDROID_SDK_ROOT/build-tools/36.0.0/apksigner.bat" verify --verbose --print-certs   app/build/outputs/apk/release/app-release.apk
```

### 7.5 Debug and release coexist

`debug` now carries `applicationIdSuffix = ".debug"` (and `versionNameSuffix = "-debug"`), so the
R8-minified release build installs **alongside** the debug app instead of requiring an uninstall.
This is what makes the Part F.6 release smoke-test (install release → log → kill → reopen → export)
cheap enough to actually perform. The demo-emulator skill installs `com.hxxp.sable.debug`.

### 7.6 Release verification performed (2026-08-29)

The Part F.6 gate item *"install the previous release, add data, install the new release over it"*
had never been attempted, because debug and release shared an `applicationId` — so verifying the
minified build cost the developer their entire test corpus. With `applicationIdSuffix = ".debug"`
that is no longer true, and the release variant has now been built, signed, installed and run for
the first time.

**How it was done** (reproducible; the key below is a THROWAWAY, never the upload key):

```bash
keytool -genkeypair -v -keystore keystore/sable-test-only.jks -storetype PKCS12 \
  -alias sable-test -keyalg RSA -keysize 4096 -validity 10000 \
  -storepass <local> -keypass <local> \
  -dname "CN=Sable Local Release Verification, O=DO NOT SHIP, C=GB"
# keystore.properties pointing at it (both paths are gitignored), then:
gradle :app:verifyReleaseSigning :app:assembleRelease :app:bundleRelease
```

**Results:**

| Check | Result |
|---|---|
| `verifyReleaseSigning` | passed |
| `app-release.aab` produced | **yes — the first App Bundle this project has ever built** |
| `apksigner verify` | Verifies; v2 ✅ v3 ✅; RSA 4096 |
| 16 KB page alignment (Play requirement for SDK 35+) | **all four 64-bit `.so` files report `p_align = 16384`** — `libsqlcipher.so` and `libandroidx.graphics.path.so` on arm64-v8a and x86_64 |
| Release APK installs alongside the debug build | yes (`com.hxxp.sable` + `com.hxxp.sable.debug`) |
| Minified build launches | yes — resumed, no `FATAL`, no `ClassNotFoundException`, no `UnsatisfiedLinkError` |
| SQLCipher native lib loads under R8 | yes — `nativeloader: Load …/lib/x86_64/libsqlcipher.so … ok` |
| Encrypted DB created by the minified build | yes — `sable.db` + `-wal` + `-shm` written |
| DB is genuinely ciphertext | yes — no `SQLite format 3` magic anywhere in the file |
| Raw key absent from disk | yes — `sable_key_wrap.xml` holds only a base64 GCM ciphertext + IV |

**Conclusion:** R8 does not strip anything Room or SQLCipher needs at runtime, and the ProGuard keep
rules in `app/proguard-rules.pro` are sufficient. This was the largest unverified risk in the project.

**The throwaway key and `keystore.properties` were deleted after the run**, deliberately: leaving
them in place would make a later `bundleRelease` silently produce an artifact signed by a
"DO NOT SHIP" certificate. `verifyReleaseSigning` therefore fails again until the real upload key is
generated per §7.2 — which is the honest state.

**Still outstanding:** the true over-the-top *upgrade* test (install release vN with data → install
vN+1 over it → confirm every row survives) needs two version codes and a real key, so it belongs to
the first genuine release. The encrypted `MigrationTestHelper` suite covers the 1→5 chain meanwhile.

---

## 8. Automatic tester releases (`.github/workflows/release.yml`)

When a pull request is merged into `main` and every check on the merged code passes, the workflow builds the
APK and publishes it under the repository's **Releases** as `v0.1.0-beta.<commits on main>`. Pushing straight
to `main` releases nothing by itself, but that code is part of the next release. GitHub runs the copy of the
workflow that is on `main`.

**It publishes the `beta` build**: the debug build's package (`com.hxxp.sable.debug`) and signing key, so it
updates the app testers have, but not debuggable. The build stops if the APK carries any other key: phones
refuse such an update, and uninstalling first erases the tester's data. The real release build waits for the upload key (section 7.2) and
for testers to move over with Backup & restore.

**One-time setup.** The key goes in the repository secret `SABLE_BETA_KEYSTORE_B64`. From PowerShell on the PC
that has it:

```powershell
[Convert]::ToBase64String([IO.File]::ReadAllBytes("$env:USERPROFILE\.android\debug.keystore")) | gh secret set SABLE_BETA_KEYSTORE_B64 --repo hxxp-io/Sable
```

Treat that file as a real key: its password is Android's well-known default, so whoever has the file can sign an
update that testers' phones accept. Anyone who can push to the repository can use the secret in a workflow.

**If a release fails**, nothing is published. For a missing secret or an outage, use *Re-run failed jobs* on that
Release run. A re-run builds the same commit with the same workflow, so any other fix needs a new pull request,
which gets its own release. A build older than the newest release is never published.

**The version number is the commit count**, so rewriting `main`'s history can lower it. If that is ever done, add
an offset to the count in the workflow, or no release will go out until the count catches up.

**Before merging**, do the Part F.6 upgrade test: the workflow checks the key and version, and CI tests the
database migrations, but neither installs the new APK over the last one.

**The repository is public**, so anyone can download from its Releases. The README and the wiki send people there.

**Local builds have version code 1**, and Android won't install them over a released one. On a test device, build
with a higher number instead: `gradle :app:assembleDebug -PsableVersionCode=9999`. Never send that APK to a
tester: they couldn't install any later release without uninstalling, which erases their data.
