# After-Report — Settings & Theming (Tasks 1–3)

_A large phase: a Settings page with Profile / Appearance(themes) / Storage / About sub-pages (Task 1),
9 selectable themes (Task 2), and the Android-navigation question (Task 3). Produced per CLAUDE.md A.4.
Built on the renamed `com.hxxp.sable` codebase (commit 072676a)._

## What changed (files)

**Data / migration (Part F — first real migration):**
- `data/db/entity/Enums.kt` — new `DarkModePref` (SYSTEM/LIGHT/DARK, null→SYSTEM).
- `data/db/entity/UserProfileEntity.kt` — +`display_name`, `theme_id`, `dark_mode_code`, `dynamic_color_enabled` (all nullable).
- `data/db/entity/ProfileAvatarEntity.kt` (new) — the encrypted profile-picture BLOB in its own singleton table.
- `data/db/dao/UserProfileDao.kt` — `AppearanceSettings` lean projection + `observeAppearance`; `ProfileAvatarDao.kt` (new).
- `data/db/SableDatabase.kt` — **VERSION 1→2**, +`ProfileAvatarEntity`/`profileAvatarDao()`.
- `data/db/migration/Migrations.kt` — **`MIGRATION_1_2`** (purely additive: 4 ALTER ADD COLUMN + CREATE profile_avatar) registered.
- `app/schemas/…/2.json` (new, committed) — the v2 schema.
- `androidTest/.../SableMigrationTest.kt` — real `migrate1To2_preservesRows_andAddsSettingsSchema` survival test.
- `data/repository/SettingsRepository.kt` (new) + `SableApplication.kt` (settingsRepository, `databaseTotalSizeBytes`).

**Theming (9 themes):** `ui/theme/Color.kt` (shared neutral ramp + `ThemeAccents` + `buildColorScheme`),
`ThemeCatalog.kt` (new — 9 palettes: 3 Neutral / 3 Soft / 3 Expressive), `Theme.kt` (resolve from prefs),
`ui/MainActivity.kt` (observe appearance → drive `SableTheme`).

**Settings UI:** `ui/settings/` (new) — `SettingsViewModel`, `AvatarImageProcessor`, `SettingsSection`,
`SettingsHomeScreen`, `ProfileScreen`, `AppearanceScreen`, `StorageScreen`, `AboutScreen`;
`ui/SableApp.kt` (top-bar gear + settings section); `res/values/strings.xml` (all copy);
`AndroidManifest.xml` (`enableOnBackInvokedCallback="true"` — predictive back, Task 3).

## Tests — REAL results

