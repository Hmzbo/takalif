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

    @Test fun shiftDateCrossesBoundaries() {
        assertEquals("2026-10-03", shiftDate("2026-10-04", -1))
        assertEquals("2026-10-05", shiftDate("2026-10-04", 1))
        assertEquals("2025-12-31", shiftDate("2026-01-01", -1))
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
