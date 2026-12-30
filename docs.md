# Takalif

Takalif is a **fully offline native Android app** for tracking recurring
commitments — daily, weekly, monthly — and keeping an honest record of how
faithfully they were kept. It is built with Kotlin, Jetpack Compose and Room,
runs entirely on the device, and requests no network permission.

It is deliberately not a calendar, a to-do app, or a quota-based habit tracker.

## How it works

Two ideas stay separate:

- **The rule** — a real calendar schedule, stored as an RFC 5545 `RRULE`
  (for example "every second Tuesday", "the 1st of the month", "weekdays only",
  "every 12th–14th except December").
- **The ledger** — one materialised occurrence for every expected date, kept
  indefinitely with a status of `pending`, `done`, `missed` or `skipped`.

The app materialises expected occurrences lazily in a bounded window around
today. Because the expected set is stored rather than reconstructed from what
was logged, adherence statistics stay correct over time.

### Invariants

- `pending` is the only state automation may change. `done`, `missed` and
  `skipped` are frozen; while a day is still open the user may reassign them,
  and excusing a missed day as time away is the one post-close exception.
- Nothing exists before a rule's `created_date`.
- Editing a schedule opens a new version effective from a chosen date; settled
  occurrences keep pointing at the version that produced them, so history is
  never rewritten.
- A day labelled `D` stays open until `D + 1` at the stored `day_rollover` time
  (default `04:00`) in the stored IANA timezone.
- Timezone is stored app state, auto-detected once on first launch and editable
  in Settings.

## Features

