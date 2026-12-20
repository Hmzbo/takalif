package app.takalif.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.takalif.core.OccurrenceStatus
import app.takalif.data.TakalifDatabase
import app.takalif.data.TakalifRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Fires at an occurrence's reminder time. Re-checks the occurrence first: a
 * row that was done/missed/skipped or deleted in the meantime produces no
 * notification. Only a shown notification marks the row reminded.
 */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val occurrenceId = intent.getStringExtra(ReminderScheduler.EXTRA_OCCURRENCE_ID) ?: return
        val title = intent.getStringExtra(ReminderScheduler.EXTRA_TITLE) ?: "Takalif"
        val date = intent.getStringExtra(ReminderScheduler.EXTRA_DATE)
        val dueTime = intent.getStringExtra(ReminderScheduler.EXTRA_DUE_TIME)
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val repo = TakalifRepository(TakalifDatabase.get(context))
                val occ = repo.occurrence(occurrenceId)
                if (occ != null && occ.status == OccurrenceStatus.PENDING) {
                    val body = if (dueTime != null) "Due today at $dueTime" else "Due today"
                    val shown = ReminderNotifications.show(
                        context.applicationContext,
                        occurrenceId,
                        title,
                        body,
                        date,
                    )
                    if (shown) repo.markReminded(listOf(occurrenceId))
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
