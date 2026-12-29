package app.takalif.notifications

import app.takalif.core.Occurrence
import app.takalif.core.OccurrenceStatus
import app.takalif.core.Rule
import app.takalif.core.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class ReminderPlanTest {

    private val utc = Settings(timezone = "UTC")

    private fun occ(
        id: String,
        date: String = "2026-10-01",
        ruleId: String = "r1",
        status: OccurrenceStatus = OccurrenceStatus.PENDING,
        dueTime: String? = null,
    ) = Occurrence(
        id = id,
        ruleId = ruleId,
        ruleVersion = 1,
        scheduledDate = date,
        dueTime = dueTime,
        status = status,
    )

    private fun rule(
        id: String = "r1",
        title: String = "Task $id",
        reminderTime: String? = "09:00",
        active: Boolean = true,
        paused: Boolean = false,
    ) = Rule(
        id = id,
        title = title,
        rrule = "FREQ=DAILY",
        dtstartDate = "2026-01-01",
        reminderTime = reminderTime,
        createdDate = "2026-01-01",
        active = active,
        createdAt = "2026-01-01T00:00:00.000Z",
        updatedAt = "2026-01-01T00:00:00.000Z",
        paused = paused,
    )

    @Test
    fun plansFuturePendingOccurrencesSortedByTriggerTime() {
        val now = Instant.parse("2026-09-30T12:00:00.000Z")
        val planned = planReminders(
            occurrences = listOf(
                occ("b", date = "2026-10-02"),
                occ("a", date = "2026-10-01", dueTime = "10:00"),
            ),
            rules = mapOf("r1" to rule()),
            settings = utc,
            now = now,
        )
        assertEquals(listOf("a", "b"), planned.map { it.occurrenceId })
        assertEquals("Task r1", planned.first().ruleTitle)
        assertEquals("10:00", planned.first().dueTime)
        assertEquals("09:00", planned.first().reminderTime)
        assertEquals(Instant.parse("2026-10-01T09:00:00.000Z"), planned.first().triggerAt)
        assertEquals(Instant.parse("2026-10-02T09:00:00.000Z"), planned.last().triggerAt)
    }

    @Test
    fun skipsTerminalOccurrences() {
        val now = Instant.parse("2026-09-30T12:00:00.000Z")
        val planned = planReminders(
            occurrences = listOf(
                occ("pending"),
                occ("done", status = OccurrenceStatus.DONE),
                occ("missed", status = OccurrenceStatus.MISSED),
                occ("skipped", status = OccurrenceStatus.SKIPPED),
            ),
            rules = mapOf("r1" to rule()),
            settings = utc,
            now = now,
        )
        assertEquals(listOf("pending"), planned.map { it.occurrenceId })
    }

    @Test
    fun skipsRulesWithoutReminderTimeOrArchived() {
        val now = Instant.parse("2026-09-30T12:00:00.000Z")
        val planned = planReminders(
            occurrences = listOf(
                occ("no-reminder", ruleId = "r1"),
                occ("archived", ruleId = "r2"),
            ),
            rules = mapOf(
                "r1" to rule(id = "r1", reminderTime = null),
                "r2" to rule(id = "r2", active = false),
            ),
            settings = utc,
            now = now,
        )
        assertTrue(planned.isEmpty())
    }

    @Test
    fun skipsPausedRules() {
        val now = Instant.parse("2026-09-30T12:00:00.000Z")
        val planned = planReminders(
            occurrences = listOf(occ("paused")),
            rules = mapOf("r1" to rule(paused = true)),
            settings = utc,
            now = now,
        )
        assertTrue(planned.isEmpty())
    }

    @Test
    fun skipsReminderInstantsInThePast() {
        val now = Instant.parse("2026-10-01T09:00:00.000Z")
        val planned = planReminders(
            occurrences = listOf(occ("today"), occ("tomorrow", date = "2026-10-02")),
            rules = mapOf("r1" to rule()),
            settings = utc,
            now = now,
        )
        // Exactly-at-now is not in the future; only tomorrow remains.
        assertEquals(listOf("tomorrow"), planned.map { it.occurrenceId })
    }

    @Test
    fun triggerTimeUsesStoredTimezoneNotHost() {
        val now = Instant.parse("2026-09-30T12:00:00.000Z")
        val warsaw = Settings(timezone = "Europe/Warsaw")
        val planned = planReminders(
            occurrences = listOf(occ("x", date = "2026-10-01")),
            rules = mapOf("r1" to rule()),
            settings = warsaw,
            now = now,
        )
        // 09:00 in Warsaw on 2026-10-01 (CEST, UTC+2) = 07:00 UTC.
        assertEquals(Instant.parse("2026-10-01T07:00:00.000Z"), planned.single().triggerAt)
    }
}
