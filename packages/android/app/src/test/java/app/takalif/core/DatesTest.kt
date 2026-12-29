package app.takalif.core

import org.junit.Test
import org.junit.Assert.*

class DatesTest {
    @Test fun parseAndFormatRoundTrip() {
        assertEquals("2026-09-30", Dates.formatDate(Dates.parseDate("2026-09-30")))
        assertThrows(Exception::class.java) { Dates.parseDate("2026-02-31") }
        assertThrows(Exception::class.java) { Dates.parseDate("not-a-date") }
    }

    @Test fun addDaysAcrossMonthBoundary() {
        assertEquals("2026-03-01", Dates.addDays("2026-02-28", 1))
        assertEquals("2026-01-01", Dates.addDays("2026-01-10", -9))
    }

    @Test fun addMonthsClampsToMonthLength() {
        assertEquals("2026-02-28", Dates.addMonths("2026-01-31", 1))
        assertEquals("2026-03-31", Dates.addMonths("2026-01-31", 2))
    }

    @Test fun daysBetweenAndCompare() {
        assertEquals(10, Dates.daysBetween("2026-01-01", "2026-01-11"))
        assertEquals(-1, Dates.compareDates("2026-01-01", "2026-01-02"))
        assertEquals(0, Dates.compareDates("2026-01-02", "2026-01-02"))
        assertEquals(1, Dates.compareDates("2026-01-03", "2026-01-02"))
    }

    @Test fun isWithinEachDateEachMonth() {
        assertTrue(Dates.isWithin("2026-01-15", "2026-01-01", "2026-01-31"))
        assertFalse(Dates.isWithin("2025-12-31", "2026-01-01", "2026-01-31"))
        assertEquals(listOf("2026-01-01", "2026-01-02", "2026-01-03"), Dates.eachDate("2026-01-01", "2026-01-03"))
        assertEquals(listOf("2026-01-01", "2026-02-01", "2026-03-01"), Dates.eachMonth("2026-01-15", "2026-03-15"))
    }

    @Test fun startAndEndOfMonth() {
        assertEquals("2026-02-01", Dates.startOfMonth("2026-02-15"))
        assertEquals("2026-02-28", Dates.endOfMonth("2026-02-15"))
    }

    @Test fun todayInTimeZone() {
        val now = java.time.Instant.parse("2026-10-11T23:30:00Z")
        // Warsaw is UTC+2 in October -> still Oct 11? Actually 23:30 UTC = 01:30 Oct 12 Warsaw -> Oct 12
        assertEquals("2026-10-12", Timezones.todayInTimeZone("Europe/Warsaw", now))
        assertEquals("2026-10-11", Timezones.todayInTimeZone("UTC", now))
    }

    @Test fun rolloverDayChangesAtTheConfiguredBoundary() {
        // 04:00 in Warsaw (CEST, UTC+2) is 02:00 UTC.
        val before = java.time.Instant.parse("2026-10-01T01:59:00Z")
        val at = java.time.Instant.parse("2026-10-01T02:00:00Z")
        assertEquals("2026-09-30", Timezones.rolloverDay("Europe/Warsaw", "04:00", before))
        assertEquals("2026-10-01", Timezones.rolloverDay("Europe/Warsaw", "04:00", at))
        // A midday instant is on the same calendar day.
        assertEquals(
            "2026-10-01",
            Timezones.rolloverDay("UTC", "04:00", java.time.Instant.parse("2026-10-01T12:00:00Z")),
        )
    }
}
