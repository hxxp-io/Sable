# Sable — OWASP MAS Checklist (living artifact)

> Maintained per CLAUDE.md **Part E.3 (process)**. This tracks Sable's conformance to the OWASP
> Mobile Application Security Verification Standard (MASVS), targeting **MASA AL1** (self-assessment,
> pre-launch) then **AL2** (independent lab, post-launch). Update it with every security-relevant
> change. **Certification is granted by a third party — do not claim the badge until earned (E.5).**
>
> Status key: ✅ implemented in code · 🟡 partial / needs verification on a build · 🔜 planned for a
> later phase · ⛔ N/A by design.
>
> Scope note: as of **Phase 2 (Core logging & calendar)** the app has the encrypted data/crypto layer
> plus a real logging + calendar UI (MVVM/Compose). The whole suite (18→**37 JVM** + **6 instrumentation**)
> and lint (0 errors) are green on an API-36 emulator, and the app was smoke-verified running. Controls
> tied to later features (auth/app-lock, export, doctor summary, insights/flags) are marked 🔜.

## MASVS-STORAGE — data at rest

| Control | Status | Notes |
|---|---|---|
| All health/PII only in the SQLCipher-encrypted Room DB (AES-256) | ✅ | `SableDatabase` opened solely via `SableDatabaseFactory` with SQLCipher `SupportOpenHelperFactory`. No other persistence of health data. |
| No health data in plaintext prefs/files/cache/logs | ✅ | Only *ciphertext* (wrapped DB key) is stored in prefs (`sable_key_wrap`). No `Log`/`Logcat` of data anywhere. |
| DB + key excluded from cloud/ADB backup | ✅ | `allowBackup="false"` + `data_extraction_rules.xml` + `backup_rules.xml` exclude DB, WAL/SHM, key & meta prefs (Part F.5). |
| Screenshots/thumbnails of sensitive UI blocked | ✅ | `FLAG_SECURE` set on `MainActivity`. The app is single-Activity (all Compose screens live under it), so every screen is covered; a user-facing toggle is a later phase. |

## MASVS-CRYPTO — key management

| Control | Status | Notes |
|---|---|---|
| CSPRNG 256-bit DB key | ✅ | `SecureRandom` 32 bytes (`DatabaseKeyManager`). |
| Key wrapped by hardware-backed Keystore key (StrongBox→TEE) | ✅ | `setIsStrongBoxBacked(true)` on API 28+ with `StrongBoxUnavailableException`/`ProviderException` fallback to TEE. |
| Hardware backing verifiable | ✅ | `isWrappingKeyHardwareBacked()` via `KeyInfo` (`securityLevel` on API 31+, else `isInsideSecureHardware`). |
| DB key NOT auth/biometric-bound | ✅ | No `setUserAuthenticationRequired`/`setInvalidatedByBiometricEnrollment` on the wrapping key (Part F.4). |
| Key creation existence-guarded, never overwritten | ✅ | `getOrCreatePassphrase` creates only when absent; inconsistent state with an existing DB throws `DatabaseKeyUnrecoverableException` (fail-safe). |
| Vetted primitives (AES-GCM, random IV, no ECB, no home-rolled) | ✅ | `AES/GCM/NoPadding`, cipher-generated 12-byte IV, 128-bit tag. |
| True-delete destroys key material | ✅ | `deleteKeyMaterial()` removes Keystore entry + wrapped blob. |
| Argon2id for user-passphrase/export tier | 🔜 | Phase 5 (export) — `argon2kt` planned; verify `.so` 16 KB-page alignment. |

## MASVS-NETWORK

| Control | Status | Notes |
|---|---|---|
| Core app makes no network calls | ✅ | No `INTERNET` permission; no HTTP client anywhere. |
| No cleartext / TLS config if network ever added | ⛔ | N/A by design; if ever added it requires explicit approval + TLS 1.2+ (E.3). |

## MASVS-PLATFORM

| Control | Status | Notes |
|---|---|---|
| Minimum permissions; no location ever | ✅ | The **source** manifest declares **zero** permissions. The **merged APK** contains only one auto-injected, app-private **`signature`-protected** permission (`…DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`, from AndroidX `RECEIVER_NOT_EXPORTED`); it grants nothing to third parties. No `INTERNET`, location, contacts, or `QUERY_ALL_PACKAGES`. |
| No exported components leaking data | ✅ | Only the launcher `MainActivity` is exported (required). AndroidX baseline `ProfileInstallReceiver` is exported but `android.permission.DUMP`-gated (shell/system only) and handles no app data. |
| No runtime asset/font fetches (§B.4) | ✅ | emoji2's `EmojiCompatInitializer` (which would query the GMS downloadable-fonts provider at startup) is disabled via `tools:node="remove"`; the app makes no outbound font/CDN request. |
| Backup scoped so encrypted data can't be ADB-extracted | ✅ | `allowBackup="false"` + exclusion rules. |
| Input from intents/URIs validated | 🔜 | No intent/URI inputs yet; enforce as import/deep-links are added. |

## MASVS-CODE

| Control | Status | Notes |
|---|---|---|
| Release not debuggable, shrunk/obfuscated | ✅ | `isDebuggable=false`, `isMinifyEnabled=true`, `isShrinkResources=true`, ProGuard rules. |
| Dependencies pinned & patched | ✅ | Pinned via version catalog; all pins reconciled + `[VERIFIED-BY-BUILD]` (BUILD_SETUP.md §2). Lint flags newer-version-available (advisory) — review each release. |

## MASVS-RESILIENCE

| Control | Status | Notes |
|---|---|---|
| No destructive DB fallback in release | ✅ | `fallbackToDestructiveMigration*()` never called (even in debug); explicit migrations only (Part F.3). |
| Pre-migration safety copy / fail-safe | ✅ | `SableDatabaseFactory` copies DB files before a migration and restores on failure (Part F.6). |

## Outstanding verification (do on a real build/device)

- **DONE (emulator, API 36, 2026-07):** `SableDatabaseEncryptionTest`, `DatabaseKeyManagerTest`, and
  `SableMigrationTest` all pass — the DB file is not plaintext SQLite, rows survive close/reopen, the key
  is existence-guarded, and an existing-DB-with-missing-key fails safe. `CycleRepositoryConcurrencyTest`
  also proves the write path is race-free.
- **STILL OUTSTANDING — real device:** confirm `KeyInfo` reports **hardware** backing (StrongBox/TEE) on
  target devices (emulators report software), and do one smoke-run of a **signed minified** build (open
  DB → log → reopen) to confirm R8 didn't strip a reflectively-loaded Room/SQLCipher class in practice.
- Confirm the `net.zetetic:sqlcipher-android` `SupportOpenHelperFactory` behaviour: it RETAINS the
  passphrase (does not auto-clear it). Accepted residual: the raw key stays resident in memory for
  the life of the open DB (inherent — an encrypted DB cannot operate without its key in RAM); it is
  never written to disk or logged. Documented honestly in `DatabaseKeyManager`/`SableDatabaseFactory`.
- Re-run this checklist and the Part F.6 release gate before every release.
