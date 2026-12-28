<div align="center">

# Sable

**Your cycle, kept private.**

A calm, honest period and cycle tracker for Android.<br>
No account. No ads. No tracking. What you log stays on your phone.

[**Get Sable**](https://github.com/hxxp-io/Sable/releases/latest) ·
[**Read the guide**](https://github.com/hxxp-io/Sable/wiki) ·
[**How your privacy works**](https://github.com/hxxp-io/Sable/wiki/Your-Privacy)

<br>

<img src="docs/wiki/images/cycle.png" width="195" alt="The Cycle screen: a ring showing 15 to 21 days to your period, with an estimate note underneath">
<img src="docs/wiki/images/today-trackers.png" width="195" alt="The Today screen, with mood, discharge and symptoms, each with a plus button">
<img src="docs/wiki/images/calendar.png" width="195" alt="The Calendar screen, with period days shaded">
<img src="docs/wiki/images/insights.png" width="195" alt="The Insights screen: typical cycle length, regularity, period length and flow">

<sub>Every picture here shows made-up demo data, not a real person's.</sub>

</div>

---

## Why Sable exists

Your cycle can say a lot about your health. It is also some of the most personal information you have.

You shouldn't have to give up your privacy to look after your health. Sable helps you understand your body, and it is
built so that no company, including us, can see what you log. It's for women, teens, and everyone who has periods.

- **It can't send your data anywhere.** Sable never asks Android for internet access, so it has no way to upload
  what you log.
- **It tells you the truth.** You get a range of days and how sure Sable is, never one confident date that turns
  out to be wrong. If your cycle varies, that isn't your fault, and Sable won't make it sound like it is.
- **It keeps to itself.** The name and icon don't say "period app". Screenshots are blocked, and what's
  on the screen doesn't show in your recent apps.

## What you can do with it

| | |
|---|---|
| **Log in a tap** | Mark a period as started or ended, add your flow, and fix the dates later if you got them wrong. |
| **See what's likely next** | A range for your next period, the reason behind it, and how close past estimates were. |
| **Track how you feel** | Mood, symptoms, digestion, discharge, sex, tests, exercise and life events. Everything is optional. |
| **Spot your own patterns** | See which moods and symptoms tend to show up around *your* period, based on what you logged. |
| **Add your birth control** | Pill, patch, ring, IUD, implant or injection. Sable changes what it estimates to suit your method, and stops guessing when a guess wouldn't be honest. |
| **Know what's worth mentioning** | If your cycles are often outside the usual range, or the pads and tampons you log add up to a heavy period, Sable says so gently and shows you why. |
| **Bring notes to your doctor** | One button makes a clear PDF summary, so you don't have to remember it all in a short appointment. |
| **Track temperature and weight** | Both optional. There are no weight goals, targets or judgment. |
| **Keep a locked copy** | Save an encrypted backup that only your passphrase can open, and restore it on a new phone. |
| **Make it yours** | Nine color themes, light and dark. Pink is there if you like it, never forced on you. |

<div align="center">
<img src="docs/wiki/images/insights-next.png" width="195" alt="What's likely next: a date range, the reason for it, and a confidence level">
<img src="docs/wiki/images/insights-patterns.png" width="195" alt="Around your period: symptoms that show up more often near a period">
<img src="docs/wiki/images/backup.png" width="195" alt="Backup and restore, with a button to create an encrypted backup">
<img src="docs/wiki/images/cycle-dark.png" width="195" alt="The Cycle screen in dark mode">
</div>

## Get Sable

Sable is in testing, and it isn't on Google Play yet. You need a phone or tablet with **Android 8 or newer**. There is no
iPhone version.

1. On your phone, open the [latest release](https://github.com/hxxp-io/Sable/releases/latest).
2. Under **Assets**, tap the file that starts with **Sable** and ends in **.apk**.
3. Open it and follow the steps on your screen.

Android will ask for your permission first, because the app comes from outside Google Play. The
[install guide](https://github.com/hxxp-io/Sable/wiki/Install-Sable) takes you through each step in plain words.

> [!IMPORTANT]
> **Never uninstall Sable to update it**, and never tap **Clear storage** or **Clear data** for it. Both erase
> everything you logged. Install the new version over the old one, and [save a backup](https://github.com/hxxp-io/Sable/wiki/Backups-and-New-Phones) first.

## Please know

- **Sable is not birth control.** Fertile days are only an estimate. Never use them to prevent pregnancy.
- **Sable is not a medical device.** It can't diagnose anything or replace a doctor. If something worries you, you
  don't need an app's permission to ask for help. See
  [when to get medical help](https://github.com/hxxp-io/Sable/wiki/When-to-Get-Medical-Help).
- **Your phone holds the only copy.** If it is lost, reset or replaced and you have no backup, nobody can get your
  history back, including us. That is the cost of real privacy, so please save a backup now and then.
- **Some things aren't built yet.** Sable has no reminders and no lock of its own, so keep a screen lock on your
  phone.

## The guide

The [Sable guide](https://github.com/hxxp-io/Sable/wiki) is written for everyone. You don't need to be good with
technology.

- [First steps](https://github.com/hxxp-io/Sable/wiki/First-Steps)
- [Understanding your estimates](https://github.com/hxxp-io/Sable/wiki/Understanding-Your-Estimates)
- [Your privacy](https://github.com/hxxp-io/Sable/wiki/Your-Privacy)
- [Backups and new phones](https://github.com/hxxp-io/Sable/wiki/Backups-and-New-Phones)
- [Questions and answers](https://github.com/hxxp-io/Sable/wiki/Questions-and-Answers)

## Tell us what you think

Found a problem, or have an idea? [Open an issue](https://github.com/hxxp-io/Sable/issues). You'll need a free
GitHub account. **Issues are public**, so please leave out health details, names, and backup files, and choose a
username that isn't your real name.

<details>
<summary><strong>For developers</strong></summary>

<br>

Sable is written in Kotlin with Jetpack Compose. Data is stored with Room in a SQLCipher (AES-256) database, and
its key is protected by the Android Keystore. The app doesn't declare the `INTERNET` permission. Its only
health permissions are two optional, read-only Health Connect ones.

- [Build and release setup](docs/BUILD_SETUP.md)
- [Security checklist (OWASP MASVS)](docs/SECURITY-MAS-CHECKLIST.md). This is our own checklist, not a certification.
- [To-do list](TODO.md)
- The guide's pages live in [docs/wiki](docs/wiki)

</details>
