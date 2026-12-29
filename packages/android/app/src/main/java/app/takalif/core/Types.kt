package app.takalif.core

/**
 * Domain types. Ported from the TypeScript core frozen at tag `v0.1.0`.
 * Field-for-field the same shapes; optional TS fields become nullable with
 * defaults so call sites stay terse.
 */

data class Settings(
    /** IANA zone, e.g. `Europe/Warsaw`. On device now (single writer). */
    val timezone: String,
    /** `HH:MM`. A day labelled D stays open until this time on D+1. Default `04:00`. */
    val dayRollover: String = "04:00",
    /** Days before today the generator materialises. */
    val lookbackDays: Int = 30,
    /** Days after today the generator materialises. */
    val lookaheadDays: Int = 14,
    /**
     * Default calendar: a display preference and the default for newly created
     * rules. It does not constrain what a rule can be.
     */
    val defaultCalendar: CalendarKind = CalendarKind.GREGORIAN,
    /** Kept for backup-format compatibility; no delivery channel today. */
    val email: String? = null,
    /** Kept for backup-format compatibility (optional future outbound channel). */
    val ntfyTopic: String? = null,
    /** Kept for backup-format compatibility; null means the public default. */
    val ntfyServer: String? = null,
)

val DEFAULT_SETTINGS: Settings = Settings(timezone = "UTC")

data class Rule(
    val id: String,
    val title: String,
    val description: String? = null,
    /** RFC 5545 RRULE value, e.g. `FREQ=WEEKLY;BYDAY=TU;INTERVAL=2`. */
    val rrule: String,
    /** Local civil date the schedule starts. */
    val dtstartDate: LocalDate,
    /** Optional `HH:MM`; when present, lateness becomes derivable. */
    val dueTime: String? = null,
    /**
     * Optional `HH:MM` reminder for that day's occurrence. Null means none.
     * Changing it never opens a new version: it is not a schedule change.
     */
    val reminderTime: String? = null,
    /**
     * The calendar this rule's month/day anchors are interpreted in.
     * A per-rule property: Gregorian and Hijri rules live side by side.
     */
    val calendar: CalendarKind = CalendarKind.GREGORIAN,
    /**
     * Local civil date the user created this rule. Nothing is materialised
     * before this date. Backdating is possible by moving [dtstartDate].
     */
    val createdDate: LocalDate,
    /** Streaks are opt-in per rule. */
    val trackStreak: Boolean = false,
    val category: String? = null,
    /** Soft delete. History is always preserved. */
    val active: Boolean = true,
    val createdAt: String,
    val updatedAt: String,
    /** Paused rules stop generating until resumed, without archiving history. */
    val paused: Boolean = false,
    /** Local civil date the current pause began; null when running. */
    val pausedFrom: LocalDate? = null,
)

/**
 * An immutable snapshot of a rule's schedule. Editing a rule closes the
 * current version and opens a new one; every occurrence records the version
 * that produced it, so history is never reinterpreted.
 */
data class RuleVersion(
    val id: String,
    val ruleId: String,
    val version: Int,
    val rrule: String,
    val dtstartDate: LocalDate,
    /** Local civil date from which this version is authoritative. */
    val effectiveFrom: LocalDate,
    val createdAt: String,
)

enum class OccurrenceStatus {
    PENDING, DONE, MISSED, SKIPPED;

    companion object {
        fun fromString(value: String): OccurrenceStatus = when (value) {
            "pending" -> PENDING
            "done" -> DONE
            "missed" -> MISSED
            "skipped" -> SKIPPED
            else -> throw IllegalArgumentException("Unknown occurrence status: $value")
        }
    }

    override fun toString(): String = name.lowercase()
}

/** `pending` is the only mutable state. The rest are frozen forever. */
val TERMINAL_STATUSES: Set<OccurrenceStatus> =
    setOf(OccurrenceStatus.DONE, OccurrenceStatus.MISSED, OccurrenceStatus.SKIPPED)

fun isTerminal(status: OccurrenceStatus): Boolean = status != OccurrenceStatus.PENDING

data class Occurrence(
    val id: String,
    val ruleId: String,
    /** Which [RuleVersion] (by version number) generated this row. */
    val ruleVersion: Int,
    /** Local civil date. Never a UTC instant. */
    val scheduledDate: LocalDate,
    val dueTime: String? = null,
    val status: OccurrenceStatus = OccurrenceStatus.PENDING,
    val completedAt: String? = null,
    val note: String? = null,
    val createdAt: String? = null,
    val updatedAt: String? = null,
)

/**
 * A holiday, illness, or any span where misses should not count against
 * adherence. Occurrences inside a span are `skipped`, not `missed`;
 * completing one anyway promotes it to `done` and counts as success.
 */
data class SkipPeriod(
    val id: String,
    val startDate: LocalDate,
    val endDate: LocalDate,
    val reason: String? = null,
    val createdAt: String? = null,
)

/**
 * A one-off cancellation, merged with any `EXDATE` inside the RRULE string.
 * Named `RuleException` (not `Exception` as in the TypeScript original):
 * a bare `Exception` in this package would shadow `kotlin.Exception`.
 */
data class RuleException(
    val ruleId: String,
    val date: LocalDate,
    val id: String? = null,
)
