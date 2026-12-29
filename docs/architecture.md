# Architecture

## 1. Shape

```
        ┌──────────────────────────────────────────────┐
        │  Jetpack Compose UI  (Today, Calendar,       │
        │  Tasks, Stats, Settings)                     │
        └───────────────┬──────────────────────────────┘
                        │ suspend calls
                        ▼
        ┌──────────────────────────────────────────────┐
        │  TakalifRepository  (transactions, domain    │
        │  mapping, validation, materialisation)       │
        └───────┬───────────────────────────┬──────────┘
                │                           │
     ┌──────────▼──────────┐     ┌──────────▼──────────┐
     │  app.takalif.core   │     │  Room DAOs +        │
     │  pure domain        │     │  SQLite on device   │
     └─────────────────────┘     └─────────────────────┘

        AlarmManager ──▶ ReminderReceiver ──▶ local notification
        (ReminderScheduler, rescheduled on start/mutation/boot)
```

**One device, one SQLite file, one writer.** No server, no network permission,
no accounts, no sync. See [ADR 0020](adr/0020-edge-only-android-app.md).

---

## 2. The layers

All paths below are under
`packages/android/app/src/main/java/app/takalif/`.

### `core/` — pure domain

No I/O. No Android framework. No database. No clock unless injected.
Most of it runs as plain JVM Kotlin tests.

This is the most important structural constraint in the repository, and it exists
for one reason: **the parts that are hard to get right are the parts that must be
exhaustively testable.** Recurrence expansion, the occurrence generator, and the
statistics are all subtle. Making them pure means they can be tested as tables of
input → output rather than through a stack of mocks.

| Module | Responsibility |
|---|---|
| `Dates.kt` | Civil-date arithmetic (`YYYY-MM-DD`, `java.time.LocalDate` based) |
| `Timezones.kt` | Wall-clock ↔ instant conversion in a stored IANA zone |
| `Calendars.kt` | Gregorian/Hijri conversion, pure arithmetic + embedded table |
| `UmmAlQuraData.kt` | Umm al-Qura month-length table (1200–1800 AH) |
| `Rrule.kt` | The only file that knows recurrence syntax |
| `Types.kt` | Domain types and the status model |
| `Generator.kt` | The occurrence planner |
| `ApplyPlan.kt` | Pure plan application, used by tests |
| `Stats.kt` | Adherence, streaks, trends, reports |
| `Interop.kt` | Backup validation, CSV ledger, VTODO schedules |
| `RruleText.kt` | Presets, structured schedule builder and RRULE text for the task form |

### `data/` — persistence and repository

- `Entities.kt` / `Daos.kt` / `TakalifDatabase.kt` — Room entities, DAOs and the
  SQLite database. **All SQL lives in `Daos.kt`.**
- `TakalifRepository.kt` — owns transactions, maps entities ↔ domain types,
  validates input, runs the generator before every ledger read or write, and
  implements export/restore. Screens call the repository and never touch DAOs.

### `notifications/` — local reminders

- `ReminderPlan.kt` — pure planner: pending occurrences whose rule has a
  reminder time and whose instant is still ahead, resolved in the stored zone.
- `ReminderScheduler.kt` — one `AlarmManager` `RTC_WAKEUP` alarm per reminder
  (`setExactAndAllowWhileIdle` where exact-alarm access allows, otherwise
  `setAndAllowWhileIdle`); stale alarms cancelled via a persisted id set.
- `ReminderReceiver.kt` — fires on the alarm, shows the notification and marks
  `reminded_at` only when a notification was actually shown.
- `ReminderNotifications.kt` — notification channel and permission state.
- `BootReceiver.kt` — reschedules alarms after reboot.

### `ui/` — Jetpack Compose client

Material 3, dynamic colour, five swipeable pages: **Today**, **Calendar**,
**Tasks**, **Stats**, **Settings**, with the bottom bar kept in sync.
`TakalifViewModel.kt` preloads and shares the small app-wide state (settings,
today, rules, time away, revision) so switching pages does not re-query it and
a mutation refreshes once. A full-screen `TaskFormScreen` opens directly from
Today or Tasks without bouncing through a list. `Format.kt` and `CalendarMath.kt`
hold display-only helpers; screens contain no date arithmetic of their own.
`BackupSection.kt` wires JSON backup, CSV ledger and VTODO export plus restore
through the system file picker (Storage Access Framework), so no storage
permission is needed and the user chooses the destination. Settings is a lazy
list and the IANA timezone catalog is loaded off the main thread only when the
picker opens.

