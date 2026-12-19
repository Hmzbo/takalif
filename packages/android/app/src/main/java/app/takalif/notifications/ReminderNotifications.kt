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

/**
 * Local notifications for reminders. No server push, no ntfy: the phone shows
 * the reminder itself at the occurrence's reminder time.
 */
object ReminderNotifications {
    const val CHANNEL_ID = "takalif_reminders"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Reminders",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Reminders for recurring tasks"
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
    ): Boolean {
        if (!enabled(context)) return false
        ensureChannel(context)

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

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(tap)
            .build()

        NotificationManagerCompat.from(context).notify(requestCode, notification)
        return true
    }

    fun showTest(context: Context): Boolean =
        show(
            context,
            occurrenceId = "takalif-test-notification",
            title = "Takalif",
            body = "Test notification — reminders are working.",
            date = null,
        )
}
