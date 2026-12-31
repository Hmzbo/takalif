package app.takalif.widget

import app.takalif.core.Occurrence
import app.takalif.core.OccurrenceStatus
import app.takalif.core.Rule
import org.junit.Assert.assertEquals
import org.junit.Test

class WidgetModelTest {

    private fun occ(
        id: String,
        ruleId: String = "r1",
        status: OccurrenceStatus = OccurrenceStatus.PENDING,
        dueTime: String? = null,
    ) = Occurrence(
        id = id,
        ruleId = ruleId,
        ruleVersion = 1,
        scheduledDate = "2026-10-01",
        dueTime = dueTime,
        status = status,
    )

    private fun rule(id: String, title: String) = Rule(
        id = id,
        title = title,
        rrule = "FREQ=DAILY",
        dtstartDate = "2026-01-01",
        createdDate = "2026-01-01",
        createdAt = "2026-01-01T00:00:00.000Z",
        updatedAt = "2026-01-01T00:00:00.000Z",
    )

    @Test
    fun ordersPendingFirstThenDueTimeAndReportsOverflow() {
        val rules = mapOf("r1" to rule("r1", "Gym"), "r2" to rule("r2", "Read"), "r3" to rule("r3", "Rent"))
        val model = buildTodayWidgetModel(
            occurrences = listOf(
                occ("done", ruleId = "r1", status = OccurrenceStatus.DONE, dueTime = "08:00"),
                occ("late", ruleId = "r2", dueTime = "21:00"),
                occ("early", ruleId = "r3", dueTime = "09:00"),
                occ("later", ruleId = "r1", dueTime = "18:00"),
                occ("extra", ruleId = "r2"),
            ),
            rules = rules,
            maxRows = 3,
        )
        assertEquals(listOf("early", "later", "late"), model.rows.map { it.occurrenceId })
        assertEquals(listOf("Rent", "Gym", "Read"), model.rows.map { it.title })
        assertEquals(2, model.overflow)
        assertEquals(1, model.done)
        assertEquals(5, model.total)
    }

    @Test
    fun handlesEmptyDayAndArchivedRuleTitle() {
        assertEquals(0, buildTodayWidgetModel(emptyList(), emptyMap()).rows.size)
        val model = buildTodayWidgetModel(listOf(occ("orphan")), emptyMap())
        assertEquals("(archived)", model.rows.single().title)
    }
}
