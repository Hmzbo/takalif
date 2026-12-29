# Features

Detailed, behaviour-level descriptions. For the reasoning behind each, see the
[architecture decisions](adr/index.md).

---

## 1. Scheduling

In the app, rules are called **Recurring tasks** — one list header, `task` per
item. Time away is never a task. The domain names below stay as code.

### Creating a rule

A rule needs a title and a schedule. Everything else is optional. The schedule
builder speaks plain language instead of RRULE syntax: pick **Every day**,
**Weekdays**, **Weekly** or **Monthly**, tap the days on a grid (for example
Monday and Friday, or the 12th, 13th and 14th), and optionally restrict the
months — including skipping a month such as **every month except December**.
Monthly rules can also anchor on an nth weekday (**second Tuesday**, **last
Friday**) or the **last day** of the month, and every simple rule can end
**never**, **on a date** or **after a number of times**.
The preview card shows the resulting schedule as a sentence plus the next three
occurrence dates, computed through the same RRULE expander as the ledger.
Calendar is chosen before the schedule because month and day anchors are read in
that calendar. Due and reminder times offer quick-pick chips for common times,
and the date/time fields use pickers rather than free text.
Raw RFC 5545 RRULEs remain available under **Advanced** for power users and
existing custom rules; COUNT, UNTIL, BYSETPOS and negative BYMONTHDAY rules are
also described in plain language in task lists. Under the hood the examples are
stored as:

```
title       Workout
rrule       FREQ=DAILY
dtstart     2026-01-01
calendar    GREGORIAN
```

```
title       Rent
rrule       FREQ=MONTHLY;BYMONTHDAY=1
due_time    09:00
```

```
title       Club night
rrule       FREQ=WEEKLY;BYDAY=TU;INTERVAL=2
```

```
title       Tennis
rrule       FREQ=DAILY;INTERVAL=15
```

```
title       Fast
rrule       FREQ=MONTHLY;BYMONTHDAY=13,14,15;CALENDAR=ISLAMIC-UMALQURA
```

```
title       Fast Mondays and Fridays
rrule       FREQ=WEEKLY;BYDAY=MO,FR
```

The RRULE is validated at creation. A malformed one is rejected immediately —
never accepted and then quietly produce nothing.

### Editing a rule

Editing opens a new *version* with an `effective_from` date. Settled occurrences
keep pointing at the version that produced them, so history is never
reinterpreted.

**Edit preview.** Before applying a schedule change, the form calls
`TakalifRepository.previewRuleEdit` and shows a confirmation sheet with what the
change would do from the chosen `effectiveFrom` date: the pending dates the new
schedule would add, the pending occurrences it would withdraw, and the pending
rows it would neutralise as skipped. The user can keep editing or apply the
change; history is never rewritten.

### Pausing, duplicating, archiving and restoring

- **Pause** stops a rule from generating future occurrences while keeping it
  active and keeping all history. Future pending rows are withdrawn; **Resume**
  refills the window from the resume day, recording the paused span as rule
  exceptions so it is never backfilled as missed.
- **Duplicate** copies the rule definition (schedule, calendar, times, notes,
  category) into a new rule whose history starts today, with no copied ledger
  rows.
- **Archive** is a soft delete. The rule stops generating, and its history
  remains fully queryable — which matters, because reports that silently lose
  archived rules are reports you cannot trust.
- **Restore** brings an archived rule back as an active schedule without
  rewriting history or backfilling the archived span as missed.

These actions live in the task card overflow menu; archived rules remain in
their own section with Restore.

---

## 2. The day view

The primary screen. Everything due on a date, one tap to complete.

```
Today · Friday 2 October 2026
                                    1448 AH · 4/21

  ○ Workout                              daily
  ● Rent                                 1st of the month
  ○ Fast                                 13/14/15 of the month
  ○ Club night                           every 2nd Tuesday
```

Completed items are visible in place rather than hidden, so the day reads as a
record rather than a queue that empties. The day opens with a hero date and a
seven-day strip; the big check is the one-tap primary action (confirm haptic,
spring stamp, snackbar **Undo**), while Missed and Skipped live as secondary
actions. Once a day closes, its rows are locked and excusing a missed day is
the only change. First-run empty states offer quick-start templates, and long
absences surface a recovery sheet rather than a wall of failures. **New task**
opens the task form directly in one tap (also via the Today FAB), and the five
top-level pages can be navigated by swiping horizontally as well as with the
bottom bar.

