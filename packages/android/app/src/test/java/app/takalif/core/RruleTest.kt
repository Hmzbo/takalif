package app.takalif.core

import org.junit.Test
import org.junit.Assert.*

/**
 * Ported golden recurrence cases from the TypeScript core test suite
 * (tag `v0.1.0`) plus the calendar-sensitive cases, run directly against the
 * expander. These expectations were produced by rrule.js; the Kotlin expander
 * must reproduce them exactly.
 */
class RruleTest {

    @Test fun expandsADailyRuleAcrossTheWholeWindow() {
        val dates = expandRRule("FREQ=DAILY", "2026-01-01", "2026-08-31", "2026-10-14")
        assertEquals("2026-08-31", dates.first())
        assertEquals("2026-10-14", dates.last())
        assertEquals(45, dates.size)
    }

    @Test fun expandsEverySecondTuesday() {
        val dates = expandRRule(
            "FREQ=WEEKLY;BYDAY=TU;INTERVAL=2", "2026-09-01", "2026-08-31", "2026-10-14",
        )
        assertEquals(listOf("2026-09-01", "2026-09-15", "2026-09-29", "2026-10-13"), dates)
    }

    @Test fun expandsTheFirstOfEveryMonth() {
        val dates = expandRRule("FREQ=MONTHLY;BYMONTHDAY=1", "2026-01-01", "2026-08-31", "2026-10-14")
        assertEquals(listOf("2026-09-01", "2026-10-01"), dates)
    }

    @Test fun expandsTheLastFridayOfEveryMonth() {
        val dates = expandRRule(
            "FREQ=MONTHLY;BYDAY=FR;BYSETPOS=-1", "2026-01-01", "2026-08-31", "2026-11-14",
        )
        assertEquals(listOf("2026-09-25", "2026-10-30"), dates)
    }

    @Test fun expandsTheFirstFridayOfEveryMonth() {
        val dates = expandRRule(
            "FREQ=MONTHLY;BYDAY=FR;BYSETPOS=1", "2026-01-01", "2026-09-01", "2026-10-31",
        )
        assertEquals(listOf("2026-09-04", "2026-10-02"), dates)
    }

    @Test fun skipsMonthsWithoutA31stRatherThanClamping() {
        val dates = expandRRule("FREQ=MONTHLY;BYMONTHDAY=31", "2026-01-31", "2026-03-14", "2026-11-29")
        assertEquals(
            listOf("2026-03-31", "2026-05-31", "2026-07-31", "2026-08-31", "2026-10-31"),
            dates,
        )
        assertTrue(dates.none { it.startsWith("2026-02") })
    }

    @Test fun expandsWeekdaysOnly() {
        val dates = expandRRule(
            "FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR", "2026-01-01", "2026-08-31", "2026-10-14",
        )
        assertTrue(dates.isNotEmpty())
        assertEquals(33, dates.size)
        for (d in dates) {
            val dow = Dates.parseDate(d).dayOfWeek.value // Mon=1 .. Sun=7
            assertTrue("$d is a weekday", dow in 1..5)
        }
    }

    @Test fun honoursExdateInTheRuleString() {
        val dates = expandRRule(
            "FREQ=DAILY;EXDATE:20260915", "2026-01-01", "2026-09-13", "2026-09-17",
        )
        assertEquals(listOf("2026-09-13", "2026-09-14", "2026-09-16", "2026-09-17"), dates)
    }

    @Test fun expandsNthWeekdayOfTheMonth() {
        val dates = expandRRule(
            "FREQ=MONTHLY;BYDAY=2TU", "2026-01-01", "2026-09-01", "2026-10-31",
        )
        assertEquals(listOf("2026-09-08", "2026-10-13"), dates)
    }

    @Test fun honoursCountAndUntil() {
        assertEquals(
            listOf("2026-09-01", "2026-09-02", "2026-09-03"),
            expandRRule("FREQ=DAILY;COUNT=3", "2026-09-01", "2026-01-01", "2026-12-31"),
        )
        assertEquals(
            listOf("2026-09-01", "2026-09-02", "2026-09-03"),
            expandRRule("FREQ=DAILY;UNTIL=20260903", "2026-09-01", "2026-01-01", "2026-12-31"),
        )
        assertEquals(
            listOf("2026-09-01", "2026-09-02", "2026-09-03"),
            expandRRule("FREQ=DAILY;UNTIL=20260903T000000Z", "2026-09-01", "2026-01-01", "2026-12-31"),
        )
    }

