# Agents.md

Guidance for humans and AI agents working in this repository.

Read this before writing code. It describes how the project is structured, the
invariants that must hold, and the git workflow we require.

---

## 1. What this project is

Takalif tracks **recurring commitments** — daily, weekly, monthly — and
measures how faithfully they were kept over time.

Two distinct objects:

- **The rule**: a calendar-grade recurrence ("every 2nd Tuesday", "the 1st of
  the month"), stored as RFC 5545 RRULE.
- **The ledger**: a material record of every *expected* occurrence, each ending
  `done` / `missed` / `skipped`, retained indefinitely.

The check-off is trivial. The product is the expected-vs-actual ledger and the
statistics over it.

The app is a **single, native Android app** (Kotlin + Jetpack Compose, Room on
device): fully offline, one writer, one SQLite file, no server, no accounts, no
network permission. It is the whole product. See `docs/adr/0020-edge-only-android-app.md`.

**Scope boundaries are deliberate.** This is not a calendar, not a to-do app,
and not a quota-based habit tracker. See `docs/adr/` for the full rationale.

---

## 2. Repository layout

```
packages/
  android/            The app. Open this directory in Android Studio.
    app/src/main/java/app/takalif/
      core/           Pure domain. No I/O, no Android framework, no database.
        Dates.kt           civil-date arithmetic over java.time.LocalDate
        Timezones.kt       wall-clock <-> instant helpers in a named zone
        Calendars.kt       Gregorian/Hijri conversion (pure arithmetic + table)
        UmmAlQuraData.kt   embedded Umm al-Qura month-length table
        Rrule.kt           the ONLY file that knows RRULE syntax
        Types.kt           domain types and the status model
        Generator.kt       the occurrence planner
        ApplyPlan.kt       pure plan application, used by tests
        Stats.kt           adherence, streaks, trends, reports
        Interop.kt         backup validation, CSV ledger, VTODO schedules
        RruleText.kt       presets and RRULE text for the task form
      data/           Room entities, DAOs, database bootstrap, repository.
        Entities.kt / Daos.kt / TakalifDatabase.kt
        TakalifRepository.kt   transactions, domain mapping, invariants
      notifications/  Local reminders (AlarmManager + receivers).
      ui/             Jetpack Compose screens and display helpers.
    app/src/test/       Pure JVM + Robolectric unit tests.
    app/src/testDebug/  Compose UI tests (ui-test-manifest is debug-only).
    app/schemas/        Exported Room schema (keep in sync with migrations).
docs/
  adr/                  Architecture decision records.
```

`app.takalif.core` is pure **by design**. This is what makes the generator and
the statistics exhaustively testable without a database, and it is the most
important structural constraint in the repository.

The frozen TypeScript server/PWA/desktop/companion line lives at tag `v0.1.0`
in git history. It was removed from `main` after the Android port reached
parity (ADR 0020). Do not resurrect it.

---

## 3. Setup

Requires **JDK 21** and the **Android SDK** (platform 36, build-tools 36.0.0).
There is no Node or pnpm step.

```bash
cd packages/android
./gradlew test               # all unit tests (debug + release)
./gradlew assembleDebug      # debug APK
./gradlew testDebugUnitTest --tests "app.takalif.core.GeneratorTest"
```

`JAVA_HOME` must point at JDK 21 and `ANDROID_HOME` at the Android SDK. On
Windows use `gradlew.bat` (or `./gradlew` from Git Bash). The debug APK lands at
`app/build/outputs/apk/debug/app-debug.apk`.

Release signing and publishing are described in `docs/releasing.md`. Keystore
material (`*.jks`, `*.keystore`, `keystore.properties`) is gitignored and must
never be committed.

---

## 4. Domain invariants

These are not style preferences. Breaking any of them silently corrupts user
data. Every one is covered by a test in
`packages/android/app/src/test/java/app/takalif/core/GeneratorTest.kt`.

### 4.1 A `LocalDate` is a `YYYY-MM-DD` string

Never a `Date`, never a UTC instant. All calendar arithmetic runs through
`java.time.LocalDate` / epoch-day integers used purely as an integer carrier,
so that daylight saving transitions cannot shift an occurrence by a day. Use the
helpers in `core/Dates.kt` and `core/Timezones.kt`; do not do date math by hand.

### 4.2 Terminal states are frozen against automation

`done`, `missed` and `skipped` are **never** rewritten by the generator.
`pending` is the only state automation may change. Explicit user actions may
reassign an occurrence between statuses, but only while its day is still open;
after the day closes the rows are locked, with excusing a `missed` day as the
one deliberate exit.

If a change would require mutating a settled occurrence automatically, the
change is wrong.

### 4.3 Nothing exists before `rules.created_date`

You cannot have failed at a commitment you were not yet tracking. Backdating is
possible deliberately, by moving `dtstart_date`.

### 4.4 Editing a schedule never rewrites history

Every edit opens a new `rule_versions` row with an `effective_from` date.
Occurrences record the `rule_version` that produced them, so historical rows are
never reinterpreted.

The test that guards this is "does not reinterpret past occurrences when the
schedule is loosened". If you touch reconciliation logic, that test must still
pass.

### 4.5 A day closes at the rollover time, not at midnight

The occurrence for date `D` stays open until `D+1` at `settings.day_rollover`
(default `04:00`) in the stored timezone. Sweeping at local midnight would mark
every task done after dinner as failed.

### 4.6 Timezone is stored app state

The timezone is auto-detected from the device **once, on first launch**, stored
in `settings.timezone`, and editable in Settings from then on (ADR 0020,
revising the server-era rule). Every day-boundary calculation reads the stored
value; never read the device timezone ad hoc per operation. Two devices in two
zones no longer exist: there is one device and one ledger.

---

## 5. Where logic belongs

- **All SQL goes in `packages/android/app/src/main/java/app/takalif/data/Daos.kt`.**
  `TakalifRepository` owns transactions and domain mapping; Compose screens call
  the repository and never DAOs or queries.
- **All recurrence expansion goes through `expandRRule` in `core/Rrule.kt`.**
  Nothing else may parse or expand RRULE syntax. That boundary is what makes
  the recurrence engine replaceable and testable in isolation. (`RruleText.kt`
  only builds RRULE strings for the form; it does not expand them.)
- **All schedule, statistics and backup-validation logic belongs in
  `app.takalif.core`.** If you find yourself writing date logic in a screen or
  repository, it belongs in core with a test.
- **Reminders are local only.** `notifications/` schedules `AlarmManager`
  alarms and posts notifications; there is no push, no server, no network. The
  manifest deliberately declares no `INTERNET` permission.

---

## 6. Testing expectations

- `app.takalif.core` is pure, so tests are table-driven and cheap. **New
  recurrence or statistics behaviour needs a golden test**, not a smoke test.
- Use a **fixed injected clock** (`Instant.parse(...)`), never the real current
  date.
- Timezone-sensitive tests must assert that behaviour is *invariant* to the host
  machine's zone, not merely correct in the developer's zone.
- Persistence, notifications and Compose UI tests run under Robolectric
  against an in-memory Room database. Compose tests that need
  `ui-test-manifest` live under `app/src/testDebug/`.
- Any test touching `org.json` needs Robolectric (the Android stub throws on the
  bare JVM).

Run `./gradlew test` from `packages/android` before opening a PR. A PR with
failing tests will not be reviewed.

---

## 7. Git workflow

**`main` is protected. Never commit or push directly to it.**

### Branch naming

```
<type>/<short-description>
```

`type` is one of:

| Type | Use for |
|---|---|
| `feat` | New user-visible capability |
| `fix` | Bug fix |
| `refactor` | Behaviour-preserving internal change |
| `test` | Tests only |
| `docs` | Documentation only |
| `build` | Build system, dependencies, tooling |
| `ci` | Pipelines and automation |
| `chore` | Maintenance that fits nowhere else |

Use the layer as a namespace when the change is scoped to one part of the app:

```
feat/android/notifications
fix/core/occurrence-reset
fix/data/restore-rollback
docs/adr-edge-only-android-app
```

Keep the branch focused on one logical change. A branch that fixes the
generator *and* restyles the UI should be two branches and two PRs.

### Flow

1. Branch off `main`, keeping it up to date:
   ```bash
   git checkout main
   git pull --ff-only
   git checkout -b feat/android/thing
   ```
2. Commit in small, logical units.
3. Push the branch:
   ```bash
   git push -u origin <branch-name>
   ```
4. Open a **pull request targeting `main`**. Never push to `main`.
5. Wait for review and CI. Address feedback with new commits on the same branch.
   Do not force-push over someone else's review context unless asked — prefer
   `git rebase` locally or merge `main` into your branch.

### Commit messages

Conventional Commits:

```
<type>(<scope>): <subject>

<optional body explaining why, not what>
```

- Subject in the imperative mood, lowercase, no trailing period.
- Scope is optional; use `android`, `core`, `data`, `ui`, `ci` when relevant.
- Explain **why** in the body. The diff already shows what changed.

```
fix(core): freeze skipped occurrences inside a newly added skip period

Creating a skip period retroactively rewrote already-completed rows,
because reconciliation re-evaluated every pending date without checking
the skip periods. Terminal rows are now left alone.

fix(data): guard reset against non-pending occurrences

Resetting an occurrence that was already settled let callers silently
resurrect history.
```

### PR descriptions

The repository is public. Everything you write — PR title, PR body, review
comments, commit messages, UI strings, README — ships to the internet, so a
PR description is written once, for two audiences at once: the reviewer who
needs the reasoning, and a stranger who must never learn anything about the
maintainer's machine.

**Write:**

1. **Open with the user-visible problem and the *why*** — not the diff.
   The diff shows what; the body explains the reason the change exists and
   the reasoning that does not fit in the subject line.
2. **Name the invariant story:** which domain invariants (`§4`) were touched
   or considered, and why none was violated — explicitly, when the change
   even *seems* to require bending one.
3. **State the verification:** which suites ran and what they may miss
   (e.g. "device-tested by the maintainer", or "verified by construction
   only" — said plainly, never implied).
4. **If it stacks, say so:** which PRs must merge first and why. Stacked
   branches are the ordinary workflow, not a surprise.
5. End short. A long body that buries the invariant note is worse than a
   short one that carries it.

**Never put in a PR — or anywhere public:**

| Banned | Placeholder instead |
|---|---|
| Real LAN or public IP addresses, hostnames, WiFi/SSID names | `<PC-IP>`, or the generic example `192.168.1.10:8787` |
| Pairing tokens, bearer tokens, secrets, key material | `<token>` |
| Absolute paths from the maintainer machine (`C:\…`, `/Users/…`, `%APPDATA%\…`) | Paths relative to the repo root (`packages/android/app/src/…`) |
| Usernames, email, device names, screenshot contents | — just don't include them |
| Error banners quoted raw when they embed addresses or machine names | Paraphrase them |
| Any live ledger content or personal data, even as an example | Use test fixtures (`app.takalif.core.GeneratorTest` helpers) when an example helps |

**Before posting, reread the body asking one question:** 'Could someone who
has never met me learn something private from this?' — if any word answers
yes, replace that word with its placeholder and post the rule's way.

**If something leaked anyway:** redact the artifact immediately
(`gh pr edit --body-file`), fix the tree with a follow-up commit, assess the
blast radius honestly (token/key material ⇒ force rotation *and* consider a
history rewrite; RFC 1918 addresses prior to redaction ⇒ document, do not
rewrite history over it), and record the lesson in the session handoff.

### Squash or rebase?

Squash-merge is preferred, so `main` carries one commit per PR. Write commits
as if they will be squashed, because they may be — the PR description carries
the reasoning that does not fit in a single line.

---

## 8. Pull request checklist

- [ ] Branch is not `main`, and follows the naming convention
- [ ] `./gradlew test` and `./gradlew assembleDebug` pass (from `packages/android`)
- [ ] New behaviour in `app.takalif.core` has tests, including any new edge
      case you discovered while writing them
- [ ] Tests use an injected clock, not the real date
- [ ] No domain invariants (§4) were violated — call this out explicitly in the
      PR description if a change seems to require it
- [ ] Schema changes bump the Room `@Database` version and include a
      `Migration` (never lose history; exported schema updated)
- [ ] No secrets, no `.env`, no keystore material, no committed database files
- [ ] PR description explains the *reason* for the change
- [ ] PR description (title, body, and any comments) contains no internal
      identifiers — addresses, tokens, machine paths, user data; §7's rules
      and placeholders are followed
- [ ] The change is public-safe everywhere: UI strings, README and commit
      messages carry no maintainer-machine context either

---

## 9. Things that will get a PR declined

- **A generic to-do feature.** One-off tasks, due dates without recurrence,
  subtasks, priorities as scheduling. Out of scope by design.
- **Streaks or gamification by default.** Streaks are opt-in per rule; the
  headline metric is adherence.
- **A quota model** ("3x per week"). This project models *schedules*. Quotas
  are a different product, and adopting one breaks the semantics of the ledger.
- **Terminal-state mutation.** See §4.2.
- **Timezone read from the device ad hoc.** See §4.6.
- **A second recurrence implementation.** RRULE syntax stays inside
  `core/Rrule.kt`.
- **Scope creep on accounts, sync, cloud, sharing, or a server.** The app has no
  network permission and one writer; see ADR 0020.

---

## 10. Decisions

`docs/adr/` records the reasoning behind each architectural choice. Before
changing something structural — the data model, the materialization strategy,
the status set, the notification model — read the relevant ADR and open a PR
that supersedes it rather than editing history. ADR 0020 (edge-only Android
app) supersedes 0006 (PWA + self-hosted server), 0008 (container packaging) and
0019 (offline companion).

`Plan.md` is the maintainer's local roadmap. It is gitignored and not part of
the project's public documentation.
