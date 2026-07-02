# After-Report — Package rename `com.example.sable` → `com.hxxp.sable`

_A mechanical, whole-codebase rename requested by the human (finishing what commit 23bc504 started,
which set only the applicationId). Produced per CLAUDE.md A.4._

## What changed

- **Gradle** `namespace` → `com.hxxp.sable` (applicationId was already `com.hxxp.sable`); the stale
  "namespace still com.example.sable" comment removed.
- **All 44 Kotlin files** (35 main + 5 unit-test + 4 instrumentation) moved via `git mv` from
  `…/com/example/sable/**` → `…/com/hxxp/sable/**`; every `package`/`import`/FQCN reference replaced
  (`com.example.sable` → `com.hxxp.sable`).
- **ProGuard** `-keep class …SableApplication` updated to the new package.
- **Room schema** path moved (`app/schemas/com.example.sable.data.db.SableDatabase/` →
  `…/com.hxxp.sable.data.db.SableDatabase/`); regenerated + committed.
- **Living docs** updated (CLAUDE.md §B.8 + header, BUILD_SETUP.md). Dated after-reports left as
  historical snapshots.
- AndroidManifest unchanged (relative `.SableApplication` / `.ui.MainActivity` resolve to the new namespace).

## Data integrity (Part F — the load-bearing concern)

**Data-safe, proven.** A package rename does not touch what on-device data survival depends on:
- The Room schema **`identityHash` is byte-identical before and after: `c28d65dbaac4396daca0a3001075fca9`**
  — Room derives it from the entities' tables/columns/indices/FKs, NOT the Kotlin package. So a
  pre-existing encrypted DB's `room_master_table` value still matches → no identity-mismatch wipe.
- Every data-binding string constant is **unchanged**: DB file `sable.db`, Keystore alias
  `sable_db_wrap_key_v1`, prefs files `sable_key_wrap` / `sable_db_meta`, blob keys `wrap_iv` /
  `wrapped_db_key`, version-marker key `last_schema_version`, backup suffix `.premigration.bak`. The
  targeted replace only matched the `com.example.sable` package token, so none of these were altered.
- On-device data lives under the **applicationId** dir (already `com.hxxp.sable` since 23bc504), and
  nothing is published — there are no real users to orphan.

## Validation

- **Full build green under the new package:** JVM **38/38**, instrumentation **6/6** (test classes now
  run as `com.hxxp.sable.*`; `SableMigrationTest` passing confirms the new schema path resolves),
  release build (R8) OK, **lint 0 errors**, app launches as `com.hxxp.sable/.ui.MainActivity` (no crash).
- **Independent agent (complete reads):** PASS — confirmed every data-binding constant unchanged, the
  identityHash match, full rename completeness (no `com.example.sable` in any functional source; every
  `package` matches its directory; namespace/applicationId/ProGuard/manifest correct), and no collateral
  damage. No findings.
- The only remaining `com.example.sable` mentions are intentional prose (noting the placeholder is gone)
  and the dated after-reports.

## Ready for next: YES. The `com.example.sable` placeholder is fully eliminated; the project builds,
tests, and runs as `com.hxxp.sable` with existing-data compatibility preserved.
