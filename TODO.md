# Sable — Project To-Do List

> The living to-do list for Sable. Keep it current: tick items off as they land (with the commit),
> add new items as they are found, and move finished items to **Done** with the date.
> Backed up with the rest of the project to `D:\Projects\Sable App` (see `scripts/backup.ps1`).
>
> Roadmap source: `.claude/CLAUDE.md` Part C · Insights plan: `.claude/INSIGHTS-PLAN.md` ·
> Release gate: `.claude/CLAUDE.md` Part F.6 · Security: `docs/SECURITY-MAS-CHECKLIST.md`.
>
> Last reviewed: 2026-12-27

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

- [ ] **Doctor summary can undersell a heavy period** — with a cup, disc or period underwear, or no product count,
      there is no flow score, and the PDF can still print "No persistent out-of-range patterns in the logged
      data". Say that heaviness couldn't be scored, and list the flooding days. (Found 2026-12-27.)

## Release blockers (before the first Play upload)

- [ ] Generate the real upload key (`docs/BUILD_SETUP.md` §7.2) and enrol in Play App Signing. The
      key committed in July is burned — never use it.
- [ ] Decide the publisher / developer name (DBA vs LLC) — business decision (§B.8).
- [ ] Re-confirm `applicationId = com.hxxp.sable` (permanent once published).
- [ ] Name clearance for "Sable": USPTO TESS (Class 9 + 44), ideally an attorney.
- [ ] Real brand launcher icon (the current one is a placeholder).
- [ ] Real-device check: `KeyInfo` reports hardware-backed key (StrongBox/TEE); smoke-test a signed
      minified build (log → reopen → export → import).
- [ ] Over-the-top upgrade test with two real, signed version codes (Part F.6). (Debug builds tested 2026-12-23:
      schema v5 with demo data → v6 installed over it, every table identical by row count and hash.)
- [ ] Have the release workflow install the new APK over the previous release on an emulator before publishing
      (Part F.6; a manual step until then).
