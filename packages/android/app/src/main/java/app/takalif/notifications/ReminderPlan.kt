package app.takalif.notifications

import app.takalif.core.Occurrence
import app.takalif.core.OccurrenceStatus
import app.takalif.core.Rule
import app.takalif.core.Settings
import app.takalif.core.Timezones
import java.time.Instant

data class PlannedReminder(
    val occurrenceId: String,
    val ruleId: String,
    val ruleTitle: String,
    val scheduledDate: String,
    val dueTime: String?,
    val reminderTime: String,
    val triggerAt: Instant,
)

/**
 * Pure planner for local reminder alarms: pending occurrences whose rule has
 * a reminder time and whose reminder instant is still in the future. Runs on
 * the stored timezone, never the device clock's zone; already-elapsed or
 * terminal rows produce no alarm.
 */
fun planReminders(
    occurrences: List<Occurrence>,
    rules: Map<String, Rule>,
    settings: Settings,
    now: Instant,
): List<PlannedReminder> {
    val out = mutableListOf<PlannedReminder>()
    for (occ in occurrences) {
        if (occ.status != OccurrenceStatus.PENDING) continue
        val rule = rules[occ.ruleId] ?: continue
        if (!rule.active || rule.paused) continue
        val reminderTime = rule.reminderTime?.trim()?.takeIf { it.isNotEmpty() } ?: continue
        val triggerAt = runCatching {
            Timezones.zonedTimeToUtc(occ.scheduledDate, reminderTime, settings.timezone)
        }.getOrNull() ?: continue
        if (!triggerAt.isAfter(now)) continue
        out.add(
            PlannedReminder(
                occurrenceId = occ.id,
                ruleId = rule.id,
                ruleTitle = rule.title,
                scheduledDate = occ.scheduledDate,
                dueTime = occ.dueTime,
                reminderTime = reminderTime,
                triggerAt = triggerAt,
            ),
        )
    }
    return out.sortedBy { it.triggerAt }
}
