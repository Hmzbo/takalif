<p align="center">
  <img src="docs/assets/icon.svg" alt="Takalif logo" width="120">
</p>

<h1 align="center">Takalif</h1>

<p align="center">
  <strong>Track recurring commitments, and see how faithfully you actually kept them.</strong>
</p>

<p align="center">
  <a href="https://github.com/Hmzbo/takalif/actions/workflows/ci.yml"><img src="https://github.com/Hmzbo/takalif/actions/workflows/ci.yml/badge.svg" alt="CI status"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-MIT-green.svg" alt="License: MIT"></a>
  <img src="https://img.shields.io/badge/Android-26%2B-3DDC84?logo=android&logoColor=white" alt="Android 26+">
</p>

Most habit trackers ask "did you do the thing today?" and give you a streak.
Most to-do apps ask "what did you plan?" and then forget the answer. Neither one
can tell you how often you kept a promise you made to yourself in February.

Takalif is a small Android app for **recurring commitments** — daily,
weekly, monthly — and the **adherence record** you build up over time. It runs
entirely on your phone, offline, with the ledger stored on the device.

```
September 2026 · 20 / 30        66.7% adherence
10 missed · 2 skipped
```

---

## What makes it different

Most recurring-task apps model recurrence as *"clone the next occurrence when
you mark this one done"*, which means the past does not exist. You cannot
compute compliance over data that no longer exists.

Most habit trackers solve the opposite problem — they do have history — but their
schedules are **quotas** ("3x per week"), not **calendars**. A quota cannot
express "every second Tuesday" or "the last Friday of the month", and because
everything is bucketed into day cells, "did I do the monthly review on time?"
collapses into "was the September box green?"

Takalif keeps the two things separate:

- **The schedule** — real recurrence. Every second Tuesday, the 1st of the
  month, weekdays only, the last Friday.
- **The ledger** — every *expected* occurrence, recorded, kept for years.

Because the expected set is real data rather than a guess reconstructed from what
you happened to log, the statistics are actually correct.

### And editing a schedule does not rewrite your history

Change "Workout" from daily to weekdays only, and your past adherence stays
exactly where it was. Schedules are versioned; settled entries keep pointing at
the version that produced them.

This is not a detail most apps get right — it is structurally impossible for
them to get right, because their data model cannot express it.

---

## What you get

- **Today, Calendar, Stats.** Check off what's due, browse the week or month
  and jump to any day, and watch adherence over trailing weeks, months and years.
- **Real recurrence.** Every second Tuesday, the 31st (skipped in February, never
  clamped), weekdays only, Hijri-month anchors.
- **Honest holidays.** Mark a date range as away. Those days leave the
  denominator — but if you train anyway, it still counts as a success.
- **Streaks, if you want them.** Opt-in per task, off by default.
- **No backlog graveyard.** Come back after three weeks and the gap is recorded
  as missed, with one prompt offering to excuse the whole span as time away —
  not a wall of silent failures.
- **Evening-friendly.** A day closes at a configurable rollover time (default
  4:00 AM), so a task done at 11 PM is not a failure.
- **Timezone-correct.** The timezone is auto-detected on first launch and stored
  on the device (editable in Settings), so day boundaries never depend on
  wherever you happen to be.
- **Local reminders.** A per-task reminder time fires an Android notification
  on the occurrence day — no server, no cloud push, no account.
- **Notes on any day.** A line of context that never touches the figures.
- **Android, fully offline.** Native Kotlin + Jetpack Compose, with a Room
  database on the device. No server, no account, no network permission.
- **Export your data.** JSON backup and restore, CSV ledger, CalDAV `VTODO`
  schedules — through the system file picker, so your history outlives this app.

---

## Quick start

### Install the Android app