Status is a chip row per item — Done, Missed, Skipped — so a mis-tap is one
tap away while the day is still open. After the day closes the row locks,
except the one deliberate exit: excusing a missed day.

Each occurrence can carry a short note — "gym instead", "felt strong" — set
from the day view. Notes are annotation, not ledger state: they change no
adherence figure and survive every materialisation.

---

## 3. Calendar

One tab after Today, defaulting to the week: seven day columns with titles
and statuses, tapping through to the day view for check-off. The month grid
shows status dots per day instead of titles — same jump. No time slots, no
dragging, no event creation: it is a ledger browser, not a calendar app.

Weeks start Monday; Hijri sub-labels follow the display calendar; layout
mirrors under RTL. Pending never reads as failure, skipped stays distinct.

---

## 4. Skipping and holidays

Marking a date range as away is one action, not one per occurrence.

```
Skip period: 2026-08-01 → 2026-08-21   reason: Summer holiday
```

Three behaviours follow, none requiring special-casing:

1. Occurrences in the range are materialised `skipped`, never `missed`.
2. They leave the adherence denominator entirely.
3. If you complete one anyway, it is promoted to `done` and counts as a success.

The skipped count is always shown next to the result:

```
20 / 30 · 8 skipped
```

This is deliberate. Hiding skips would make "skip everything" indistinguishable
from a perfect month, and a number you cannot trust is worse than a number you
dislike.

Ranges are managed in Settings → Time away, where they can be added ahead of a
trip and removed afterwards. Removing a range never rewrites settled rows.

---

## 5. Statistics

### Headline

```
September 2026                     adherence 66.7%
Workout      20 / 30          10 missed · 2 skipped
Rent         1 / 1            0 missed
```

### What is available

| Figure | Definition |
|---|---|
| Adherence | `done / (done + missed)` |
| Failure count | number of `missed` |
| Skip rate | `skipped / elapsed` |
| Lateness rate | `late / done`, for rules with a due time |
| Behind (7d / 30d) | misses in the trailing window |
| Trend | adherence per month |
| Streak | current, best, and best-run start (opt-in per rule) |

Full formulas and worked examples: [statistics.md](statistics.md).

### Recovery prompt

Return after a long absence and the app reports the gap rather than hiding it.
The occurrences are already recorded as `missed`; one action can excuse the whole
span as time away:

```
21 unlogged occurrences from 1 Aug to 21 Aug, recorded as missed.

  [ We were away — excuse all ]  [ Dismiss ]
```

Dismissing leaves the gap recorded as missed, and any individual day can still be
reviewed on Today.

---

## 6. Reminders

- Scheduled on-device with Android alarms (`AlarmManager`), so they fire whether
  or not the app is open, and survive reboot (a boot receiver reschedules them).
- Per-rule reminder time. Pending occurrences whose reminder instant is still
  ahead qualify, and each is reminded at most once — `reminded_at` is recorded
  only when a notification was actually shown.
- Exact alarms where exact-alarm access is granted (`setExactAndAllowWhileIdle`);
  without it the scheduler degrades to an inexact allow-while-idle alarm rather
  than failing.
- Notification permission is requested from Settings → Reminders, which also has
  **Send test**. Tapping a notification opens Today on that occurrence's date.
- Alarms are refreshed on app start, after every mutation (rule edit, pause,
  archive, settings change), and on boot. Archived rules, paused rules and
  terminal rows produce no alarm.
- Reminders are local only: no web push, no VAPID, no server tick, no account.
  The stored `email`, `ntfy_topic` and `ntfy_server` settings remain for
  backup-format compatibility and future outbound channels; nothing is sent
  today.

---

## 7. Data you can take with you

- **JSON** — complete backup and restore, including settings. Restore validates
  the file before touching a row, asks for confirmation because it replaces
  everything on the device, resets per-device `reminded_at`, and materialises the
  current window from the restored rules. Backups keep the `v0.1.0` field names,
  so they move between the frozen server line and the app.
- **CSV** — the complete occurrence ledger, for spreadsheets or analysis, with
  RFC 4180 quoting and formula-injection neutralisation.
- **CalDAV `VTODO`** — schedules with their `RRULE`, so another tool can pick up
  where this one leaves off.

All three go through Android's Storage Access Framework from Settings → Backup &
export: the user picks the file and destination, including their own cloud
drive, and the app needs no storage permission. Android Auto Backup and
device-to-device transfer are deliberately disabled, so the database never
leaves the device unless the user exports it.

The schema is documented, so the data is never hostage to the application.
