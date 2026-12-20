package app.takalif.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ported from the v0.1.0 web client's calendar tests. */
class CalendarMathTest {

    @Test fun weekStartReturnsMondayOfContainingWeek() {
        assertEquals("2026-10-05", weekStart("2026-10-08")) // Thursday
        assertEquals("2026-10-05", weekStart("2026-10-11")) // Sunday
        assertEquals("2026-10-05", weekStart("2026-10-05")) // Monday itself
    }

    @Test fun weekStartCrossesMonthBoundaries() {
        assertEquals("2026-10-26", weekStart("2026-11-01")) // Sunday
    }

    @Test fun weekStartRejectsGarbage() {
        assertTrue(runCatching { weekStart("not-a-date") }.isFailure)
    }

    @Test fun weekDaysReturnsSevenConsecutiveDates() {
        assertEquals(
            listOf(
                "2026-10-05", "2026-10-06", "2026-10-07", "2026-10-08",
                "2026-10-09", "2026-10-10", "2026-10-11",
            ),
            weekDays("2026-10-05"),
        )
    }

    @Test fun monthGridCoversOctober2026WithFullWeeks() {
        val grid = monthGrid(2026, 10)
        assertEquals(35, grid.size)
        assertEquals("2026-09-28", grid.first())
        assertEquals("2026-11-01", grid.last())
        assertTrue(grid.contains("2026-10-01"))
        assertTrue(grid.contains("2026-10-31"))
    }

    @Test fun monthGridStartsCleanlyOnMonday() {
        val grid = monthGrid(2026, 6)
        assertEquals("2026-06-01", grid.first())
        assertEquals("2026-07-05", grid.last())
    }

    @Test fun monthGridIncludesLeapDay() {
        assertTrue(monthGrid(2024, 2).contains("2024-02-29"))
    }

    @Test fun monthGridCrossesYearBoundary() {
        val grid = monthGrid(2026, 12)
        assertEquals("2026-11-30", grid.first())
        assertEquals("2027-01-03", grid.last())
        assertTrue(grid.contains("2026-12-31"))
        assertTrue(grid.contains("2027-01-01"))
    }

    @Test fun monthGridRejectsInvalidMonth() {
        assertTrue(runCatching { monthGrid(2026, 13) }.isFailure)
    }

    @Test fun shiftMonthClampsDay() {
        assertEquals("2026-11-15", shiftMonth("2026-10-15", 1))
        assertEquals("2026-09-15", shiftMonth("2026-10-15", -1))
        assertEquals("2026-02-28", shiftMonth("2026-01-31", 1))
        assertEquals("2025-12-15", shiftMonth("2026-01-15", -1))
        assertEquals("2026-10-01", monthFirst("2026-10-15"))
    }
}
