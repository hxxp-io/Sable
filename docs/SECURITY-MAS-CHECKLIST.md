# Sable — OWASP MAS Checklist (living artifact)

> Maintained per CLAUDE.md **Part E.3 (process)**. This tracks Sable's conformance to the OWASP
> Mobile Application Security Verification Standard (MASVS), targeting **MASA AL1** (self-assessment,
> pre-launch) then **AL2** (independent lab, post-launch). Update it with every security-relevant
> change. **Certification is granted by a third party — do not claim the badge until earned (E.5).**
>
> Status key: ✅ implemented in code · 🟡 partial / needs verification on a build · 🔜 planned for a
> later phase · ⛔ N/A by design.
>
> **This file is the document a MASA AL1 submission is filed from. Every claim in it must be true of
> the code at the commit it sits on.** A previous revision asserted zero manifest permissions and a
> single exported component long after Health Connect had added two permissions and two exported
> entry points — an overstatement in an assurance artifact is worse than an admitted gap, because it
> is the one kind of error a lab finds immediately.

**Scope as of this revision:** the app has the encrypted data/crypto layer, logging + calendar,
insights + non-diagnostic flags, encrypted backup/restore, doctor-summary PDF export, opt-in
read-only Health Connect ingest, an in-app privacy policy, and true delete. **201 JVM unit tests**
green; instrumentation green on an API-36 emulator. Controls tied to unbuilt features (app lock,
reminders) are marked 🔜.

## MASVS-STORAGE — data at rest

| Control | Status | Notes |
|---|---|---|
| All health/PII only in the SQLCipher-encrypted Room DB (AES-256) | ✅ | `SableDatabase` opened solely via `SableDatabaseFactory` with SQLCipher `SupportOpenHelperFactory`. |
| No health data in plaintext prefs/files/cache/logs | ✅ | Only *ciphertext* (the wrapped DB key) is stored in prefs (`sable_key_wrap`); `sable_db_meta` holds an integer schema version only. No `Log`/`Logcat` of data anywhere. |
| Sanctioned plaintext export is user-initiated and disclosed | ✅ | The doctor-summary PDF is deliberately unencrypted so a clinician can open it. Written only via SAF after an explicit confirmation dialog that states the file "leaves Sable's protection"; deleted on any failure so a partial file cannot masquerade as a record. |
| DB + key excluded from cloud/ADB backup | ✅ | `allowBackup="false"` + `data_extraction_rules.xml` + `backup_rules.xml` exclude the whole `database` domain, plus the key and meta prefs (Part F.5). |
| Screenshots/thumbnails of sensitive UI blocked | ✅ | `FLAG_SECURE` on `MainActivity` (single-Activity, so all Compose screens are covered) **and** on `PermissionsRationaleActivity`. |
| Stale ciphertext copies are cleaned up | ✅ | `.premigration.bak` safety copies are swept on the next successful open, and removed by `DataWipe`. |
| True delete removes every artifact | ✅ | `DataWipe.wipeEverything` deletes `sable.db` + all `sable.db*` sidecars/backups, clears both preference files and their XML, and destroys the Keystore key. Reachable at Settings → Storage → Delete everything. |

## MASVS-CRYPTO — key management

| Control | Status | Notes |
|---|---|---|
| CSPRNG 256-bit DB key | ✅ | `SecureRandom` 32 bytes (`DatabaseKeyManager`). |
| Key wrapped by hardware-backed Keystore key (StrongBox→TEE) | ✅ | `setIsStrongBoxBacked(true)` on API 28+ with `StrongBoxUnavailableException`/`ProviderException` fallback to TEE. |
| Hardware backing verifiable | 🟡 | `isWrappingKeyHardwareBacked()` exists via `KeyInfo` (`securityLevel` on API 31+, else `isInsideSecureHardware`) but has **no production caller** — it is a diagnostic only. Emulators report software backing; confirm on real hardware. |
| DB key NOT auth/biometric-bound | ✅ | No `setUserAuthenticationRequired`/`setInvalidatedByBiometricEnrollment` on the wrapping key (Part F.4). |
| Key creation existence-guarded, never overwritten | ✅ | `getOrCreatePassphrase` creates only when absent; an existing DB with unrecoverable key material throws `DatabaseKeyUnrecoverableException` (fail-safe, never re-keys). |
| Key persisted durably before the DB is created | ✅ | The wrapped blob is written with `commit()`, not `apply()`; a failed write rolls back the half-state and refuses to create a database that could not be reopened. |
| Vetted primitives (AES-GCM, random IV, no ECB, no home-rolled) | ✅ | `AES/GCM/NoPadding`, cipher-generated 12-byte IV, 128-bit tag. |
| True-delete destroys key material | ✅ | `deleteKeyMaterial()` removes the Keystore entry + wrapped blob, and **is wired to a user-facing control** (previously dead code). |
| Strong KDF for the user-passphrase/export tier | ✅ | PBKDF2-HMAC-SHA256, **600 000 iterations** (OWASP 2023 floor), 16-byte random salt, AES-256-GCM. Part E.3 permits PBKDF2 with a high iteration count where Argon2id is impractical; Argon2 would add a native dependency (and a 16 KB-page-alignment obligation) for no gain at this iteration count. The iteration count travels in the envelope so it can be raised without breaking old backups. |
| Untrusted KDF parameters bounded | ✅ | An iteration count read from a backup file is range-checked, so a crafted file cannot hang the import. |

## MASVS-NETWORK

