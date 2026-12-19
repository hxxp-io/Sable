# Sable — Project To-Do List

> The living to-do list for Sable. Keep it current: tick items off as they land (with the commit),
> add new items as they are found, and move finished items to **Done** with the date.
> Backed up with the rest of the project to `D:\Projects\Sable App` (see `scripts/backup.ps1`).
>
> Roadmap source: `.claude/CLAUDE.md` Part C · Insights plan: `.claude/INSIGHTS-PLAN.md` ·
> Release gate: `.claude/CLAUDE.md` Part F.6 · Security: `docs/SECURITY-MAS-CHECKLIST.md`.
>
> Last reviewed: 2026-12-19

## Now — Tier-1 MVP gaps (the app should not ship without these)

- [ ] **Reminders (Phase 7.1)** — period lead-time, log nudge, optional pill reminder. Local only
      (`AlarmManager`/`WorkManager`), discreet lock-screen copy by default (§B.0.1/B.6). Needs the
      `POST_NOTIFICATIONS` permission on API 33+ — justify it in writing (Part D #2). No default
      weight reminder, ever (DE-safety guardrail).
- [ ] **App lock (Phase 5.1)** — biometric / local PIN gate. Must use a SEPARATE auth-bound key that
      protects only the lock secret, never the DB data key (Part F.4).
- [ ] **Severity-based symptom/mood logging (Phase 4 / INSIGHTS PRE-C)** — decide whether the
      tracker's MOOD/SYMPTOM tags and the unused `symptom_logs`/`symptom_definitions` tables merge or
      stay separate, then build the repository/ViewModel/UI with severity + add/hide/rename. Blocks the
      PMS/PMDD read-out.

- [ ] **Edit period start/end dates** (investigated 2026-12-19). Today there is no real edit:
      - A CLOSED period's end can't be changed at all — the calendar only offers "Period ended this
        day" for the newest open period, and "Reopen" exists only on Today, on the end day itself.
        (`CycleRepository.setPeriodEnd` already accepts closed periods; only the UI blocks it.)
      - The start can only be "moved" by Remove + re-add, which silently deletes the end date too.
      - `logPeriodStart` doesn't stop a start being logged inside an existing bleed, which makes a
        fake 2–5-day "cycle" that skews the averages, predictions and flags.
      - An older open period can't be closed while a newer one is also open.
      Build: `movePeriodStart` + edit-end-of-closed-period in the repository, with validation (end ≥
      start, no overlap with the previous bleed, before the next start, not in the future, unique
      start); an "Edit dates" action in the calendar day sheet (date pickers); a guard on starting
      inside a bleed. Decide what happens to flow logs: they are keyed by DATE, not linked to a
      period, so moving or shortening a period can leave flow days outside the bleed, where they
      can skew the flow-trend and heavy-bleeding (PBAC) numbers. Recalculation is automatic — no derived value is stored; every screen
      recomputes from the observed `periods` table — but prove it with tests. When reminders
      exist, reschedule them after an edit.

## Release blockers (before the first Play upload)

- [ ] Generate the real upload key (`docs/BUILD_SETUP.md` §7.2) and enrol in Play App Signing. The
      key committed in July is burned — never use it.
- [ ] Decide the publisher / developer name (DBA vs LLC) — business decision (§B.8).
- [ ] Re-confirm `applicationId = com.hxxp.sable` (permanent once published).
- [ ] Name clearance for "Sable": USPTO TESS (Class 9 + 44), ideally an attorney.
- [ ] Real brand launcher icon (the current one is a placeholder).
- [ ] Real-device check: `KeyInfo` reports hardware-backed key (StrongBox/TEE); smoke-test a signed
      minified build (log → reopen → export → import).
- [ ] Over-the-top upgrade test with two real version codes (Part F.6).
- [ ] Purge the burned keystore from git history first if the repo is ever made public
      (`git filter-repo --path keystore/ --invert-paths`).
- [ ] MASA AL1 self-assessment (~US$500) — pre-launch.
- [ ] Release `development` → `main` (main is 7 commits behind: all of the 2026-08-29 audit work).

## Next — Tier 2

- [ ] **Cycle-note annotations feed the prediction (Phase 8.1)** — life events can be logged but
      the engine ignores them; downweight/exclude annotated cycles as the engine KDoc promises.
- [ ] **Fertile window tightened by body signals (Phase 8.2 / INSIGHTS 6.1)** — fuse BBT (logged,
      not yet used), LH tests and cervical mucus; past-tense confirm only; non-contraception line.
- [ ] Multi-cycle forward calendar, next 1–3 periods with widening bands (INSIGHTS 3.3) — confirm
      the 3-cycle cap + √k widening first.
- [ ] Premenstrual-window heads-up (INSIGHTS 3.5).
- [ ] Combined-pill pack-cadence model (needs pack settings: schema + UI) (INSIGHTS F3-b(a)).
- [ ] Progestin-only methods: route persistent heavy/prolonged breakthrough bleeding to a
      clinician nudge (INSIGHTS F3-b(b)).
- [ ] Flags: gate on how much of the 6-month window the cycles cover, not just cycle count
      (INSIGHTS F2-b).
- [ ] PMS/PMDD read-out and symptom patterns (INSIGHTS Phase 4.1–4.4) — after severity logging.
- [ ] LH-test / cervical-mucus schema (additive, nullable tables) for fertile-window tightening
      (INSIGHTS §6 #5).

## Decisions waiting on the human

- [ ] Flags are suppressed outside ages 18–41 until life-stage cards exist — keep, or build the
      cards (with the ≥90-day-gap safety valve) as one unit? (INSIGHTS F2-a)
- [ ] Two cards compute "typical cycle" differently (all-history vs recent window) — align? (F3-d)
- [ ] Pregnancy-positive → pause predictions routing needs a clinical/legal sign-off (INSIGHTS 6.6).
- [ ] Absent / infrequent-bleeding flag design (F2-c).
- [ ] Confirm flag thresholds need a majority-of-cycles pattern on every axis, and the age-band
      default when age is unknown (INSIGHTS §6 #4).

## Later — Tier 3 / polish

- [ ] Life-stage modes (adolescent, perimenopause, pregnancy).
- [ ] Duress PIN.
- [ ] Educational content; widget.
- [ ] Year-in-review (on-device, personal) (INSIGHTS 6.4).
- [ ] Weight and temperature history lists → `LazyColumn` (only matters after years of entries).
- [ ] Tighten CI lint from report-only to enforced once warnings reach zero (48 in the full release lint
      report of 2026-08-29; 51 on debug; CI runs `lintVitalRelease`).

## Housekeeping

- [ ] `docs/SECURITY-MAS-CHECKLIST.md` still says the release build was never run; `BUILD_SETUP.md`
      §7.6 records that it was (2026-08-29). Reconcile.
- [ ] `CONTEXT-claude-code.md` and `RESEARCH-REPORT-laymans.md` are referenced by CLAUDE.md but are
      not in the repo — recover them or update the references.
- [ ] Remove the sync tool's leftover conflict copies: the `app/build (# Temporary renamed
      2026-07-19 …#)` folder, four `.git/index (# Name clash … #)` files (Jul 30 – Aug 1) and a
      few under `.gradle/`. None are in the source tree.

## Done

- [x] 2026-12-19 — Project to-do list created; backups to `D:\Projects\Sable App` set up.
