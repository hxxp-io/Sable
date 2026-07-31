---
name: demo-emulator
description: Start the Android emulator with Sable installed and demo cycle data loaded (Jan 2025 → end of last month), for manual testing. Use when asked to launch/run/start the app or the emulator, load demo or test data, take a screenshot of the app, or see a change working in the real app.
---

# Demo emulator

Brings up a testable Sable: boots (or reuses) the AVD, installs the debug + androidTest APKs, seeds
the encrypted database, and launches the app. Nothing else — no test suite, no release build.

```bash
bash .claude/skills/demo-emulator/run.sh            # window ends at the end of LAST month
bash .claude/skills/demo-emulator/run.sh 2026-06-30 # pin the window end (reproducible screenshots)
```

The script is the whole skill. Run it, then report what it printed — the `SEEDED demo data (…)` line
gives the real window and row counts. It fails loudly and skips the launch if seeding didn't land, so
a silent no-op can't look like success.

## What lands in the database

`DemoDataSeeder` (`app/src/androidTest/kotlin/com/hxxp/sable/devtools/DemoDataSeeder.kt`) writes ~19
cycles from **2025-01-03** to **the last day of the month before today**, through the app's real
repositories: periods with start/end, per-day flow tier, PBAC detail (products, clots, flooding), flow
colour + texture, symptoms/moods around each bleed, and weight + basal-temperature series. Cycle
lengths and durations stay inside the FIGO normal bands, with one deliberately heavy cycle placed at
the most recent *scorable* position so the HMB screen has something to say.

The trailing one-month gap is intentional: it leaves the newest cycle un-closed, which is what
exercises the "period is late / prediction overdue" states.

## Notes

- **It REPLACES existing data** — it wipes periods, flow logs, tracker selections, weights and
  temperatures first so repeated runs are deterministic. Emulator/debug only; never point it at a
  device holding real logs.
- Override the AVD with `SABLE_AVD=<name>`; it defaults to `sable_test`.
- The seeder lives in `androidTest` because the DB is SQLCipher-encrypted under a Keystore-wrapped
  key — instrumentation runs inside the app's own process, so it's the only way in that doesn't add a
  back door to production code.
- To change what gets seeded, edit `DemoDataSeeder`; the constants (`FIRST_PERIOD`, `CYCLE_LENGTHS`,
  `DURATIONS`, `BIRTH_YEAR`) are at the bottom of the file.
