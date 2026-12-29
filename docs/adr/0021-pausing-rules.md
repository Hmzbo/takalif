# ADR 0021 — Pausing rules without archiving

**Status:** Accepted

---

## Context

People take breaks from commitments without ending them: a holiday, an injury,
a busy season at work. Archiving already stops a rule and keeps its history, but
it is presented as a soft delete and sits in the archived section. Reusing
`active` for pause would conflate the two states and lose the ability to tell an
intentionally archived task from one that is merely resting. Deleting future
pending rows on pause is also necessary so a paused task stops appearing on
Today and in the calendar.

At the same time, schedule definition reuse matters: duplicating a rule is the
natural way to create a similar commitment without retyping its schedule, and
must not clone old ledger history.

---

## Decision

1. Add a per-rule `paused` boolean plus `paused_from` date, orthogonal to
   `active`. Paused rules stay `active` (so they are not archived), keep every
   historical occurrence, and have their future pending rows withdrawn. On
   resume, the dates the paused schedule would have produced are recorded as
   per-rule exceptions, so the normal materialiser refills the window from the
   resume day without backfilling the pause span as missed.
2. The generator and the reminder scheduler skip paused rules. Archiving clears
   the paused flag; restoring an archived rule brings it back active and
   un-paused, recording the archived span as exceptions so it is not backfilled
   as missed.
3. Duplicating a rule creates a new rule with a new id, a fresh version 1
   effective today and `created_date` today, copying the schedule definition
   (RRULE, start date, calendar, due/reminder times, streak opt-in, category and
   description) but no occurrences. The invariant "nothing exists before
   `created_date`" then guarantees a clean history.
4. The Room schema moves to version 2 with an additive migration adding
   `paused INTEGER NOT NULL DEFAULT 0` and nullable `paused_from TEXT`. Existing
   rows become un-paused.
5. JSON backup carries `paused` (and `pausedFrom` when known) only when true. A
   backup without the field restores as un-paused, so earlier backups keep their
   meaning. VTODO exports paused rules as `STATUS:CANCELLED` like archived
   rules.

---

## Consequences

**Positive**

- A break no longer requires archiving and later remembering to restore; pause
  and resume are reversible and visible in their own section.
- Settled occurrences are untouched by pause, resume, restore and duplicate;
  materialisation stays idempotent and history-preserving.
- Old backups restore unchanged, and backups of never-paused datasets stay
  byte-shape compatible with the `v0.1.0` fields.

**Negative**

- A paused rule's today row (if already materialised) remains until the day
  closes; pause is not a retroactive eraser for today.
- The backup gains one optional field; a strict `v0.1.0` reader may reject a
  file containing a paused rule. This is accepted because the Android app is the
  supported product line (ADR 0020) and the field is omitted whenever false.
- A schema migration must be maintained alongside future versions; it is
  additive and covered by the exported schema JSON.

---

## Alternatives considered

- **Reuse `active` for pause.** Rejected: archive and pause would be
  indistinguishable after reload, and restoring an archived task would conflict
  with resuming a paused one.
- **Delete future occurrences on archive only and leave paused rows visible.**
  Rejected: paused tasks would still show as expected work on Today and in the
  calendar, defeating the point of pausing.
- **Copy occurrences when duplicating.** Rejected: it would clone settled
  history into a different rule and break the expectation that a duplicate is a
  fresh commitment starting today.
