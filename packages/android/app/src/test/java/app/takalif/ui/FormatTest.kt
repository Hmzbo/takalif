package app.takalif.ui

import app.takalif.core.CalendarKind
import app.takalif.core.OccurrenceCounts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

/** Ported from the v0.1.0 web client's format tests. */
class FormatTest {

    @Test fun adherenceRoundsToWholePercent() {
        assertEquals("67%", formatAdherence(2.0 / 3.0))
        assertEquals("100%", formatAdherence(1.0))
        assertEquals("0%", formatAdherence(0.0))
    }

    @Test fun adherenceNullIsEmDashNeverZeroPercent() {
        assertEquals("—", formatAdherence(null))
    }

    @Test fun countsShowDoneOverDonePlusMissed() {
        assertEquals("20 / 30", formatCounts(OccurrenceCounts(done = 20, missed = 10)))
    }

    @Test fun countsKeepSkippedBesideTheResult() {
        assertEquals(
            "20 / 30 · 2 skipped",
            formatCounts(OccurrenceCounts(done = 20, missed = 10, skipped = 2)),
        )
    }

    @Test fun dayLabelIsTimezoneIndependent() {
        assertEquals("Sun 4 Oct", formatDayLabel("2026-10-04"))
        assertEquals("Thu 1 Jan", formatDayLabel("2026-01-01"))
    }

    @Test fun mediumDateLabelsIncludeYear() {
        assertEquals("4 Oct 2026", formatDateMedium("2026-10-04"))
        assertEquals("1 Jan 2026", formatDateMedium("2026-01-01"))
    }

    @Test fun formatsTimesIn24And12HourClocks() {
        assertEquals("09:05", formatTimeLabel("09:05", is24Hour = true))
        assertEquals("00:05", formatTimeLabel("00:05", is24Hour = true))
        assertEquals("9:05 AM", formatTimeLabel("09:05", is24Hour = false))
        assertEquals("12:05 AM", formatTimeLabel("00:05", is24Hour = false))
        assertEquals("1:05 PM", formatTimeLabel("13:05", is24Hour = false))
        assertEquals("12:00 PM", formatTimeLabel("12:00", is24Hour = false))
        assertEquals("bad", formatTimeLabel("bad", is24Hour = true))
    }

    @Test fun shiftDateCrossesBoundaries() {
        assertEquals("2026-10-03", shiftDate("2026-10-04", -1))
        assertEquals("2026-10-05", shiftDate("2026-10-04", 1))
        assertEquals("2025-12-31", shiftDate("2026-01-01", -1))
    }

    @Test fun timezoneLabelsAreReadable() {
        assertEquals("Warsaw", timezoneCity("Europe/Warsaw"))
        assertEquals("New York", timezoneCity("America/New_York"))
        assertEquals("Europe", timezoneRegion("Europe/Warsaw"))
        assertEquals("", timezoneRegion("UTC"))
        val winter = java.time.Instant.parse("2026-01-15T12:00:00Z")
        assertEquals("UTC+01:00", timezoneOffsetLabel("Europe/Warsaw", winter))
        assertEquals("UTC", timezoneOffsetLabel("UTC", winter))
    }

    @Test fun hijriFormattingUsesTransliteratedMonthNames() {
        assertEquals("21 Rabi' II 1448", formatHijriDate("2026-10-02", CalendarKind.ISLAMIC_UMALQURA))
        assertNull(formatHijriDate("2026-10-02", CalendarKind.GREGORIAN))
        assertNull(hijriSubLabel("2026-10-02", null))
    }

    @Test fun calendarLabels() {
        assertEquals("Gregorian", calendarLabel(CalendarKind.GREGORIAN))
        assertEquals("Hijri · Umm al-Qura", calendarLabel(CalendarKind.ISLAMIC_UMALQURA))
        assertEquals("Hijri · civil", calendarLabel(CalendarKind.ISLAMIC_CIVIL))
        assertEquals("Hijri · tabular", calendarLabel(CalendarKind.ISLAMIC_TBLA))
    }
}