---

## 3. Source of truth

**The device.** Everything lives in the app's Room database (`takalif.sqlite`);
there is no server and no network permission in the manifest. Android Auto
Backup and device-to-device transfer are disabled (`allowBackup="false"` plus
extraction rules), so exporting a JSON backup is the only way data leaves the
phone.

Consequences:

- Clearing app data or uninstalling wipes the ledger unless the user exported a
  JSON backup. Backup is the user's responsibility; Settings → Backup & export
  is where it happens.
- Statistics always reflect the local ledger directly, with no replication
  delay or conflict resolution.
- Reminders are scheduled on-device and fire without the app being open.

---

## 4. The materialisation step

Every repository operation that reads or writes the ledger runs the generator
first.

```
operation ──▶ generatePlan(state, now) ──▶ apply in one transaction
                     │
                     ▼
                GeneratorPlan -> DaySnapshot / report / write result
```

The generator is a pure function over committed state and an injected clock. It
returns a plan; it touches nothing.

```kotlin
generatePlan(
    GeneratorInput(
        settings = settings,
        rules = rules,
        versions = versions,
        skipPeriods = skipPeriods,
        exceptions = exceptions,
        occurrences = occurrences,
        now = now,
    ),
) -> GeneratorPlan(
    today, window, toInsert, toUpdate, toDelete, sweep, recovered,
    recoveryPrompt, failedRules,
)
```

The repository applies the plan atomically inside a Room transaction. A reader
therefore never observes a half-materialised window. Repeated reads reuse a
memoised plan (a no-op copy after the first pass) until a repository mutation,
a settings change or the rollover boundary invalidates it, so concurrent reads
share one generator pass and `ReminderScheduler` does not materialise twice.

**Why run it on every operation?** It is a pure function over a bounded window —
roughly 45 days of occurrences. That is fast and idempotent, so re-running does
no work. There is no cron job or background materialiser to maintain, and no
"server was down" state to reason about.

---

## 5. Why recurrence is behind a seam

`core/Rrule.kt` is the **only** file that knows recurrence syntax. Every other
module calls `expandRRule`:

```kotlin
fun expandRRule(
    rrule: String,
    dtstart: LocalDate,
    from: LocalDate,
    to: LocalDate,
    calendar: CalendarKind = CalendarKind.GREGORIAN,
): List<LocalDate>
```

The parser and expander are implemented directly rather than via a third-party
library (ical4j 4.x was evaluated and dropped). Keeping them behind one function
means:

- swapping implementations is a one-file change;
- the generator can be tested without depending on library behaviour;
- the calendar extension in [calendars.md](calendars.md) is an adapter concern,
  not something smeared through the domain.

---

## 6. Timezone model

The timezone is **stored app state**, not a live device read.

It is auto-detected from the device once on first launch and written to
`settings.timezone`; from then on it is user-editable in Settings. Day
boundaries resolve in that stored zone. With one device there is no second
zone to disagree about "today", so the server-era rule (ADR 0006) is revised by
[ADR 0020](adr/0020-edge-only-android-app.md). See [data model](data-model.md)
for the rollover.

---

## 7. Consistency and concurrency

One user, one process, one SQLite file via Room.

- The generator runs inside the same transaction that applies its output, so a
  reader never sees a partial window.
- Room's SQLite write serialisation plus DAO-level `status = 'pending'` guards
  keep terminal rows frozen even under overlapping writes.
- There is no distributed consistency problem to solve, because there is only
  one writer on one device.

---

## 8. Deployment

Install the signed APK from the [latest GitHub
release](https://github.com/Hmzbo/takalif/releases/latest). Each
`vMAJOR.MINOR.PATCH` tag triggers `.github/workflows/release.yml`, which runs
the tests, builds a signed release APK, verifies its signature, package and
version, and attaches `takalif-vX.Y.Z.apk` to the GitHub release. Signing
material lives in repository secrets; see [`releasing.md`](releasing.md).

Build from source with JDK 21 and the Android SDK (platform 36, build-tools
36.0.0):

```bash
cd packages/android
./gradlew test assembleDebug
```

The debug APK is written to
`packages/android/app/build/outputs/apk/debug/app-debug.apk` and installs with
`adb install` or by copying it to the device. CI runs the same tests, assembles
debug and unsigned release builds, and uploads the debug APK as an artifact.

The frozen `v0.1.0` release (Docker server, PWA, Windows desktop app, Android
companion) lives at the `v0.1.0` tag; its code and documentation are preserved
there and are not part of `main`.
