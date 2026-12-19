package app.takalif.notifications

import android.Manifest
import android.app.Application
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.takalif.core.OccurrenceStatus
import app.takalif.data.CreateRuleInput
import app.takalif.data.TakalifDatabase
import app.takalif.data.TakalifRepository
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.time.Instant

/**
 * Robolectric tests for local reminder scheduling, notification permission
 * handling, and catch-up delivery. Uses an in-memory Room database with a
 * fixed clock.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RemindersRobolectricTest {

    private lateinit var context: Context
    private lateinit var app: Application
    private var db: TakalifDatabase? = null

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        context = app
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    }

    @After
    fun tearDown() {
        db?.close()
    }

    private fun newRepo(now: Instant): TakalifRepository {
        val room = Room.inMemoryDatabaseBuilder(context, TakalifDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        db = room
        return TakalifRepository(room, clock = { now })
    }

    @Test
    fun schedulesAnExactAlarmForAnUpcomingReminderAndCancelsItWhenArchived() {
        val now = Instant.parse("2026-09-30T08:00:00.000Z")
        val repo = newRepo(now)
        // Only today is materialised, so the daily rule produces exactly one
        // future reminder occurrence to schedule.
        runBlocking { repo.updateSettings(repo.settings().copy(lookaheadDays = 0)) }
        val rule = runBlocking {
            repo.createRule(
                CreateRuleInput(
                    title = "Meditate",
                    rrule = "FREQ=DAILY",
                    dtstartDate = "2026-09-30",
                    reminderTime = "09:00",
                    createdDate = "2026-09-30",
                ),
            )
        }

        runBlocking { ReminderScheduler.refresh(context, repo, now) }
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val scheduled = Shadows.shadowOf(alarmManager).scheduledAlarms
        assertEquals(1, scheduled.size)
        val expected = Instant.parse("2026-09-30T09:00:00.000Z").toEpochMilli()
        assertEquals(expected, scheduled.single().triggerAtTime)

        // Archiving removes the task; refresh cancels its alarm.
        runBlocking { repo.archiveRule(rule.id) }
        val later = Instant.parse("2026-09-30T08:30:00.000Z")
        runBlocking { ReminderScheduler.refresh(context, repo, later) }
        assertTrue(Shadows.shadowOf(alarmManager).scheduledAlarms.isEmpty())
    }

    @Test
    fun showsNotificationWhenReminderIsDueAndMarksItReminded() {
        val now = Instant.parse("2026-09-30T09:00:00.000Z")
        val repo = newRepo(now)
        runBlocking {
            repo.createRule(
                CreateRuleInput(
                    title = "Meditate",
                    rrule = "FREQ=DAILY",
                    dtstartDate = "2026-09-30",
                    reminderTime = "09:00",
                    createdDate = "2026-09-30",
                ),
            )
        }
        runBlocking { ReminderScheduler.refresh(context, repo, now) }

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val notifications = Shadows.shadowOf(nm).allNotifications
        assertEquals(1, notifications.size)
        val extras = notifications.single().extras
        assertEquals("Meditate", extras.getCharSequence("android.title")?.toString())
        assertEquals("Due today", extras.getCharSequence("android.text")?.toString())
        assertNotNull(notifications.single().contentIntent)

        // A reminder already shown is never repeated on a later refresh.
        runBlocking { ReminderScheduler.refresh(context, repo, Instant.parse("2026-09-30T09:05:00.000Z")) }
        assertEquals(1, Shadows.shadowOf(nm).allNotifications.size)
        assertEquals(
            0,
            runBlocking { repo.findDueReminders(Instant.parse("2026-09-30T09:05:00.000Z")) }.size,
        )
    }

    @Test
    fun notificationTapCarriesTheOccurrenceDate() {
        val shown = ReminderNotifications.show(
            context,
            occurrenceId = "occ-1",
            title = "Workout",
            body = "Due today",
            date = "2026-09-30",
        )
        assertTrue(shown)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val notification = Shadows.shadowOf(nm).allNotifications.single()
        val intent = Shadows.shadowOf(notification.contentIntent).savedIntent
        assertEquals("2026-09-30", intent.getStringExtra("app.takalif.extra.DATE"))
    }

    @Test
    fun deniedNotificationPermissionSkipsDeliveryAndLeavesReminderUnmarked() {
        Shadows.shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        assertFalse(ReminderNotifications.enabled(context))
        assertFalse(
            ReminderNotifications.show(context, "occ-1", "Workout", "Due today", "2026-09-30"),
        )
        val now = Instant.parse("2026-09-30T09:00:00.000Z")
        val repo = newRepo(now)
        runBlocking {
            repo.createRule(
                CreateRuleInput(
                    title = "Meditate",
                    rrule = "FREQ=DAILY",
                    dtstartDate = "2026-09-30",
                    reminderTime = "09:00",
                    createdDate = "2026-09-30",
                ),
            )
        }
        // Catch-up shows nothing (permission denied) and must not mark reminded,
        // so enabling notifications later still surfaces the reminder.
        runBlocking { ReminderScheduler.refresh(context, repo, now) }
        val due = runBlocking { repo.findDueReminders(now) }
        assertEquals(1, due.size)
        assertEquals(OccurrenceStatus.PENDING, runBlocking { repo.occurrencesOn("2026-09-30").single().status })
    }
}
