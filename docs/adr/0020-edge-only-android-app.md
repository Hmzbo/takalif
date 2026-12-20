# ADR 0020 — Edge-only Android app

**Status:** Accepted
**Supersedes:** [ADR 0006](0006-pwa-and-self-hosted-server.md) (PWA + self-hosted server), [ADR 0008](0008-container-packaging.md) (container packaging), [ADR 0019](0019-offline-companion.md) (offline companion)

---

## Context

The `v0.1.0` line assumed a home server as the source of truth, with a PWA, a
Windows desktop shell and an Android companion as replicas (ADR 0006, ADR 0019).
That bought multi-device sync at the cost of running, securing and updating a
server — Docker, LAN pairing tokens, firewall rules, TLS/reverse-proxy guidance
and a background reminder tick — for a single-user product whose primary use
happens on one phone.

Real usage showed the phone is where the commitment is checked off, and the
server is often asleep when it is needed. Android's local capabilities
(`Room`, `AlarmManager`, local notifications, Storage Access Framework) cover
the whole product without a network. The Android-native overhaul plan
(2026-12-07) re-scoped Takalif as a single on-device app and was approved.

---

## Decision

**The device is the source of truth.** One app, one writer, one SQLite file
(Room), no server, no accounts, no auth, no network permission.

1. **Stack.** Native Kotlin + Jetpack Compose, Material 3, Room, `minSdk` 26,
   `targetSdk` 36. Plain Kotlin; Kotlin Multiplatform only if iOS re-enters
   scope.
2. **Domain core.** The pure domain is ported to `app.takalif.core` and backed
   by the ported golden tests. Recurrence expansion lives behind one seam in
   `core/Rrule.kt`, implemented directly (ical4j was evaluated and dropped).
   The Hijri support keeps the same semantics: Umm al-Qura default via an
   embedded table (1200–1800 AH, civil fallback outside), civil/tbla variants
   selectable per rule.
3. **Timezone is device-local state (revising the server-era D3 rule).**
   Auto-detected from the device once on first launch, stored in
   `settings.timezone`, and user-editable from then on. With one device there is
   no second zone to fork the ledger; all day-boundary logic still reads only
   the stored value.
4. **Invariants stay.** Frozen terminal states, nothing before `createdDate`,
   versioned schedule edits, day rollover at `D+1` in the stored timezone, skip
   periods, and the adherence formula are unchanged.
5. **Reminders are local Android notifications.** `AlarmManager` alarms are
   rescheduled on mutation, app start and boot; there is no web push, VAPID or
   server-side tick. ntfy remains an optional future outbound channel; the
   stored ntfy settings fields are kept only for backup compatibility.
6. **Backup is the user's responsibility.** JSON backup and restore, CSV ledger
   and `VTODO` schedules go through the Storage Access Framework. The JSON
   envelope keeps the `v0.1.0` field names, so backups move between the frozen
   server line and the app in either direction. Restore replaces the dataset
   after explicit confirmation. TLS/pairing/fingerprint/firewall machinery is
   deleted.
7. **The TypeScript line is frozen at tag `v0.1.0`.** After parity, `main`
   carries only the Android app; the server/PWA/desktop/companion packages and
   the TS core are removed. Tag `v0.1.0` preserves the old code and
   documentation for existing server users.

---

## Consequences

**Positive**

- Zero-setup install: one APK, no server, no account, no network. Works in
  airplane mode and on a phone that never leaves the house.
- One writer means the consistency story is trivial: Room transactions, no sync
  protocol, no auth surface, no pairing tokens, no container to patch.
- Local reminders fire without a client open and without a cloud dependency.
- `java.time` makes civil-date handling a type-level guarantee; the Kotlin core
  is exhaustively testable exactly like the TS core was.

**Negative — accepted**

- Single device only: moving to a new phone means exporting JSON and restoring
  it there; there is no automatic multi-device sync.
- The user owns backups. Uninstalling or losing the device loses the ledger
  unless a backup was exported; the app cannot recover data from a server.
- The `v0.1.0` server/PWA/desktop tooling is no longer maintained on `main`;
  fixes for the server era require checking out the tag.
- Desktop use is out of scope for now; Android is the only supported target.

---

## Alternatives considered

### Keep the server line alongside the app

- **For:** existing desktop users keep their setup.
- **Against — rejected:** it keeps Node, pnpm, Docker, LAN pairing auth and a
  second architecture alive for a single-user product, doubles CI, and every
  change would have to be made twice. The tag and release keep it recoverable.

### Option A — Capacitor shell with local SQLite

- **For:** reuses the React UI and TS core; fastest to ship.
- **Against — rejected:** the UI still runs in a WebView, and the overhaul's
  priority is a best-in-class native feel and smoothness. Polishing a WebView
  is the hardest kind of polish.

### Option C — Flutter

- **For:** one codebase for mobile platforms.
- **Against — rejected:** still requires porting the TS core to Dart, and
  Android integration (local notifications, alarms, SAF) is less direct than
  native Kotlin.

### Kotlin Multiplatform from day one

- **Against — deferred:** it adds setup cost for an Android-only product. Plain
  Kotlin keeps the core pure, so extracting it later remains straightforward if
  iOS re-enters scope.

### PWA-only (no install)

- **Against — rejected:** unreliable background reminders on mobile browsers
  and no native alarm/notification behaviour; the phone must work offline with
  reliable reminders.
