package app.takalif.notifications

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import app.takalif.core.Dates
import app.takalif.core.Timezones
import app.takalif.data.TakalifRepository
import java.time.Instant

/**
 * Schedules one exact alarm per upcoming reminder (AlarmManager RTC_WAKEUP,
 * setExactAndAllowWhileIdle where permitted) so reminders fire even when the
 * app is dead or the phone is in Doze. Refreshed on app start, after any
 * mutation, and on boot; stale alarms are cancelled via a persisted id set.
 */
object ReminderScheduler {
    const val EXTRA_OCCURRENCE_ID = "app.takalif.extra.OCCURRENCE_ID"
    const val EXTRA_TITLE = "app.takalif.extra.TITLE"
    const val EXTRA_DATE = "app.takalif.extra.DATE"
    const val EXTRA_DUE_TIME = "app.takalif.extra.DUE_TIME"

    private const val REQUEST_BASE = 50_000
    private const val PREFS = "takalif-reminder-alarms"
    private const val KEY_IDS = "scheduled-ids"

    private fun requestCode(occurrenceId: String): Int =
        REQUEST_BASE + (occurrenceId.hashCode() and 0x0FFFFFFF)

    private fun reminderIntent(context: Context, reminder: PlannedReminder): Intent =
        Intent(context, ReminderReceiver::class.java).apply {
            putExtra(EXTRA_OCCURRENCE_ID, reminder.occurrenceId)
            putExtra(EXTRA_TITLE, reminder.ruleTitle)
            putExtra(EXTRA_DATE, reminder.scheduledDate)
            putExtra(EXTRA_DUE_TIME, reminder.dueTime)
        }

    private fun pendingIntent(context: Context, occurrenceId: String, intent: Intent): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            requestCode(occurrenceId),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    fun schedule(context: Context, reminder: PlannedReminder) {
        val manager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi = pendingIntent(context, reminder.occurrenceId, reminderIntent(context, reminder))
        val triggerAt = reminder.triggerAt.toEpochMilli()
        val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            manager.canScheduleExactAlarms()
        } else {
            true
        }
        if (canExact) {
            manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
        } else {
            // Exact alarm access is a special permission; degrade to an
            // inexact allow-while-idle alarm rather than failing.
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
        }
    }

    fun cancel(context: Context, occurrenceId: String) {
        val manager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val bareIntent = Intent(context, ReminderReceiver::class.java)
        val pi = PendingIntent.getBroadcast(
            context,
            requestCode(occurrenceId),
            bareIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        manager.cancel(pi)
    }

    /**
     * Recompute the set of future reminders in the materialised window, cancel
     * alarms that are no longer wanted, schedule the rest, then run a catch-up
     * pass for reminders due today that never fired.
     */
    suspend fun refresh(context: Context, repo: TakalifRepository, now: Instant = Instant.now()) {
        val settings = repo.settings()
        val today = runCatching { Timezones.todayInTimeZone(settings.timezone, now) }
            .getOrElse { Timezones.todayInTimeZone("UTC", now) }
        val until = Dates.addDays(today, settings.lookaheadDays)
        val occurrences = repo.occurrences(today, until)
        val rules = repo.rules(includeArchived = true).associateBy { it.id }
        val planned = planReminders(occurrences, rules, settings, now)
        val desiredIds = planned.map { it.occurrenceId }.toSet()

        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val previous = prefs.getStringSet(KEY_IDS, emptySet()) ?: emptySet()
        for (id in previous - desiredIds) cancel(context, id)
        for (reminder in planned) schedule(context, reminder)
        prefs.edit().putStringSet(KEY_IDS, desiredIds).apply()

        // Catch-up: reminders owed today that were never delivered (e.g. the
        // app was force-stopped or exact alarms were unavailable). Marked
        // reminded only when a notification was actually shown.
        val due = repo.findDueReminders(now)
        for (item in due) {
            val shown = ReminderNotifications.show(
                context,
                item.occurrenceId,
                item.ruleTitle,
                if (item.dueTime != null) "Due today at ${item.dueTime}" else "Due today",
                item.scheduledDate,
            )
            if (shown) repo.markReminded(listOf(item.occurrenceId), now)
        }
    }
}
