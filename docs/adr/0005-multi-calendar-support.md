# ADR 0005 — Per-rule calendars: Gregorian and Hijri

**Status:** Accepted

---

## Context

Commitments in the Islamic calendar — Ramadan, and the recurring fasts on the
13th, 14th and 15th of every Hijri month — cannot be expressed in a Gregorian
RRULE. Hijri months are 29 or 30 days and drift relative to the solar year, so
"the 13th of every month" has no fixed Gregorian anchor.

A global calendar preference is not enough either. A person may reasonably track a
tennis session every 15 days *and* a Hijri-monthly fast, at the same time.

---

## Decision

**The calendar is a property of the rule, not of the user.**

- `rules.calendar` is a per-rule enum: `GREGORIAN` (default) or an Islamic
  variant.
- `settings.default_calendar` is a display preference and the default for new
  rules. It does **not** constrain what a rule can be.

### The day sequence is calendar-agnostic

Internally, occurrences remain keyed by Gregorian civil date, which is already a
1:1 encoding of an absolute day. Calendars affect only:

1. how a rule's `BYMONTH` / `BYMONTHDAY` / `BYSETPOS` anchors are interpreted;
2. how a date is rendered.

**The ledger, generator and statistics do not change.** This is the payoff for
[ADR 0002](0002-civil-dates-not-utc-instants.md).

### RRULE extension

A `CALENDAR=` qualifier is accepted:

```
FREQ=MONTHLY;BYMONTHDAY=13,14,15;CALENDAR=ISLAMIC-UMALQURA
```

`expandRRule` interprets month- and day-anchored rules in the named calendar and
converts each target day back to a Gregorian civil date.

---

## Consequences

**Positive**

- Gregorian and Hijri commitments coexist naturally.
- No change to the ledger or the statistics.
- No new dependency: `Calendars.kt` is pure Kotlin. Civil and tabular months
  use arithmetic formulas; Umm al-Qura uses an embedded month-length table for
  1200–1800 AH generated from ICU, with civil arithmetic outside that range.
- Hijri month-end behaviour reuses the existing rule: day 30 skips 29-day months,
  exactly as day 31 skips February.

**Negative**

- Hijri→Gregorian inversion is computed from the arithmetic formulas or the
  embedded Umm al-Qura table rather than library date APIs. Verified exhaustively
  at 730/730 round-trips across two Gregorian years on both Umm al-Qura and
  civil.
- The variant choice is a product question, not a technical one, and it has real
  consequences for credibility. See below.

---

## Alternatives considered

### A global calendar setting

Rejected: cannot represent a user who tracks both.

### A separate ledger per calendar

Rejected: duplicates the statistics machinery and makes cross-calendar reporting
meaningless.

### A third-party date library

Rejected: the conversion is small and pure — a handful of arithmetic formulas
plus one month-length table — and a library would add a dependency for no gain.

---

## Which Islamic variant is the default

**Decided: Umm al-Qura is the default, with civil and tabular selectable per
rule.** (`DEFAULT_HIJRI` is `ISLAMIC_UMALQURA`.) This is a product decision,
not a technical one, and more consequential than it looks:

| Option | Behaviour | Trade-off |
|---|---|---|
| **Umm al-Qura** | Official in Saudi Arabia, followed widely | A published *table*; this app embeds 1200–1800 AH and falls back to civil outside that range |
| **Civil** | Pure arithmetic | Stable forever, but differs from Umm al-Qura by roughly a day, which users will notice |
| **Observational** | What people actually do | Cannot be predicted, so it cannot drive a recurrence engine |

Chosen: **Umm al-Qura default, civil and tabular selectable, observational
supported as manual confirmation only.**

---

## Deferred: fasting days begin at sunset

In Islamic practice a fasting day runs from **Maghrib on the previous day** to
**Fajr**. "Fast the 13th" *starts* at sunset on the 12th.

Modelling this correctly means shifting a rule's day boundary by the sunset time
for that date and location, which needs a location lookup or a user-supplied
coordinate.

Deferred deliberately. Until then a fasting rule behaves like any other rule with
a `due_time`.

---

## Also required

Right-to-left layout. Arabic is read RTL, so the UI must render correctly under
`LayoutDirection.Rtl`. Compose mirrors logical `start`/`end` modifiers, rows and
alignments when the layout direction flips; using logical rather than physical
left/right directions makes this mostly free — but only if it is adopted from
the start.