1. Open the [latest release](https://github.com/Hmzbo/takalif/releases/latest).
2. Download `takalif-vX.Y.Z.apk`.
3. Open the APK on your phone and allow installing from this source when asked.

Requires Android 8.0 (API 26) or newer. The first Android release is `v1.0.0`
(`v0.1.0` is the frozen server-era release kept for existing users; see below).
There is no account and no server: the ledger lives in a local SQLite database on
the phone, and the app requests no network permission. Use
**Settings → Backup & export** to save a JSON backup somewhere you own.

### Build from source (optional)

The app lives in `packages/android/`. Build with JDK 21 and the Android SDK
(platform 36, build-tools 36.0.0). No Node, no Docker, no server:

```bash
git clone https://github.com/Hmzbo/takalif.git
cd takalif/packages/android
./gradlew test assembleDebug
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`. Install
it with `adb install -r app/build/outputs/apk/debug/app-debug.apk` or copy it to
the phone. CI runs the same tests and uploads the debug APK as a build artifact.

Release builds are signed and published by the tag-triggered workflow; see
[`docs/releasing.md`](docs/releasing.md) for signing setup and how to cut a
release.

### Previous release: `v0.1.0` (server era, frozen)

The Docker/PWA/Windows-desktop/server release is frozen at the
[`v0.1.0` tag](https://github.com/Hmzbo/takalif/releases/tag/v0.1.0) and the
[releases page](https://github.com/Hmzbo/takalif/releases). Its code, Docker and
desktop instructions, server configuration and server-side reminder docs live
there; it is kept for existing users and is not developed on `main` (see
[ADR 0020](docs/adr/0020-edge-only-android-app.md)). JSON backups move between
that release and the Android app in both directions.

---

## How adherence is calculated

```
adherence = done / (done + missed)
```

- **Skipped days are excluded from the denominator.** A holiday should not count
  as failure.
- **Completing a skipped day still counts as a success.** Train on your holiday
  and it moves to `done`.
- **Pending days are excluded**, so an unfinished day never counts against you.
- With nothing elapsed, adherence is reported as `—`, never `0%`.

Streaks, when enabled for a task: `done` extends the run, `missed` breaks it,
`skipped` is neutral, and pending days are not yet terminal.

---

## Project status

**Android-native (Dec 2026).** Takalif is a single native Android app built with
Kotlin and Jetpack Compose over a Room database on the device. The domain core
(ledger, generator, statistics), all five screens (Today, Calendar, Tasks, Stats,
Settings), local reminder notifications and backup/export are in place; the
server-era TypeScript line was frozen at `v0.1.0` and removed from `main`
(see [`docs/mobile-overhaul-plan.md`](docs/mobile-overhaul-plan.md)). Signed
releases are built by the tag-triggered workflow and published on the
[releases page](https://github.com/Hmzbo/takalif/releases).

Built as a personal tool first, released openly in the hope it is useful to
someone else.

---

## Documentation

Full technical documentation for engineers, including the architecture, the data
model, and the reasoning behind each decision:

- [`docs/overview.md`](docs/overview.md) — the idea, and what it deliberately is not
- [`docs/requirements.md`](docs/requirements.md) — functional and non-functional requirements
- [`docs/features.md`](docs/features.md) — feature-level behaviour
- [`docs/architecture.md`](docs/architecture.md) — app layers, data flow and deployment
- [`docs/data-model.md`](docs/data-model.md) — entities, schema, and the invariants that protect your data
- [`docs/statistics.md`](docs/statistics.md) — the adherence formulas, worked through
- [`docs/calendars.md`](docs/calendars.md) — recurrence and Gregorian + Hijri support
- [`docs/releasing.md`](docs/releasing.md) — signing setup and cutting a release APK
- [`docs/adr/`](docs/adr/index.md) — architecture decision records

---

## Contributing

Contributions are welcome, including recurrence edge cases and confusing
statistics — those reports are as valuable as patches.

**Read [`Agents.md`](Agents.md) first**, then run `./gradlew test` (from
`packages/android`) before opening a PR against `main`. Out of scope by design:
one-off tasks, meetings, quotas, default streaks, and anything rewriting settled
history.

---

## Licence

MIT. See [LICENSE](LICENSE).
