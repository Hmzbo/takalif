package app.takalif.core

import org.junit.Test
import org.junit.Assert.*

/**
 * Ported golden cases from the TypeScript core test suite (tag `v0.1.0`).
 * These values were verified against ICU when the TypeScript original was
 * built; the Kotlin implementation (arithmetic + embedded Umm al-Qura table)
 * must reproduce them exactly.
 */
class CalendarsTest {

    @Test fun recognisesTheSupportedSet() {
        for (tag in listOf("gregorian", "islamic-umalqura", "islamic-civil", "islamic-tbla")) {
            assertTrue(CalendarKind.fromTag(tag) != null)
            assertTrue(Calendars.isKnownCalendar(tag))
        }
        assertFalse(Calendars.isKnownCalendar("islamic-observational"))
        assertFalse(Calendars.isKnownCalendar("julian"))
        assertFalse(Calendars.isKnownCalendar(null))
        assertFalse(Calendars.isKnownCalendar(42))
    }

    @Test fun classifiesHijriCorrectly() {
        assertFalse(Calendars.isHijri(CalendarKind.GREGORIAN))
        assertTrue(Calendars.isHijri(CalendarKind.ISLAMIC_UMALQURA))
    }

    @Test fun defaultsToUmmAlQura() {
        assertEquals(CalendarKind.ISLAMIC_UMALQURA, DEFAULT_HIJRI)
    }

    @Test fun convertsAKnownGregorianDate() {
        // 2026-10-02 = 4/21/1448 AH, verified against ICU.
        assertEquals(
            HijriDate(1448, 4, 21),
            Calendars.toHijri("2026-10-02", CalendarKind.ISLAMIC_UMALQURA),
        )
    }

    @Test fun startsTheHijriYearCorrectly() {
        // 1 Muharram 1447 — asserted by year/month as in the TS golden test.
        val h = Calendars.toHijri("2026-01-01", CalendarKind.ISLAMIC_UMALQURA)
        assertEquals(1447, h.year)
        assertEquals(7, h.month)
    }

    @Test fun passesGregorianThroughUnchanged() {
        assertEquals(
            HijriDate(2026, 10, 2),
            Calendars.toHijri("2026-10-02", CalendarKind.GREGORIAN),
        )
    }

    @Test fun roundTripsAKnownHijriDate() {
        assertEquals(
            "2026-10-02",
            Calendars.toGregorian(HijriDate(1448, 4, 21), CalendarKind.ISLAMIC_UMALQURA),
        )
    }

    @Test fun returnsNullForADayThatDoesNotExist() {
        val length = Calendars.hijriMonthLength(1448, 1, CalendarKind.ISLAMIC_UMALQURA)
        assertNull(Calendars.toGregorian(HijriDate(1448, 1, length + 1), CalendarKind.ISLAMIC_UMALQURA))
    }

    @Test fun isIdempotentAcrossTheFullGregorianYear() {
        // The exhaustive check that makes inversion trustworthy: every day of
        // a year must survive Gregorian -> Hijri -> Gregorian.
        var ok = 0
        val bad = mutableListOf<String>()
        for (day in 0 until 365) {
            val date = Dates.addDays("2026-01-01", day)
            val h = Calendars.toHijri(date, CalendarKind.ISLAMIC_UMALQURA)
            val back = Calendars.toGregorian(h, CalendarKind.ISLAMIC_UMALQURA)
            if (back == date) ok++ else bad.add("$date -> $h -> $back")
        }
        assertEquals(bad.take(3).joinToString("; "), emptyList<String>(), bad)
        assertEquals(365, ok)
    }

    @Test fun isIdempotentAcrossTheFullGregorianYearCivil() {
        var ok = 0
        val bad = mutableListOf<String>()
        for (day in 0 until 365) {
            val date = Dates.addDays("2026-01-01", day)
            val h = Calendars.toHijri(date, CalendarKind.ISLAMIC_CIVIL)
            val back = Calendars.toGregorian(h, CalendarKind.ISLAMIC_CIVIL)
            if (back == date) ok++ else bad.add("$date -> $h -> $back")
        }
        assertEquals(bad.take(3).joinToString("; "), emptyList<String>(), bad)
        assertEquals(365, ok)
    }

