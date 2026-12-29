package app.takalif.core

import java.time.Instant

/**
 * The occurrence planner. Ported from the TypeScript core frozen at tag
 * `v0.1.0`.
 *
 * Pure: reads state, returns a plan, touches nothing. The caller applies
 * `toInsert` / `toUpdate` / `toDelete` / `sweep` in one transaction.
 *
 * Invariants guaranteed:
 *  - idempotent: two runs over unchanged input produce no work
 *  - terminal occurrences (`done` / `missed` / `skipped`) are never modified
 *  - output does not depend on the host machine's timezone
 */

data class PlannedOccurrence(
    val ruleId: String,
    val ruleVersion: Int,
    val scheduledDate: LocalDate,
    val dueTime: String?,
    val status: OccurrenceStatus,
)

data class OccurrenceUpdate(
    val id: String,
    val status: OccurrenceStatus,
    /** Null = clear/no note. [notePresent] distinguishes "absent" from "null". */
    val note: String? = null,
    val notePresent: Boolean = false,
)

/** A pending occurrence whose day has closed and which is being marked missed. */
data class SweepUpdate(
    val id: String,
    val ruleId: String,
    val scheduledDate: LocalDate,
    val status: OccurrenceStatus,
    val note: String? = null,
    val notePresent: Boolean = false,
)

data class OccurrenceDelete(
    val id: String,
    val ruleId: String,
    val scheduledDate: LocalDate,
)

/**
 * Offered when a long absence would otherwise be recorded as a wall of
 * failures. Without this, the first holiday a user takes permanently poisons
 * their statistics and they lose trust in the numbers.
 */
data class RecoveryPrompt(
    val from: LocalDate,
    val to: LocalDate,
    val count: Int,
    val ruleIds: List<String>,
)

/** A rule whose RRULE could not be expanded. It must not break the ledger. */
data class FailedRule(
    val ruleId: String,
    val rrule: String,
    val error: String,
)

data class GeneratorWindow(val from: LocalDate, val to: LocalDate)

data class GeneratorPlan(
    val today: LocalDate,
    val window: GeneratorWindow,
    val toInsert: List<PlannedOccurrence> = emptyList(),
    val toUpdate: List<OccurrenceUpdate> = emptyList(),
    val toDelete: List<OccurrenceDelete> = emptyList(),
    val sweep: List<SweepUpdate> = emptyList(),
    /** Rows materialised straight into `missed` because their day had already closed. */
    val recovered: List<RecoveredOccurrence> = emptyList(),
    val recoveryPrompt: RecoveryPrompt? = null,
    val failedRules: List<FailedRule> = emptyList(),
)

data class RecoveredOccurrence(val ruleId: String, val scheduledDate: LocalDate)

data class GeneratorInput(
    val settings: Settings,
    val rules: List<Rule>,
    val versions: List<RuleVersion>,
    val skipPeriods: List<SkipPeriod>,
    val exceptions: List<RuleException>,
    /** Occurrences already persisted, scoped by the caller to a superset of the window. */
    val occurrences: List<Occurrence>,
    /** Injectable clock. Defaults to wall-clock now. */
    val now: Instant = Instant.now(),
    /** Sweeps larger than this surface a recovery prompt instead of silently failing. */
    val recoveryThreshold: Int = DEFAULT_RECOVERY_THRESHOLD,
)

const val DEFAULT_RECOVERY_THRESHOLD = 14

/**
 * Upper bound on either half of the materialisation window. Ten years either
 * side is far beyond any real use, and it keeps a corrupt settings row from
 * turning every sync into unbounded work.
 */
const val MAX_WINDOW_DAYS = 3660

private const val RULE_CHANGED_NOTE = "schedule changed"

/**
 * Coerce a stored window bound to a sane integer. Settings are user-writable,
 * so this degrades bad writes to the fallback instead of throwing.
 */
fun safeWindowDays(value: Int, fallback: Int): Int {
    if (value < 0) return fallback
    return minOf(value, MAX_WINDOW_DAYS)
}