- **JVM unit: 38/38.** (No new pure-logic module warranted a JVM test that wouldn't drag Compose onto the unit classpath; the theme catalog is covered by the contrast audit + compile + live smoke.)
- **Instrumentation: 7/7** on an API-36 emulator — including **`SableMigrationTest` 2/2** (the v1→v2 migration survives seeded period + profile rows on the **encrypted** DB, and `runMigrationsAndValidate` confirms the SQL matches Room's 2.json).
- **Theme contrast (independent agent): 118/118 text-on-fill pairs PASS**, every ratio ≥ 5.54 (floor 4.5:1), across all 9 themes light + dark.
- **Lint: 0 errors.** Release build (R8): OK.
- **Live smoke (emulator):** gear → Settings → Appearance → picking "Ocean" **persisted + re-themed the app live** (swatch → "selected"); Profile/Storage/About render; **display-name typed → navigated away → reopened → persisted** (debounce + dispose-flush + reseed verified); back-nav exits Settings; no FATAL.

## Validation Pass 1 (logic) — PASS

Independent agent, complete reads. **Migration proven safe** (line-by-line vs 2.json; purely additive; column-order-independent; survival test meaningful). Threading, theme pipeline (incl. `<API 31` dynamic-color gating), and edge cases correct. Found **1 MEDIUM + 2 LOW**, all fixed:
- **MEDIUM:** ProfileScreen text fields used `rememberSaveable(current)` keyed on their own async source → typing during the write→emit round-trip could lose characters. **Fixed:** reseed the editor from the persisted value only when NOT focused, debounce-save, and **flush on dispose** (`rememberUpdatedState` so the flush sees the latest value). Live-verified.
- **LOW:** last edit lost if leaving within the debounce window → fixed by the dispose-flush.
- **LOW:** bitmap leak on the compress error path → **fixed** with `try/finally` recycle. (+ moved avatar decode off-main via `produceState`.)

## Validation Pass 2 (guardrail / privacy / MASVS / a11y) — PASS

Independent agent, complete reads + merged-manifest inspection. **Zero blockers.**
- **Permissions:** the profile photo uses the **permissionless** Photo Picker — confirmed NO `READ_MEDIA_IMAGES`/`READ_EXTERNAL_STORAGE`/`ACCESS_MEDIA_LOCATION` in the source *or merged* manifest; still zero dangerous permissions, no INTERNET/location.
- **Privacy:** no network/log/leak; the avatar is stored **only** as an encrypted BLOB (no plaintext file/cache/temp); profile PII + appearance settings live in the SQLCipher DB (UX §4); FLAG_SECURE intact.
- **Data integrity (Part F):** `exportSchema` true; migration additive; 2.json matches; **no `fallbackToDestructiveMigration`**; `DatabaseKeyManager`/`SableDatabaseFactory` (key + pre-migration safety copy) **unchanged**.
- **Accessibility (§2):** targets ≥48dp; semantics present; the theme swatch's `clearAndSetSemantics` **re-declares** role=Button + onClick + selected (fixed like the earlier calendar cells); zero raw hex in UI (confined to the two theme files).
- **Brand (§B.0.1):** default stays the neutral warm **"Sable"**; the 3 "Soft" (pink/lilac/blush) themes are opt-in, never forced; respectful labels + honest copy.

## Disagreements between passes

None. Complementary and convergent.

## Deliberation decisions (resolved autonomously per user instruction)

**Q1 — What extra profile info to collect?**
- Options: (a) minimal (name + photo only); (b) + clinically load-bearing (age, contraception); (c) more (weight, sexual activity, symptoms…).
- Decision: **(b)** — name + photo (personalisation) plus the existing `birthYear` (age band → regularity thresholds, ClinicalConstants) and `contraception` (withdrawal bleeds ≠ periods). No sensitive extras — data-minimisation per the privacy thesis. All optional.

**Q2 — Where to store the theme/appearance preference?**
- Options: (a) encrypted Room DB; (b) plaintext DataStore/SharedPreferences.
- Decision: **(a)** — UX-UI-GUIDE §4 says "persisted in the encrypted store"; keeps *all* user state on the privacy-thesis footing. Cost: a brief default-theme flash at cold start (async off-main DB open) — accepted (must not block main on the DB).

**Q3 — Theme identity: stable string id vs Int code?**
- Options: (a) stable string id (e.g. "warm_neutral"); (b) stable Int code (matches the enum convention).
- Decision: **(a)** — self-documenting, append-only, and unknown/renamed ids fall back to the default gracefully.

**Q4 — Avatar storage: DB column vs file vs separate table?**
- Options: (a) BLOB column on `user_profile`; (b) encrypted file on disk; (c) separate `profile_avatar` table.
- Decision: **(c)** — encrypted at rest like everything (Part E), keeps the frequently-observed profile/theming Flow free of the heavy BLOB, and avoids `ByteArray`-in-data-class equals pitfalls. Image is down-scaled ≤512px + WebP-compressed.

**Q5 — Theme architecture: 9 full schemes vs shared ramp + accents?**
- Options: (a) hand-author 18 full ColorSchemes; (b) ONE shared neutral surface ramp + per-theme accent sets.
- Decision: **(b)** — bounds the WCAG-contrast risk to the accent pairs (verified 118/118 pass), gives a coherent calm Sable canvas, and makes a new theme a small verifiable set. Trade-off: less per-theme *surface* character (accepted; the accent defines identity).

**Q6 — Settings navigation: nav-compose vs state-based?**
- Options: (a) add `navigation-compose` (nav graph); (b) extend the existing state-based nav with a small in-section back stack.
- Decision: **(b)** — no new dependency, no refactor of the working bottom-nav; a 5-route enum + `BackHandler` covers Settings' shallow depth cleanly.

**Q7 — Label for the "girly" theme category?**
- Options: (a) "Girly"; (b) "Soft"; (c) "Playful".
- Decision: **(b) "Soft"** — the 3 requested pink/lilac/blush themes are grouped under a warm, respectful label (§B.0.1 tone; the app is deliberately gender-neutral/discreet). They remain opt-in; the neutral default is unchanged.

**Q8 — Task 3: do we need to add navigation/exit support because the emulator lacks the nav buttons?**
- Options: (a) add an in-app "exit" control / custom nav bar; (b) no — the OS always provides system navigation; (c) no + small docs-recommended polish.
- Decision: **(c) NO app-level exit needed** (researched against official Android docs, cited): system nav (gesture pill or 3-button) is always OS-provided; the emulator shows Back/Home/Recents on its own toolbar and the AVD is simply in gesture-nav mode. **Verified-required** items already hold (Scaffold insets applied; no legacy `onBackPressed`/`KEYCODE_BACK` — Compose `BackHandler` only). **Applied the one beneficial optional change:** `android:enableOnBackInvokedCallback="true"` (enables predictive-back on Android 13–15 devices; predictive back is already default at targetSdk 36). See the answer in this session's reply.

**Q9 — A screenshot-protection (FLAG_SECURE) toggle?**
- Options: (a) add it now; (b) defer.
- Decision: **(b) defer** — it would need another persisted field (a v3 migration) for marginal benefit this phase; FLAG_SECURE stays on by default. Tracked as a future setting.

## Open items / carried forward

1. **Cold-start theme flash** — the first frame(s) use the default theme until the encrypted DB emits the saved appearance (inherent to off-main DB open). A splash/hold could hide it later.
2. **FLAG_SECURE toggle** deferred (Q9) — future setting (+ v3 migration).
3. **Symptom-log count** not shown on Storage (the symptom feature is Phase 4; tables exist but no rows are created yet).
4. **Real-device** StrongBox/TEE + a signed-minified smoke run remain the standing MAS-checklist items.

## Ready for next: YES. Settings + 9 themes are complete, dual-validated, and verified on a real emulator
with the first Part-F migration proven to preserve data.
