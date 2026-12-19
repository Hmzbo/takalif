package app.takalif.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.takalif.data.TakalifDatabase
import app.takalif.data.TakalifRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * AlarmManager alarms do not survive a reboot; reschedule them once the device
 * boots and the user unlocks (BOOT_COMPLETED is delivered after unlock).
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val repo = TakalifRepository(TakalifDatabase.get(context))
                ReminderScheduler.refresh(context.applicationContext, repo)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