/** Resolve today, falling back to UTC if the stored timezone is unusable. */
private fun safeToday(settings: Settings, now: Instant): LocalDate = try {
    Timezones.todayInTimeZone(settings.timezone, now)
} catch (e: Exception) {
    Timezones.todayInTimeZone("UTC", now)
}

fun generatePlan(input: GeneratorInput): GeneratorPlan {
    val settings = input.settings
    val now = input.now
    val today = safeToday(settings, now)
    val window = GeneratorWindow(
        from = Dates.addDays(today, -safeWindowDays(settings.lookbackDays, DEFAULT_SETTINGS.lookbackDays)),
        to = Dates.addDays(today, safeWindowDays(settings.lookaheadDays, DEFAULT_SETTINGS.lookaheadDays)),
    )

    val toInsert = mutableListOf<PlannedOccurrence>()
    val toUpdate = mutableListOf<OccurrenceUpdate>()
    val toDelete = mutableListOf<OccurrenceDelete>()
    val sweep = mutableListOf<SweepUpdate>()
    val recovered = mutableListOf<RecoveredOccurrence>()
    val failedRules = mutableListOf<FailedRule>()

    val versionsByRule = input.versions.groupBy { it.ruleId }
    val existingByRule = input.occurrences.groupBy { it.ruleId }
    val exceptionDates = input.exceptions.map { "${it.ruleId}|${it.date}" }.toSet()
    val exdates = extractExDates(input.rules)

    for (rule in input.rules) {
        if (!rule.active || rule.paused) continue
        val versions = (versionsByRule[rule.id] ?: emptyList()).sortedWith(::compareVersions)
        if (versions.isEmpty()) continue

        // ---- Resolve the expected occurrence set over the window ------------
        val expected = LinkedHashMap<LocalDate, ExpectedMeta>()
        for (i in versions.indices) {
            val version = versions[i]
            val next = versions.getOrNull(i + 1)

            // Clip this version to the span it actually governs.
            val lo = maxOf(window.from, version.effectiveFrom)
            val hi = minOf(window.to, if (next != null) Dates.addDays(next.effectiveFrom, -1) else window.to)
            if (lo > hi) continue

            val dates = try {
                expandRRule(version.rrule, version.dtstartDate, lo, hi, rule.calendar)
            } catch (error: InvalidRRuleError) {
                failedRules.add(FailedRule(rule.id, version.rrule, error.message ?: "Invalid RRULE"))
                continue
            }

            for (date in dates) {
                // You cannot have failed at a commitment you were not yet tracking.
                if (date < rule.createdDate) continue
                if (exceptionDates.contains("${rule.id}|$date")) continue
                if (exdates.contains("${rule.id}|$date")) continue
                expected[date] = ExpectedMeta(version.version, rule.dueTime)
            }
        }

        // ---- Reconcile what is already stored --------------------------------
        val existing = existingByRule[rule.id] ?: emptyList()
        val byDate = existing.associateBy { it.scheduledDate }
        // Track the post-plan status so later steps respect earlier transitions.
        val projected = existing.associate { it.scheduledDate to it.status }.toMutableMap()
        val ruleChanges = mutableListOf<OccurrenceUpdate>()

        // A day's bucket closes at D+1 at the rollover time, in the user's own
        // timezone — deliberately later than midnight.
        fun dayClosed(date: LocalDate): Boolean =
            !now.isBefore(
                Timezones.zonedTimeToUtc(Dates.addDays(date, 1), settings.dayRollover, settings.timezone),
            )

        fun initialStatus(date: LocalDate): OccurrenceStatus = when {
            skipStatusFor(date, input.skipPeriods) == OccurrenceStatus.SKIPPED -> OccurrenceStatus.SKIPPED
            dayClosed(date) -> OccurrenceStatus.MISSED
            else -> OccurrenceStatus.PENDING
        }

        for ((date, meta) in expected) {
            if (byDate.containsKey(date)) continue
            val status = initialStatus(date)
            toInsert.add(PlannedOccurrence(rule.id, meta.version, date, meta.dueTime, status))
            if (status == OccurrenceStatus.MISSED) {
                recovered.add(RecoveredOccurrence(rule.id, date))
            }
        }

        for (occ in existing) {
            // Only rows we are allowed to move, and only inside the window.
            if (isTerminal(occ.status)) continue
            if (!Dates.isWithin(occ.scheduledDate, window.from, window.to)) continue

            if (!expected.containsKey(occ.scheduledDate)) {
                // No longer part of the schedule. Drop a future row; neutralise a past one.
                if (Dates.compareDates(occ.scheduledDate, today) > 0) {
                    toDelete.add(OccurrenceDelete(occ.id, rule.id, occ.scheduledDate))
                    projected.remove(occ.scheduledDate)
                } else {
                    ruleChanges.add(OccurrenceUpdate(occ.id, OccurrenceStatus.SKIPPED, RULE_CHANGED_NOTE, notePresent = true))
                    projected[occ.scheduledDate] = OccurrenceStatus.SKIPPED
                }
                continue
            }

            // Still expected, but a newly created skip period may now cover it.
            if (skipStatusFor(occ.scheduledDate, input.skipPeriods) == OccurrenceStatus.SKIPPED) {
                ruleChanges.add(OccurrenceUpdate(occ.id, OccurrenceStatus.SKIPPED))
                projected[occ.scheduledDate] = OccurrenceStatus.SKIPPED
            }
        }

        toUpdate.addAll(ruleChanges)

        // ---- Sweep elapsed-but-untouched occurrences into `missed` -----------
        for (occ in existing) {
            if (projected[occ.scheduledDate] != OccurrenceStatus.PENDING) continue
            if (!Dates.isWithin(occ.scheduledDate, window.from, window.to)) continue
            if (dayClosed(occ.scheduledDate)) {
                sweep.add(SweepUpdate(occ.id, rule.id, occ.scheduledDate, OccurrenceStatus.MISSED))
                projected[occ.scheduledDate] = OccurrenceStatus.MISSED
            }
        }
    }

    val partial = GeneratorPlan(
        today = today,
        window = window,
        toInsert = toInsert,
        toUpdate = toUpdate,
        toDelete = toDelete,
        sweep = sweep,
        recovered = recovered,
        failedRules = failedRules,
    )
    return partial.copy(recoveryPrompt = buildRecoveryPrompt(partial, input.recoveryThreshold))
}

