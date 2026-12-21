# Takalif — Android-Only, Fully-Native Overhaul (Plan)

**Status:** Approved — Option B (native Kotlin + Jetpack Compose), minSdk 26, plain Kotlin, Phase 1 as one PR with multiple commits.
**Date:** 2026-12-07
**Progress (2026-12-21):** Phases 0–7 implemented — native core, Room repository, Compose UI, local reminders, backup/export, the TypeScript line removed, and the tag-triggered signed release APK workflow with a download-first README.
**Note:** This is the original decision plan, kept as a historical record. Names such as `packages/core` refer to the frozen `v0.1.0` line. For the current architecture see [architecture.md](architecture.md) and [ADR 0020](adr/0020-edge-only-android-app.md).
**Goal:** Takalif becomes a single Android app, native, fully offline, no server, no network, no pairing. Best-in-class design and smoothness are now the priority; code reuse is secondary.

---

## 1. What we keep, what we delete

### Keep (the spec, not the code)
- The **domain model and invariants** in `AGENTS.md` §4 and `docs/adr/`: `LocalDate`, frozen terminal states, `createdDate`, versioned schedules, day rollover, skip periods, adherence formula. These are the product.
- The **102 core tests** as the *specification* for the port — they define correct behaviour; they will be rewritten in Kotlin, not translated blindly.
- The **UI information architecture** (Today, Calendar, Tasks, Stats, Settings) — the layout stays; the implementation changes.

### Delete (everything that existed to serve or wrap)
- `packages/server` — HTTP API, SQLite, auth, TLS, firewall, reminders tick.
- `packages/desktop` — Tauri shell + sidecar.
- `packages/web` — React PWA.
- `packages/companion` — Capacitor shell, `PinnedHttpPlugin`, QR scanning, pairing.
- All network/transport code: `connection.ts`, `pinnedHttp.ts`, `sync.ts`, `offline.ts`, `scan.ts`, `pairing.ts`.
- Docker, docker-compose, CI `docker` job.

### What does NOT change
- The domain invariants (§4). One writer on one device makes them *easier* to hold, not harder. Terminal states stay frozen; nothing materialises before `createdDate`; schedule edits still version.

---

## 2. The stack decision (the one that gates everything)

You said: not locked into the current UI, heavy UI/UX work ahead, "best for great design and smooth experience." That rules out WebView-based reuse. Three options:

### Option A — Capacitor + local SQLite (fast, reuses TS core + React UI)
Keep React in a WebView, swap the server for on-device SQLite. ~90% code reuse, 2–3 weeks. **But:** the UI still runs in a WebView, and you've explicitly said the UI needs heavy work — polishing a WebView to native feel is the hardest kind of polish. This is the "ship fast" option, not the "best feel" option.

### Option B — Native Kotlin + Jetpack Compose (recommended)
The proper Android stack. Compose + Material 3 for UI (best design tooling, smoothness, accessibility), Room for SQLite, `WorkManager`/`AlarmManager` for reminders, SAF for backup/export. Port `@takalif/core` to Kotlin — it's ~5 small files of pure logic, and `java.time.LocalDate` is *better* suited to D2's civil-date invariant than JS `Date` ever was. RRULE via `ical4j` (mature Java library); Hijri month-walking ported directly (~80 lines, already specified by golden tests).

- **Pros:** genuinely native feel and design; best notification/background story; best performance; the UI overhaul happens in the tool best suited to it; Kotlin's type system + `java.time` make the date invariants *compile-time* rather than convention.
- **Cons:** loses the React UI and TS core as code (kept as *spec*); ~5–7 weeks; ical4j RRULE parity must be verified against rrule.js outputs.

### Option C — Flutter
Single codebase, great feel, but core is TS → Dart port, and Flutter's Android integration (notifications, SAF, widgets) is a second-class citizen vs native. No clear win over B for an Android-only app.

**Recommendation: Option B.** Your priority order (design/smoothness first, reuse second) makes this the only honest answer. The TS core is small enough that porting is mechanical rather than risky, and Compose is where the UI overhaul you want actually pays off. Option A stays as the fallback if a deadline forces it.

### Optional: KMP instead of plain Kotlin
If iOS is even a *maybe* later, Kotlin Multiplatform shares the ported core between Android and iOS at ~10% extra setup cost. Android-only today → plain Kotlin; mention KMP only if iOS re-enters scope.

---

## 3. New ADR: `docs/adr/0020-edge-only-android-app.md`

Supersedes ADR 0006 (LAN/server) and D9/D10/D12. Key statements:
- **The device is the source of truth.** One writer, one SQLite file, no server, no accounts, no auth.
- **Timezone is device-local** (revising D3) — with one device there is no fork risk. Auto-detected on first launch, user-editable.
- **Day rollover (D4), frozen terminal states (§4.2), `createdDate` (§4.3), versioned schedules (§4.4) all stay.**
- **Reminders move from server-side (web push + ntfy) to local Android notifications** via `AlarmManager`/`WorkManager`. ntfy becomes an *optional* outbound channel; email stays listed-only.
- **Backup is the user's responsibility** (JSON export). TLS/pairing/fingerprint/firewall machinery is deleted.

---

## 4. Phased plan of action (split into parts, as requested)

### Phase 0 — Freeze and branch (½ day)
- Merge PR #47 to `main`; tag `v0.1.0` (last "server era" release, desktop + PWA recoverable).
- Create branch `feat/android/native`. Keep `packages/core` (TS) on `main` as the spec until parity is proven.

