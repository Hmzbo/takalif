package app.takalif.ui

import app.takalif.core.CalendarKind
import app.takalif.core.OccurrenceCounts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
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

    @Test fun trendLabelsAdaptToBucketGranularity() {
        assertEquals("28 Sep", formatTrendLabel("2026-09-28", app.takalif.core.TrendUnit.DAY, "2026-09-30"))
        assertEquals(
            "1–7 Sep",
            formatTrendLabel("2026-09-01", app.takalif.core.TrendUnit.WEEK, "2026-09-30"),
        )
        assertEquals(
            "29 Sep–5 Oct",
            formatTrendLabel("2026-09-29", app.takalif.core.TrendUnit.WEEK, "2026-10-05"),
        )
        assertEquals(
            "30 Sep–6 Oct",
            formatTrendLabel("2026-09-30", app.takalif.core.TrendUnit.WEEK, "2026-10-06"),
        )
        assertEquals("Sep", formatTrendLabel("2026-09-01", app.takalif.core.TrendUnit.MONTH, "2026-09-30"))
        assertEquals(
            "Oct 2025",
            formatTrendLabel("2025-10-01", app.takalif.core.TrendUnit.MONTH, "2026-09-30", includeYear = true),
        )
    }

    @Test fun calendarHeadersCanLocalize() {
        assertEquals("Mon", formatWeekdayShort("2026-10-05"))
        assertEquals("October 2026", formatMonthYear("2026-10-05"))
        assertEquals("lun.", formatWeekdayShort("2026-10-05", java.util.Locale.FRENCH))
    }

    @Test fun backupNudgeTracksAgeAndStaleness() {
        val now = 1_800_000_000_000L
        assertEquals(
            "No backup yet — export one to keep your ledger safe.",
            formatBackupNudge(null, now),
        )
        assertTrue(backupNeedsNudge(null, now))
        assertEquals("Last backup: today.", formatBackupNudge(now - 1_000, now))
        assertTrue(!backupNeedsNudge(now - 1_000, now))
        assertEquals("Last backup: yesterday.", formatBackupNudge(now - 24 * 60 * 60 * 1000L, now))
        assertEquals(
            "Last backup: 31 days ago — consider exporting a fresh backup.",
            formatBackupNudge(now - 31 * 24 * 60 * 60 * 1000L, now),
        )
        assertEquals(
            "Last backup: 3 days ago.",
            formatBackupNudge(now - 3 * 24 * 60 * 60 * 1000L, now),
        )
        assertTrue(backupNeedsNudge(now - 31 * 24 * 60 * 60 * 1000L, now))
    }

    @Test fun calendarLabels() {
        assertEquals("Gregorian", calendarLabel(CalendarKind.GREGORIAN))
        assertEquals("Hijri · Umm al-Qura", calendarLabel(CalendarKind.ISLAMIC_UMALQURA))
        assertEquals("Hijri · civil", calendarLabel(CalendarKind.ISLAMIC_CIVIL))
        assertEquals("Hijri · tabular", calendarLabel(CalendarKind.ISLAMIC_TBLA))
    }
}