- **Today** — hero date, seven-day strip (week start follows Settings),
  natural-language quick add ("Gym Mon Wed Fri", "Rent on the 1st of every
  month", or Arabic phrases) that maps to the same `ScheduleSpec` as the
  builder, one-tap Done with confirm haptic and Undo snackbar, secondary
  Missed / Skipped / Excuse actions, locked-day copy, notes, and quick-start
  templates on first run. Templates use the default calendar rather than
  pinning Gregorian.
- **Calendar** — week and month ledger browser with status glyphs, overflow
  counts on busy days and 48dp-or-larger day cells; localized weekday/month
  headers and tap any day to open it on Today.
- **Tasks** — recurring task list with an overflow menu for duplicate,
  pause/resume and archive, plus restore for archived tasks. The task form has
  a plain-language schedule builder: daily, weekdays, weekly days, monthly days,
  nth weekdays and last day of month, optional month filters, and ends
  never / on date / after N times. It previews the next three occurrence dates.
  Editing a schedule shows a preview of added, withdrawn and neutralised pending
  rows before applying the change.
- **Stats** — adherence ring and stacked bar with direct Done/Missed/Skipped
  labels, a range-aware trend (daily for weeks, weekly spans for months, monthly
  for quarters/years), a card/table toggle for task breakdowns, a per-task
  detail screen with heatmap, table view and opt-in streak, and an optional
  "Year in review" sheet (strongest/toughest month, most consistent task).
  Streaks are opt-in per task; all figures cover trailing ranges.
- **Settings** — stored timezone, day rollover, window days and default
  calendar with validated auto-save and a dirty-changes guard; week start
  (Monday/Sunday/Saturday) and app language (system, English, Arabic with RTL);
  skip periods ("time away") with a date-range picker; local reminders with
  contextual notification and exact-alarm permission status; backup hierarchy
  with a last-backup nudge; Appearance (brand palette vs Android 12+ dynamic
  colour); and About/privacy/licences/reset preferences. Also CSV and VTODO
  export.
- **Notifications and widget** — local reminders carry Done and Snooze (15 min)
  actions that settle the occurrence through the repository or schedule one
  follow-up alarm; notifications degrade to inexact alarms when exact-alarm
  access is off. A Glance home-screen widget shows today's tasks and opens the
  day in the app.
- **Localization** — user-facing UI strings, notifications, widget text,
  schedule descriptions, month names and quick-add phrases are translated to
  Arabic; the layout switches to RTL. Device-local language and week-start
  preferences are not part of backups.
- **Adaptive shell** — `NavigationSuiteScaffold` gives a bottom bar on phones
  and a navigation rail on wide screens; at ≥840dp Stats uses a side-by-side
  list-detail layout instead of a full-screen detail overlay. Spring motion,
  confirm/tick haptics, a branded splash screen and consistent screen headers
  carry the identity across the app.

Skip periods are inclusive date ranges that materialise inside them as
`skipped`, excluding them from the adherence denominator. Completing one anyway
promotes it to `done` and counts as a success.

Pausing a rule stops future generation without archiving history; resuming
records the paused span as per-rule exceptions so it is never backfilled as
missed. Duplicating creates a fresh rule starting today.

## Statistics

```
adherence = done / (done + missed)
```

Pending and skipped occurrences are excluded from the denominator. With nothing
elapsed, adherence is shown as `—`, never `0%`. Streaks extend on `done`, break
on `missed`, treat `skipped` as neutral, and ignore pending days. The chart uses
`done`, `missed` and `skipped` segments proportionally; pending is reported
separately because it has not elapsed yet. Trend buckets are days for a week,
7-day spans for a month, and months for quarters/years.

## Recurrence and calendars

`app.takalif.core.Rrule.kt` is the only file that parses or expands RRULE
syntax. It supports the RFC 5545 subset the app needs: daily/weekly/monthly/
yearly frequencies, intervals, `COUNT`, `UNTIL`, `BYMONTH`, `BYMONTHDAY`
(including negatives), `BYDAY` (including ordinals), `BYSETPOS`, `BYYEARDAY`
and `WKST`.

Rules carry a per-rule calendar: Gregorian or Hijri (Umm al-Qura, civil and
tabular). Hijri rules interpret month and day anchors in that calendar and
convert occurrences back to Gregorian civil dates. All dates are civil
`YYYY-MM-DD` strings backed by `java.time.LocalDate`, never UTC instants.

## Architecture

```
packages/android/app/src/main/java/app/takalif/
  core/           Pure domain: dates, timezones, calendars, RRULE, generator,
                  statistics, backup/CSV/VTODO interop, schedule text helpers.
  data/           Room entities, DAOs, schema, migrations and repository.
  notifications/  Local AlarmManager reminders, notification actions, boot rescheduling.
  widget/         Glance home-screen widget and its pure display model.
  ui/             Jetpack Compose screens, view model and shared pickers.
```

- `app.takalif.core` has no Android or database dependencies; all recurrence,
  schedule, statistics and backup-validation logic lives there and is covered
  by pure JVM golden tests.
- All SQL lives in `data/Daos.kt`; `TakalifRepository` owns transactions,
  domain mapping and invariants.
- Materialisation is memoised by day, rollover, settings and a mutation
  revision. `TakalifViewModel` holds shared app state and screens observe it.
- UI identity: Compose BOM `2026.06.01` (Material 3 `1.4.0`, the newest stable
  line compatible with compileSdk 36 / AGP 8.13; Material 3 `1.5.0` requires
  compileSdk 37 and AGP 9.1), custom brand colour schemes, shapes and the
  bundled IBM Plex Sans Arabic typeface (SIL OFL 1.1). Appearance is a
  device-local preference: brand palette by default, optional Android 12+
  dynamic colour.
- Room schema is version 2 (migration adds per-rule pause state). Exported
  schemas are committed under `packages/android/app/schemas/`. Schema changes
  bump the version and ship an explicit migration — never destructive.
- The Glance widget dependency excludes WorkManager and the manifest strips
  WorkManager's network/wake-lock/foreground-service permissions, preserving
  the no-network promise; widget refreshes run directly on ledger mutations.
- English and Arabic string catalogs are checked by a parity test (keys and
  format placeholders); Arabic schedule text and quick-add parsing live in
  `app.takalif.core` so they stay pure and testable.

## Privacy and data

- The ledger lives in one local SQLite database. There are no accounts, no
  server, no analytics, and no `INTERNET` permission (nor network-state,
  wake-lock or foreground-service permissions). Android Auto Backup and
  device-to-device transfer are disabled.
- **JSON backup** exports and restores the complete dataset with validation
  before anything is replaced. **CSV** exports the ledger for spreadsheets.
  **CalDAV `VTODO`** exports schedules with their RRULEs. All use the system
  file picker.
- Backups keep the `v0.1.0` field names; paused state is an optional additive
  field emitted only when paused.
- Migration policy: **never lose history.** Historical occurrence rows are
  never dropped or rewritten by a migration.

## Build and test

Requires JDK 21 and the Android SDK (platform 36, build-tools 36.0.0).

```bash
cd packages/android
./gradlew test               # debug + release unit tests (JVM + Robolectric)
./gradlew assembleDebug      # debug APK
./gradlew assembleDebug assembleRelease --no-daemon
```

The debug APK is written to `app/build/outputs/apk/debug/app-debug.apk`. CI
runs `./gradlew test assembleDebug assembleRelease --no-daemon`, uploads the
debug APK, and gates every pull request. Compose UI tests live under
`app/src/testDebug/`; theme render tests cover light/dark/dynamic, RTL and 200%
font scale, and pure contrast tests lock the brand palette to WCAG AA.
Robolectric's SDK runtime jars are provisioned through Gradle configurations
and copied into `app/build/robolectric-deps`, so unit tests run offline without
fetching Maven artifacts at test time.

## Releasing

Pushing a tag matching `vMAJOR.MINOR.PATCH` on `main` triggers
`.github/workflows/release.yml`: it validates four repository secrets
(`ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`,
`ANDROID_KEY_PASSWORD`), runs tests and `assembleRelease`, verifies the APK
signature and package/version, and publishes a GitHub release with
`takalif-vX.Y.Z.apk`.

Local release builds read signing material from `TAKALIF_KEYSTORE_PATH`,
`TAKALIF_KEYSTORE_PASSWORD`, `TAKALIF_KEY_ALIAS` and `TAKALIF_KEY_PASSWORD`, or
from an untracked `packages/android/keystore.properties`. Keystore files are
gitignored and must never be committed. Without credentials the release build
still runs and produces `app-release-unsigned.apk`. Never move or reuse a
published release tag.

## Project scope and history

The frozen TypeScript server/PWA/desktop/companion line is kept at git tag
`v0.1.0` and is not developed on `main`; the Android app is the whole product.
Out of scope by design: one-off tasks, meetings, quotas ("3x per week"), default
streaks, accounts, sync, cloud features and servers.