### Phase 1 — Port the core domain to Kotlin (5–7 days, highest risk, gate on test parity)
Port in this order, each with its golden tests ported first:
1. `dates.ts` → `java.time.LocalDate` wrappers (validation, addDays, addMonths, zonedTimeToUtc, isWithin). `java.time` makes D2's civil-date invariant *compile-time*.
2. `calendars.ts` → Hijri conversion via `Intl` equivalent (`java.time.chrono.HijriChronology`? Java's `HijriChronology` is civil-only; keep our ICU-via-`android.icu` binary search for Umm al-Qura). Port `toHijri`/`toGregorian`/`hijriMonthLength` verbatim.
3. `rrule.ts` → RRULE via `net.fortuna.ical4j` (`RecurrenceRule`), with the same `CALENDAR=` stripping and `EXDATE` handling. **Gate:** a parity test suite comparing ical4j output to `rrule.js` output on the existing golden cases (daily/weekly/monthly/Hijri/BYSETPOS/BYMONTHDAY 30) — if any diverge, fix before proceeding.
4. `generator.ts` + `applyPlan.ts` → port with idempotency + terminal-freeze tests.
5. `stats.ts` → adherence, streaks, trends, reports.
6. `types.ts` → data classes.

**Risk gate:** no Phase 2 work starts until the ported core's tests pass at parity with the TS suite.

### Phase 2 — Room database + repository (2–3 days)
- Room entities matching `schema.sql` (rules, rule_versions, occurrences, skip_periods, exceptions, settings). Migrations via Room's `Migration`.
- Port `repo.ts` SQL into DAOs + a `Repository` class. SQL is reused verbatim.
- `materialize()` becomes a repository method called on app start and on `ON_RESUME`.

### Phase 3 — UI in Jetpack Compose (2–3 weeks, screen by screen)
Order: Today → Tasks (create/edit) → Calendar → Stats → Settings. Each screen ships with its own instrumented + screenshot tests. Material 3 theming, dynamic color, RTL for Arabic (D17 — CSS logical properties become Compose's `Arrangement`/`Alignment`).

### Phase 4 — Notifications on device (2–3 days)
- `AlarmManager` with `setExactAndAllowWhileIdle` for each occurrence's reminder time; reschedule on rule edit/archive and settings change; cancel on archive.
- Survives app death and Doze — strictly better than the server tick for a phone.
- Optional ntfy outbound channel (settings toggle) for users who want cloud delivery; drop VAPID.

### Phase 5 — Backup / export (1–2 days)
- JSON restore, CSV ledger, VTODO schedules via Android Storage Access Framework (SAF) — user picks the destination, including their own cloud drives, with no code from us.
- "Restore replaces everything" confirmation stays.

### Phase 6 — Delete the TS line (½ day, only after parity)
- Remove `packages/server`, `packages/desktop`, `packages/web`, `packages/companion`.
- Keep `packages/core` (TS) on `main` as the reference spec until Phase 1's parity tests pass; then archive it (or delete — your call).
- Root scripts: Gradle only.

### Phase 7 — Release (1 day)
- Tag-triggered workflow: signed release APK (keystore in GitHub secrets), attached to a GitHub release. README rewritten: "download APK, install, done."

---

## 5. Risks & mitigations

| Risk | Mitigation |
|---|---|
| ical4j RRULE parity with rrule.js | Parity test suite on the existing golden cases is the Phase 1 gate; no Phase 2 starts until green |
| Hijri binary search / month lengths | Ported verbatim from `calendars.ts`; the round-trip test (730/730) comes with it |
| Day rollover + timezone on device | `java.time.ZoneId` + `ZonedDateTime`; same math, better types |
| Notifications under Doze | `AlarmManager.setExactAndAllowWhileIdle`, not WorkManager periodic |
| Backup loss on uninstall | SAF lets the user save to their own cloud drive; document it |
| Scope creep back to "server" | §7 of this plan: no accounts, no sync, no cloud |

---

## 6. Decisions (locked 2026-12-07)

1. **Stack:** Option B — native Kotlin + Jetpack Compose. Approved.
2. **minSdk:** 26 — `java.time` without desugaring, drops ~5% of very old devices.
3. **KMP:** plain Kotlin today; KMP only if iOS re-enters scope.
4. **Phase 1:** one PR, multiple commits (dates/calendars → rrule → generator/stats → stats), each commit gated on its own tests.

---

## 7. What I will NOT do

- Add accounts, sync, cloud, or multi-device. You removed the server; re-adding a sync story undoes the simplification.
- Re-implement recurrence differently. It's the same algorithm, different language, gated by parity tests.
- Touch the Hijri calendar logic's *semantics* — only its language changes.
- Keep the TS core as a runtime dependency. It becomes the spec, then gets archived.

---

## 8. Estimated size

~5–7 focused weeks across 7 phases, ~8–10 PRs. The bulk is Phase 1 (core port with parity) and Phase 3 (Compose UI). Phases 0, 5, 6, 7 are days, not weeks.

---

## 9. First concrete step (once you confirm)

Create branch `feat/android/native`, scaffold an Android Studio project (Kotlin, Compose, Room, minSdk 26, targetSdk 36), port `dates.ts` + `calendars.ts` with their tests as the very first PR. That PR is the proof that the porting strategy works before any larger commitment.