- [ ] Beta testers run the DEBUG or `beta` build (`com.hxxp.sable.debug`, signed with this PC's debug key).
      The release app is a separate package: when testers move to it, tell them to make an
      encrypted backup in the debug app and restore it in the release app — data won't carry over
      on its own. (Emulator-tested 2026-12-23: a debug backup restored identically in the minified
      2026-08-29 release build. Repeat with the real signed build.)
- [ ] **Owner's decision:** the repo is public, and the burned keystore is still in its git history. It never signed
      a published build. Purge it (force-push: `git filter-repo --path keystore/ --invert-paths`) or accept it. Purging lowers the release version numbers: see
      `docs/BUILD_SETUP.md` section 8.
- [ ] MASA AL1 self-assessment (~US$500) — pre-launch.

## Next — Tier 2

- [ ] **Predicted days on the calendar** — it shows logged history only. Draw the next-period range as a
      distinct outline/pattern with a label, never like logged days. First step of the
      multi-cycle calendar below.
- [ ] **Gentle motion and touch feedback** — only the tab cross-fade exists. Wheel marker eases to today,
      confirmation on logging, light haptics; off when the phone's reduced-motion setting is on.
- [ ] **Fertile window tightened by body signals (Phase 8.2 / INSIGHTS 6.1)** — tests and temperatures
      already move the period estimate (`OvulationSigns`) and hide the calendar's fertile days for that cycle.
      Past-tense confirm only; non-contraception line.
- [ ] **Check the prediction on real cycles** — the gains are proven on simulated cycles only. The Utah
      "Hive" dataset (CC BY-NC 3.0, non-commercial) is a candidate: ask before downloading.
- [ ] Learn how often a user's own window holds, and widen it if past estimates kept missing.
- [ ] Multi-cycle forward calendar, next 1–3 periods with widening bands (INSIGHTS 3.3) — confirm
      the 3-cycle cap + √k widening first.
- [ ] Premenstrual-window heads-up (INSIGHTS 3.5).
- [ ] Progestin-only methods: route persistent heavy/prolonged breakthrough bleeding to a
      clinician nudge (INSIGHTS F3-b(b)).
- [ ] Flags: gate on how much of the 6-month window the cycles cover, not just cycle count
      (INSIGHTS F2-b).
- [ ] PMS/PMDD read-out (INSIGHTS Phase 4.1–4.3) — after severity logging. (Plain symptom patterns are done.)
- [ ] LH-test / cervical-mucus schema for fertile-window tightening (INSIGHTS §6 #5) — check first
      whether it is needed: the tracker already stores ovulation-test results and discharge types.

## Decisions waiting on the human

- [ ] **A private way for users to reach us** — the only contact is a public GitHub issue. An email address, or
      GitHub's private vulnerability reporting plus a `SECURITY.md`.
- [ ] **A licence for the public repo** — without one, others may read the code but not reuse it.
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

- [ ] Birth year screen says it's "used only to" judge regularity. It also widens estimates at some ages.
- [ ] Light theme: the Cycle ring's gray track is almost invisible on the card, so the ring looks broken.

## Housekeeping

- [ ] `docs/SECURITY-MAS-CHECKLIST.md` still says the release build was never run; `BUILD_SETUP.md`
      §7.6 records that it was (2026-08-29). Reconcile.
- [ ] `CONTEXT-claude-code.md` and `RESEARCH-REPORT-laymans.md` are referenced by CLAUDE.md but are
      not in the repo — recover them or update the references.
- [ ] "Remove period start" in the calendar sheet deletes the whole period, end date included, with
      no confirmation. Now that dates can be edited, relabel it "Remove this period" and confirm first.
- [ ] Doctor-summary PDF export deletes the chosen file on any failure (`InsightsScreen.kt`), even an
      older good PDF the user picked to overwrite. Use the backup export's `EmptyDocument` rule.
- [ ] Backup export: overwriting an older backup erases it before the new one is written, so a full
      disk or dropped connection can lose both (the app does say the save failed). Also accept only
      `content://` destinations from the picker.
- [ ] Remove the sync tool's leftover conflict copies: the `app/build (# Temporary renamed
      2026-07-19 …#)` folder, four `.git/index (# Name clash … #)` files (Jul 30 – Aug 1) and a
      few under `.gradle/`. None are in the source tree. (2026-12-20: one in
      `.gradle/configuration-cache` broke a build with a Kryo "Buffer underflow"; deleting that
      cache folder fixed it.)

## Done

- [x] 2026-12-27 — **README and user guide**: a friendly README, and a wiki for people who aren't technical. Sources and
      upkeep steps are in `docs/wiki`. `DocsScreenshots` takes the pictures.
- [x] 2026-12-24 — First automatic test release published (`v0.1.0-beta.68`).
- [x] 2026-12-23 — `development` merged into `main` (pull request 1), the first time since 2026-08-29.
- [x] 2026-12-23 — **Automatic test releases**: merging a pull request into `main` publishes the tester APK to
      GitHub Releases once every check passes. New `beta` build type: updates testers' app, not debuggable.
- [x] 2026-12-23 — **Shorter daily trackers**: one line per category with what is logged and a square + button
      that opens its options in a pop-up, on Today and in the calendar's day sheet.
- [x] 2026-12-23 — **Better predictions**: the window rules out days as they pass, ovulation tests and
      temperature rises move it, and Insights shows how close past estimates were. On simulated cycles
      (`PredictionAccuracyTest`): four days past the estimate, the average miss fell from 8.3 to 3.9 days;
      after a positive test, from 2.7 to 1.6. Leaving out cycles with a logged event was tried and dropped:
      it didn't make estimates better (DATA-INTERCONNECTIONS F1).
- [x] 2026-12-23 — **Birth control**: method, pack schedule and dates, with past methods kept (schema v6).
      Pack users get a forecast from their pack, progestin-only methods get no date, and cycles affected by
      a hormonal method or emergency pill stay out of averages and patterns. Emergency pill can be logged.
      What the app says and its sources: DATA-INTERCONNECTIONS E7.
- [x] 2026-12-23 — **Symptoms, moods and events for past days**: marked on the calendar, viewed and added
      from a day's sheet. Insights now shows which ones come up around the user's periods, or says there is
      no clear pattern. Own data only; needs 4 comparable cycles; uneven logging and entries added from
      memory can't create a pattern (chance rate about 1% per symptom, simulated).
- [x] 2026-12-19 — **Edit period start/end dates** from the calendar: "Edit period dates" on any
      period day (date pickers limited to valid days; "still going" for the latest period only);
      a period can't be started inside another; "Move period start to this day" up to 7 days before
      a logged start. Every derived value (cycle lengths, prediction, phase, flags, PBAC, doctor
      summary) recomputes from the edited rows — covered by tests.
- [x] 2026-12-20 — Editing period dates now **clears flow logged on the days the period gives up**
      (your call), in the same transaction; the dialog says how many days before you save. Flow
      between periods, and flow colour/texture notes, are left alone. First UI test that picks a
      day in the real date picker.
- [x] 2026-12-20 — "Period ended this day" in the calendar clears flow on the later days it cuts
      off too, and asks first when it would (one tap when there's nothing to remove).
- [x] 2026-12-20 — Debug signing key backed up to a second drive (with a
      README). Every tester APK must be signed with it, or testers can't update without losing data.
- [x] 2026-12-23 — Backup & restore tested by hand on the emulator with demo data: save → uninstall
      → reinstall → restore gave byte-identical data (1,109 entries plus name and theme). A wrong
      passphrase and an empty file were both refused, with the current data kept.
- [x] 2026-12-23 — **Cancelling a backup no longer leaves an empty file.** The passphrase is asked for
      before the save location; if a save still can't go ahead, a leftover empty file is removed, but
      never a file with content. Left over: if Android kills the app during the second or so of
      encryption, an empty file can remain.
- [x] 2026-12-19 — CI: setup-android no longer requests the removed SDK `tools` package.

- [x] 2026-12-19 — Project to-do list created; backups to `D:\Projects\Sable App` set up.