    @Test fun expandsYearlyLeapDay() {
        val dates = expandRRule(
            "FREQ=YEARLY;BYMONTH=2;BYMONTHDAY=29", "2024-02-29", "2024-01-01", "2028-12-31",
        )
        assertEquals(listOf("2024-02-29", "2028-02-29"), dates)
    }

    @Test fun expandsYearlyByMonth() {
        val dates = expandRRule(
            "FREQ=YEARLY;BYMONTH=1,7;BYMONTHDAY=15", "2026-01-01", "2026-01-01", "2026-12-31",
        )
        assertEquals(listOf("2026-01-15", "2026-07-15"), dates)
    }

    @Test fun expandsMonthlyOnDaysExceptDecember() {
        val rule = buildRRule(
            ScheduleSpec(
                kind = PresetKind.MONTHLY,
                monthDays = setOf(12, 13, 14),
                monthMode = MonthMode.EXCEPT,
                selectedMonths = setOf(12),
            ),
        )
        val dates = expandRRule(rule, "2026-01-01", "2026-01-01", "2026-12-31")
        assertEquals(
            listOf(
                "2026-01-12", "2026-01-13", "2026-01-14",
                "2026-11-12", "2026-11-13", "2026-11-14",
            ),
            listOf(dates.first(), dates[1], dates[2], dates[dates.size - 3], dates[dates.size - 2], dates.last()),
        )
        assertTrue(dates.none { it.startsWith("2026-12") })
        assertEquals(33, dates.size)
    }

    @Test fun hijriRespectsByMonth() {
        val calendar = CalendarKind.ISLAMIC_UMALQURA
        val ramadan = expandRRule(
            "FREQ=MONTHLY;BYMONTHDAY=13;BYMONTH=9",
            "2026-01-01",
            "2026-01-01",
            "2027-12-31",
            calendar,
        )
        assertTrue(ramadan.isNotEmpty())
        assertTrue(ramadan.all { Calendars.toHijri(it, calendar).month == 9 })

        val notRamadan = expandRRule(
            "FREQ=MONTHLY;BYMONTHDAY=13;BYMONTH=1,2,3,4,5,6,7,8,10,11,12",
            "2026-01-01",
            "2026-01-01",
            "2027-12-31",
            calendar,
        )
        assertTrue(notRamadan.isNotEmpty())
        assertTrue(notRamadan.none { Calendars.toHijri(it, calendar).month == 9 })
    }

    @Test fun validatesRules() {
        assertTrue(validateRRule("FREQ=DAILY", "2026-01-01"))
        assertTrue(validateRRule("FREQ=WEEKLY;BYDAY=TU;INTERVAL=2", "2026-01-01"))
        assertTrue(validateRRule("FREQ=MONTHLY;BYMONTHDAY=13,14,15;CALENDAR=ISLAMIC_UMALQURA", "2026-01-01"))
        assertFalse(validateRRule("FREQ=NONSENSE", "2026-01-01"))
        assertFalse(validateRRule("FREQ=DAILY;INTERVAL=0", "2026-01-01"))
        assertFalse(validateRRule("FREQ=DAILY;COUNT=0", "2026-01-01"))
        assertFalse(validateRRule("FREQ=DAILY;BYMONTHDAY=32", "2026-01-01"))
        assertFalse(validateRRule("FREQ=DAILY;BYWEEKNO=1", "2026-01-01"))
        assertFalse(validateRRule("FREQ=DAILY", "not-a-date"))
        assertFalse(validateRRule("", "2026-01-01"))
    }

    @Test fun throwsInvalidRRuleErrorOnMalformedRules() {
        assertThrows(InvalidRRuleError::class.java) {
            expandRRule("FREQ=NONSENSE", "2026-01-01", "2026-01-01", "2026-12-31")
        }
        // Calendar-sensitive Hijri path must surface the same typed error so
        // the generator can isolate the rule instead of crashing.
        assertThrows(InvalidRRuleError::class.java) {
            expandRRule(
                "FREQ=NONSENSE;BYMONTHDAY=13", "2026-06-01", "2026-06-01", "2026-08-31",
                CalendarKind.ISLAMIC_UMALQURA,
            )
        }
    }

