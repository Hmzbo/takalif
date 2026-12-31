package app.takalif.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.takalif.R
import app.takalif.core.OccurrenceStatus
import app.takalif.data.TakalifDatabase
import app.takalif.data.TakalifRepository
import app.takalif.ui.localizedContext
import app.takalif.widget.TodayWidget
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.Instant

/**
 * Handles the notification's Done and Snooze actions. Done goes through the
 * repository's normal status-change path, so a closed day stays locked; Snooze
 * schedules one follow-up alarm 15 minutes out. Both dismiss the posted
 * notification and refresh the remaining reminders.
 */
class NotificationActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val occurrenceId = intent.getStringExtra(ReminderScheduler.EXTRA_OCCURRENCE_ID) ?: return
        val action = intent.action ?: return
        if (action != ReminderNotifications.ACTION_DONE && action != ReminderNotifications.ACTION_SNOOZE) {
            return
        }
        val title = intent.getStringExtra(ReminderScheduler.EXTRA_TITLE)
            ?: localizedContext(context).getString(R.string.app_name)
        val date = intent.getStringExtra(ReminderScheduler.EXTRA_DATE)
        val dueTime = intent.getStringExtra(ReminderScheduler.EXTRA_DUE_TIME)
        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val repo = TakalifRepository(TakalifDatabase.get(appContext))
                NotificationActions.handle(
                    context = appContext,
                    action = action,
                    occurrenceId = occurrenceId,
                    title = title,
                    date = date,
                    dueTime = dueTime,
                    repo = repo,
                )
            } finally {
                pendingResult.finish()
            }
        }
    }
}

/** The action logic, split out so Robolectric can drive it with an in-memory repository. */
internal object NotificationActions {
    suspend fun handle(
        context: Context,
        action: String,
        occurrenceId: String,
        title: String,
        date: String?,
        dueTime: String?,
        repo: TakalifRepository,
        now: Instant = Instant.now(),
    ) {
        when (action) {
            ReminderNotifications.ACTION_DONE -> {
                val occurrence = repo.occurrence(occurrenceId)
                if (occurrence != null && occurrence.status == OccurrenceStatus.PENDING) {
                    repo.changeOccurrenceStatus(occurrenceId, OccurrenceStatus.DONE)
                }
                ReminderNotifications.cancel(context, occurrenceId)
                ReminderScheduler.cancel(context, occurrenceId)
                ReminderScheduler.cancelSnooze(context, occurrenceId)
                ReminderScheduler.refresh(context, repo, now)
                runCatching { TodayWidget().updateAll(context) }
            }
            ReminderNotifications.ACTION_SNOOZE -> {
                ReminderNotifications.cancel(context, occurrenceId)
                ReminderScheduler.snooze(
                    context = context,
                    occurrenceId = occurrenceId,
                    title = title,
                    date = date,
                    dueTime = dueTime,
                    delayMinutes = ReminderNotifications.SNOOZE_MINUTES,
                    now = now,
                )
            }
        }
    }
}