| Control | Status | Notes |
|---|---|---|
| Core app makes no network calls | ✅ | No `INTERNET` permission; no HTTP client anywhere. Health Connect is local IPC only. |
| No cleartext / TLS config if network ever added | ⛔ | N/A by design; adding one requires explicit approval + TLS 1.2+ (E.3). |
| No runtime asset/font fetches | ✅ | emoji2's `EmojiCompatInitializer` (which would query the GMS downloadable-fonts provider at startup) is removed via `tools:node="remove"`. |

## MASVS-PLATFORM

| Control | Status | Notes |
|---|---|---|
| Minimum permissions; no location ever | ✅ | **Two** permissions, both Health Connect READ: `READ_BASAL_BODY_TEMPERATURE`, `READ_SLEEP`. Opt-in, read-only, foreground-only (no `READ_HEALTH_DATA_IN_BACKGROUND`). No `INTERNET`, location, contacts, or `QUERY_ALL_PACKAGES`. The merged APK additionally carries one auto-injected app-private `signature`-protected permission (`…DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`, from AndroidX), which grants nothing to third parties. |
| Scoped package visibility | ✅ | A single-package `<queries>` entry for `com.google.android.apps.healthdata` — deliberately not `QUERY_ALL_PACKAGES`. |
| Exported components enumerated and safe | ✅ | **Three**, all required: (1) launcher `MainActivity`; (2) `PermissionsRationaleActivity` — Health Connect requires it exported so the rationale can be shown before a grant; it reads no intent extras and touches no database, rendering only bundled static text plus the privacy policy; (3) the `ViewPermissionUsageActivity` alias for the same screen on API 34+, guarded by the system `START_VIEW_PERMISSION_USAGE` permission. AndroidX's baseline `ProfileInstallReceiver` is exported but `DUMP`-gated (shell/system only). The Health Connect client library also contributes `HealthDataSdkService` to the merged manifest — 🟡 review its guard at AL2. |
| Backup scoped so encrypted data can't be ADB-extracted | ✅ | `allowBackup="false"` + exclusion rules. |
| Input from intents/URIs validated | ✅ | The only external inputs are SAF `Uri`s the user picks (backup import, PDF export, avatar). Imports are size-capped before allocation, parsed defensively, and applied inside a transaction that rolls back on any failure. |

## MASVS-CODE

| Control | Status | Notes |
|---|---|---|
| Release not debuggable, shrunk/obfuscated | ✅ | `isDebuggable=false`, `isMinifyEnabled=true`, `isShrinkResources=true`, ProGuard keep rules for SQLCipher JNI. |
| Release build is signed | 🟡 | A `signingConfig` now exists, fed from a gitignored `keystore.properties` or CI secrets, with `:app:verifyReleaseSigning` as the gate. **The upload key itself has not been generated** — see BUILD_SETUP.md §7. The previously committed keystore is burned and must not be used. |
| Debug and release separable on one device | ✅ | Debug carries `applicationIdSuffix=".debug"`, so the minified release build can be installed alongside and smoke-tested without destroying test data. |
| Dependencies pinned & patched | ✅ | Pinned via version catalog; reconciled and `[VERIFIED-BY-BUILD]` (BUILD_SETUP.md §2). |
| CI enforces the build | ✅ | `.github/workflows/ci.yml` runs assemble + unit tests + lint + `assembleRelease`, and instrumentation on API 26 and 36. Wrapper validation guards `gradle-wrapper.jar`. |

## MASVS-RESILIENCE

| Control | Status | Notes |
|---|---|---|
| No destructive DB fallback in release | ✅ | `fallbackToDestructiveMigration*()` never called (even in debug); explicit migrations only (Part F.3). |
| Pre-migration safety copy / fail-safe | ✅ | `SableDatabaseFactory` copies DB files before a migration and **restores before deleting** on failure, so an I/O error during rollback cannot leave the user with nothing. |
| Key loss degrades safely, not into a crash-loop | ✅ | `DatabaseKeyUnrecoverableException` is caught at startup and routed to a recovery screen that explains the loss honestly and offers erase-and-restart. |
| Backups survive schema bumps | ✅ | Import accepts any payload written for this schema **or older**, refusing only newer ones — an equality check previously made every existing backup unrestorable at the first schema bump. |

## Outstanding verification

- **STILL OUTSTANDING — real device:** confirm `KeyInfo` reports **hardware** backing (StrongBox/TEE)
  on target devices (emulators report software), and smoke-run a **signed minified** build (open DB →
  log → reopen → export → import) to confirm R8 did not strip a reflectively-loaded Room/SQLCipher
  class in practice. The `applicationIdSuffix` above is what makes this cheap; it has still not been
  performed, so the release variant remains unexecuted anywhere.
- **STILL OUTSTANDING — generate the real upload key** and enrol in Play App Signing (BUILD_SETUP.md §7).
- **Accepted residual:** `net.zetetic:sqlcipher-android`'s `SupportOpenHelperFactory` RETAINS the
  passphrase (it does not auto-clear). The raw key therefore stays resident in memory for the life of
  the open DB — inherent, since an encrypted DB cannot operate without its key in RAM. It is never
  written to disk or logged, and the true-delete flow kills the process, which clears it.
- **Not yet built (so not yet claimable):** app lock (biometric/PIN) and local reminders. App lock must
  use a SEPARATE auth-bound key protecting only the lock secret — never the DB data key (Part F.4).
- Re-run this checklist and the Part F.6 release gate before every release.