    @Test fun handlesA355DayHijriLeapYear() {
        val last = Calendars.hijriMonthLength(1448, 12, CalendarKind.ISLAMIC_UMALQURA)
        assertTrue(last == 29 || last == 30)
        assertNotNull(Calendars.toGregorian(HijriDate(1448, 12, last), CalendarKind.ISLAMIC_UMALQURA))
    }

    @Test fun roundTripsFarOutsideTheSeedYear() {
        for ((hijri, expected) in listOf(
            HijriDate(1441, 10, 23) to "2020-06-15",
            HijriDate(1472, 9, 25) to "2050-06-15",
        )) {
            assertEquals(expected, Calendars.toGregorian(hijri, CalendarKind.ISLAMIC_UMALQURA))
            assertEquals(hijri, Calendars.toHijri(expected, CalendarKind.ISLAMIC_UMALQURA))
        }
    }

    @Test fun monthLengthIs29Or30() {
        for (month in 1..12) {
            val length = Calendars.hijriMonthLength(1448, month, CalendarKind.ISLAMIC_UMALQURA)
            assertTrue(length == 29 || length == 30)
        }
    }

    @Test fun sumsTo355ForUmmAlQura1448() {
        var total = 0
        for (month in 1..12) total += Calendars.hijriMonthLength(1448, month, CalendarKind.ISLAMIC_UMALQURA)
        assertEquals(355, total)
    }

    @Test fun distinguishesTheVariants() {
        // Umm al-Qura and civil disagree on month lengths; 1448 is 355 vs 354.
        var umalqura = 0
        var civil = 0
        for (month in 1..12) {
            umalqura += Calendars.hijriMonthLength(1448, month, CalendarKind.ISLAMIC_UMALQURA)
            civil += Calendars.hijriMonthLength(1448, month, CalendarKind.ISLAMIC_CIVIL)
        }
        assertEquals(355, umalqura)
        assertEquals(354, civil)
    }

    @Test fun resolvesFastingDays13_14_15() {
        // fast the 13th, 14th and 15th of each Hijri month (months 1–3 of 1448)
        val fastDays = mutableListOf<String>()
        for (month in 1..3) {
            for (day in listOf(13, 14, 15)) {
                val g = Calendars.toGregorian(HijriDate(1448, month, day), CalendarKind.ISLAMIC_UMALQURA)
                assertNotNull("$day of month $month should exist", g)
                fastDays.add(g!!)
            }
        }
        assertEquals(
            listOf(
                "2026-06-28", "2026-06-29", "2026-06-30",
                "2026-07-27", "2026-07-28", "2026-07-29",
                "2026-08-26", "2026-08-27", "2026-08-28",
            ),
            fastDays,
        )
    }

    @Test fun skipsANonexistentDayRatherThanClamping() {
        var shortMonth = 0
        for (month in 1..12) {
            if (Calendars.hijriMonthLength(1448, month, CalendarKind.ISLAMIC_UMALQURA) == 29) {
                shortMonth = month
                break
            }
        }
        assertTrue(shortMonth > 0)
        assertNull(Calendars.toGregorian(HijriDate(1448, shortMonth, 30), CalendarKind.ISLAMIC_UMALQURA))
    }

    @Test fun civilKnownValues() {
        assertEquals(HijriDate(1448, 4, 19), Calendars.toHijri("2026-10-02", CalendarKind.ISLAMIC_CIVIL))
        assertEquals(HijriDate(1448, 4, 20), Calendars.toHijri("2026-10-02", CalendarKind.ISLAMIC_TBLA))
        assertEquals("2026-10-02", Calendars.toGregorian(HijriDate(1448, 4, 19), CalendarKind.ISLAMIC_CIVIL))
        assertEquals("2026-10-02", Calendars.toGregorian(HijriDate(1448, 4, 20), CalendarKind.ISLAMIC_TBLA))
    }
}
