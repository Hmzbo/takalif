package app.takalif.notifications

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import app.takalif.MainActivity
import app.takalif.R
import app.takalif.ui.localizedContext

/**
 * Local notifications for reminders. No server push, no ntfy: the phone shows
 * the reminder itself at the occurrence's reminder time. Reminders carry Done
 * and Snooze actions so the user can settle the occurrence without opening the
 * app.
 */
object ReminderNotifications {
    const val CHANNEL_ID = "takalif_reminders"
    const val ACTION_DONE = "app.takalif.action.DONE"
    const val ACTION_SNOOZE = "app.takalif.action.SNOOZE"
    const val TEST_OCCURRENCE_ID = "takalif-test-notification"
    const val SNOOZE_MINUTES = 15

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val localized = localizedContext(context)
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val existing = manager.getNotificationChannel(CHANNEL_ID)
        val channel = NotificationChannel(
            CHANNEL_ID,
            localized.getString(R.string.notifications_channel_name),
            existing?.importance ?: NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = localized.getString(R.string.notifications_channel_description)
        }
        manager.createNotificationChannel(channel)
    }

    /** True when the app may post notifications (runtime permission + system toggle). */
    fun enabled(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    fun body(context: Context, dueTime: String?): String {
        val localized = localizedContext(context)
        return if (dueTime != null) {
            localized.getString(R.string.notifications_due_today_at, dueTime)
        } else {
            localized.getString(R.string.notifications_due_today)
        }
    }

    /**
     * Post a reminder notification; returns false when notifications are not
     * permitted (the caller then leaves `reminded_at` untouched so a later
     * catch-up can still show it).
     */
    @SuppressLint("MissingPermission")
    fun show(
        context: Context,
        occurrenceId: String,
        title: String,
        body: String,
        date: String?,
        dueTime: String? = null,
    ): Boolean {
        if (!enabled(context)) return false
        ensureChannel(context)
        val localized = localizedContext(context)

        val tapIntent = Intent(context, MainActivity::class.java).apply {
            if (date != null) putExtra(MainActivity.EXTRA_DATE, date)
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val requestCode = occurrenceId.hashCode()
        val tap = PendingIntent.getActivity(
            context,
            requestCode,
            tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(tap)

        if (occurrenceId != TEST_OCCURRENCE_ID) {
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            val actionIntent = Intent(context, NotificationActionReceiver::class.java).apply {
                putExtra(ReminderScheduler.EXTRA_OCCURRENCE_ID, occurrenceId)
                putExtra(ReminderScheduler.EXTRA_TITLE, title)
                putExtra(ReminderScheduler.EXTRA_DATE, date)
                putExtra(ReminderScheduler.EXTRA_DUE_TIME, dueTime)
            }
            val done = PendingIntent.getBroadcast(
                context,
                requestCode + 1,
                Intent(actionIntent).setAction(ACTION_DONE),
                flags,
            )
            val snooze = PendingIntent.getBroadcast(
                context,
                requestCode + 2,
                Intent(actionIntent).setAction(ACTION_SNOOZE),
                flags,
            )
            builder
                .addAction(
                    R.drawable.ic_notification,
                    localized.getString(R.string.notifications_action_done),
                    done,
                )
                .addAction(
                    R.drawable.ic_notification,
                    localized.getString(R.string.notifications_action_snooze),
                    snooze,
                )
        }

        NotificationManagerCompat.from(context).notify(requestCode, builder.build())
        return true
    }

    fun cancel(context: Context, occurrenceId: String) {
        NotificationManagerCompat.from(context).cancel(occurrenceId.hashCode())
    }

    fun showTest(context: Context): Boolean {
        val localized = localizedContext(context)
        return show(
            context,
            occurrenceId = TEST_OCCURRENCE_ID,
            title = localized.getString(R.string.app_name),
            body = localized.getString(R.string.notifications_test_body),
            date = null,
        )
    }
}