private data class ExpectedMeta(val version: Int, val dueTime: String?)

/**
 * When a long absence would be recorded as a wall of failures, offer the user
 * a way out instead of silently poisoning their history. Counts both freshly
 * materialised misses and swept pending rows.
 */
private fun buildRecoveryPrompt(plan: GeneratorPlan, threshold: Int): RecoveryPrompt? {
    val entries = plan.sweep.map { it.ruleId to it.scheduledDate } +
        plan.recovered.map { it.ruleId to it.scheduledDate }
    if (entries.size < threshold) return null

    var from: LocalDate? = null
    var to: LocalDate? = null
    val ruleIds = LinkedHashSet<String>()
    for ((ruleId, date) in entries) {
        if (from == null || Dates.compareDates(date, from) < 0) from = date
        if (to == null || Dates.compareDates(date, to) > 0) to = date
        ruleIds.add(ruleId)
    }
    if (from == null || to == null) return null
    return RecoveryPrompt(from, to, entries.size, ruleIds.toList())
}

private fun skipStatusFor(date: LocalDate, periods: List<SkipPeriod>): OccurrenceStatus =
    if (periods.any { Dates.isWithin(date, it.startDate, it.endDate) }) {
        OccurrenceStatus.SKIPPED
    } else {
        OccurrenceStatus.PENDING
    }

/** Pull `EXDATE` entries out of an RRULE so we can merge them with the exceptions table. */
private fun extractExDates(rules: List<Rule>): Set<String> {
    val out = mutableSetOf<String>()
    for (rule in rules) {
        for (date in splitExDates(rule.rrule).exdates) {
            out.add("${rule.id}|$date")
        }
    }
    return out
}

private fun compareVersions(a: RuleVersion, b: RuleVersion): Int {
    val byDate = Dates.compareDates(a.effectiveFrom, b.effectiveFrom)
    return if (byDate != 0) byDate else a.version - b.version
}
