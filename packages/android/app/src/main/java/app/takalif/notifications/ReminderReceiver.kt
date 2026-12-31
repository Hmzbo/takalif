package app.takalif.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.takalif.R
import app.takalif.core.OccurrenceStatus
import app.takalif.data.TakalifDatabase
import app.takalif.data.TakalifRepository
import app.takalif.data.isOccurrenceElapsed
import app.takalif.ui.localizedContext
import java.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Fires at an occurrence's reminder time (or at a snoozed follow-up). Re-checks
 * the occurrence first: a row that was done/missed/skipped or deleted in the
 * meantime produces no notification. Only a shown notification marks the row
 * reminded.
 */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val occurrenceId = intent.getStringExtra(ReminderScheduler.EXTRA_OCCURRENCE_ID) ?: return
        val title = intent.getStringExtra(ReminderScheduler.EXTRA_TITLE)
            ?: localizedContext(context).getString(R.string.app_name)
        val date = intent.getStringExtra(ReminderScheduler.EXTRA_DATE)
        val dueTime = intent.getStringExtra(ReminderScheduler.EXTRA_DUE_TIME)
        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val repo = TakalifRepository(TakalifDatabase.get(appContext))
                val occ = repo.occurrence(occurrenceId)
                if (occ != null && occ.status == OccurrenceStatus.PENDING) {
                    val settings = repo.settings()
                    val elapsed = isOccurrenceElapsed(occ.scheduledDate, settings, Instant.now())
                    if (elapsed) return@launch
                    val shown = ReminderNotifications.show(
                        appContext,
                        occurrenceId,
                        title,
                        ReminderNotifications.body(appContext, dueTime),
                        date,
                        dueTime,
                    )
                    if (shown) repo.markReminded(listOf(occurrenceId))
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