    @Test fun hijriFastingDays() {
        val dates = expandRRule(
            "FREQ=MONTHLY;BYMONTHDAY=13,14,15", "2026-06-16", "2026-06-01", "2026-08-31",
            CalendarKind.ISLAMIC_UMALQURA,
        )
        assertEquals(
            listOf(
                "2026-06-28", "2026-06-29", "2026-06-30",
                "2026-07-27", "2026-07-28", "2026-07-29",
                "2026-08-26", "2026-08-27", "2026-08-28",
            ),
            dates,
        )
    }

    @Test fun hijriRespectsDtstartAndInterval() {
        // dtstart 2026-07-15: June's 13/14/15 (in Hijri 1448-01) precede dtstart.
        val clipped = expandRRule(
            "FREQ=MONTHLY;BYMONTHDAY=13,14,15", "2026-07-15", "2026-06-01", "2026-08-31",
            CalendarKind.ISLAMIC_UMALQURA,
        )
        assertEquals(
            listOf("2026-07-27", "2026-07-28", "2026-07-29", "2026-08-26", "2026-08-27", "2026-08-28"),
            clipped,
        )

        // INTERVAL=2 anchored at dtstart's Hijri month (1448-01): months 1 and 3 hit.
        val everyTwo = expandRRule(
            "FREQ=MONTHLY;INTERVAL=2;BYMONTHDAY=13", "2026-06-20", "2026-06-01", "2026-09-05",
            CalendarKind.ISLAMIC_UMALQURA,
        )
        assertEquals(listOf("2026-06-28", "2026-08-26"), everyTwo)
    }

    @Test fun hijriLastFridayViaBySetPos() {
        // Last Friday of each Hijri month:
        // months 1448-01..03 end on 2026-07-15 / 2026-08-14 / 2026-09-13 (approx);
        // compute expectations from the calendars themselves rather than
        // hard-coding Gregorian dates the table may shift around Ramadan.
        val dates = expandRRule(
            "FREQ=MONTHLY;BYDAY=FR;BYSETPOS=-1", "2026-06-16", "2026-06-01", "2026-09-30",
            CalendarKind.ISLAMIC_UMALQURA,
        )
        assertTrue(dates.isNotEmpty())
        for (d in dates) {
            assertEquals(java.time.DayOfWeek.FRIDAY, Dates.parseDate(d).dayOfWeek)
            val h = Calendars.toHijri(d, CalendarKind.ISLAMIC_UMALQURA)
            val len = Calendars.hijriMonthLength(h.year, h.month, CalendarKind.ISLAMIC_UMALQURA)
            // No later Friday fits inside the same Hijri month.
            val sevenLater = Dates.addDays(d, 7)
            val hLater = Calendars.toHijri(sevenLater, CalendarKind.ISLAMIC_UMALQURA)
            assertTrue(hLater.month != h.month || hLater.year != h.year || len < h.day + 7)
        }
    }

    @Test fun splitExDatesAndCalendarQualifier() {
        val split = splitExDates("FREQ=DAILY;EXDATE:20260915,20260916")
        assertEquals("FREQ=DAILY", split.rule)
        assertEquals(listOf("2026-09-15", "2026-09-16"), split.exdates)

        val qualified = parseCalendarQualifier("FREQ=MONTHLY;BYMONTHDAY=13;CALENDAR=ISLAMIC_UMALQURA")
        assertEquals("FREQ=MONTHLY;BYMONTHDAY=13", qualified.rule)
        assertEquals(CalendarKind.ISLAMIC_UMALQURA, qualified.calendar)

        val plain = parseCalendarQualifier("FREQ=DAILY")
        assertEquals(CalendarKind.GREGORIAN, plain.calendar)

        assertTrue(isCalendarSensitive("FREQ=MONTHLY;BYMONTHDAY=13"))
        assertTrue(isCalendarSensitive("FREQ=MONTHLY;BYDAY=FR;BYSETPOS=-1"))
        assertFalse(isCalendarSensitive("FREQ=WEEKLY;BYDAY=TU"))
    }
}
