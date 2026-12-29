package app.takalif.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Ported from the v0.1.0 web client's RRULE preset tests, extended for builder v2. */
class RruleTextTest {

    @Test fun buildsDaily() {
        assertEquals("FREQ=DAILY", buildRRule(PresetKind.DAILY))
        assertEquals("FREQ=DAILY;INTERVAL=3", buildRRule(PresetKind.DAILY, interval = 3))
    }

    @Test fun buildsWeekdays() {
        assertEquals("FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR", buildRRule(PresetKind.WEEKDAYS))
    }

    @Test fun buildsWeeklyMondayFirst() {
        assertEquals(
            "FREQ=WEEKLY;BYDAY=MO,FR",
            buildRRule(PresetKind.WEEKLY, days = listOf(WeekdayKey.FR, WeekdayKey.MO)),
        )
        assertEquals(
            "FREQ=WEEKLY;INTERVAL=2;BYDAY=TU",
            buildRRule(PresetKind.WEEKLY, days = listOf(WeekdayKey.TU), interval = 2),
        )
    }

    @Test fun defaultsEmptyWeeklyToMonday() {
        assertEquals("FREQ=WEEKLY;BYDAY=MO", buildRRule(PresetKind.WEEKLY, days = emptyList()))
    }

    @Test fun buildsMonthlyClampedAndDeduplicated() {
        assertEquals(
            "FREQ=MONTHLY;BYMONTHDAY=1,15,31",
            buildRRule(PresetKind.MONTHLY, monthDays = listOf(15, 1, 1, 99)),
        )
        assertEquals("FREQ=MONTHLY;BYMONTHDAY=1", buildRRule(PresetKind.MONTHLY))
    }

    @Test fun buildsMonthlyWithMonthFilter() {
        assertEquals(
            "FREQ=MONTHLY;BYMONTHDAY=12,13,14;BYMONTH=1,2,3,4,5,6,7,8,9,10,11",
            buildRRule(
                ScheduleSpec(
                    kind = PresetKind.MONTHLY,
                    monthDays = setOf(14, 12, 13),
                    monthMode = MonthMode.EXCEPT,
                    selectedMonths = setOf(12),
                ),
            ),
        )
        assertEquals(
            "FREQ=MONTHLY;BYMONTHDAY=15;BYMONTH=1,7",
            buildRRule(
                ScheduleSpec(
                    kind = PresetKind.MONTHLY,
                    monthDays = setOf(15),
                    monthMode = MonthMode.ONLY,
                    selectedMonths = setOf(7, 1),
                ),
            ),
        )
        // Selecting all months is the same as no filter.
        assertEquals(
            "FREQ=MONTHLY;BYMONTHDAY=1",
            buildRRule(
                ScheduleSpec(
                    kind = PresetKind.MONTHLY,
                    monthDays = setOf(1),
                    monthMode = MonthMode.ONLY,
                    selectedMonths = (1..12).toSet(),
                ),
            ),
        )
    }

    @Test fun buildsMonthlyNthWeekdayAndLastDay() {
        assertEquals(
            "FREQ=MONTHLY;BYDAY=TU;BYSETPOS=2",
            buildRRule(
                ScheduleSpec(
                    kind = PresetKind.MONTHLY,
                    monthlyDayMode = MonthlyDayMode.NTH_WEEKDAY,
                    nthWeekday = WeekdayKey.TU,
                    nthOrdinal = 2,
                ),
            ),
        )
        assertEquals(
            "FREQ=MONTHLY;BYDAY=FR;BYSETPOS=-1",
            buildRRule(
                ScheduleSpec(
                    kind = PresetKind.MONTHLY,
                    monthlyDayMode = MonthlyDayMode.NTH_WEEKDAY,
                    nthWeekday = WeekdayKey.FR,
                    nthOrdinal = -1,
                ),
            ),
        )
        assertEquals(
            "FREQ=MONTHLY;INTERVAL=2;BYDAY=MO;BYSETPOS=1;BYMONTH=1,7",
            buildRRule(
                ScheduleSpec(
                    kind = PresetKind.MONTHLY,
                    monthlyDayMode = MonthlyDayMode.NTH_WEEKDAY,
                    nthWeekday = WeekdayKey.MO,
                    nthOrdinal = 1,
                    interval = 2,
                    monthMode = MonthMode.ONLY,
                    selectedMonths = setOf(1, 7),
                ),
            ),
        )
        assertEquals(
            "FREQ=MONTHLY;BYMONTHDAY=-1",
            buildRRule(
                ScheduleSpec(
                    kind = PresetKind.MONTHLY,
                    monthlyDayMode = MonthlyDayMode.LAST_DAY,
                ),
            ),
        )
        assertEquals(
            "FREQ=MONTHLY;INTERVAL=3;BYMONTHDAY=-1;BYMONTH=1,2,3,4,5,6,7,8,9,10,11",
            buildRRule(
                ScheduleSpec(
                    kind = PresetKind.MONTHLY,
                    monthlyDayMode = MonthlyDayMode.LAST_DAY,
                    interval = 3,
                    monthMode = MonthMode.EXCEPT,
                    selectedMonths = setOf(12),
                ),
            ),
        )
    }

    @Test fun buildsEndsOnDateAndAfterCount() {
        assertEquals(
            "FREQ=DAILY;UNTIL=20270331",
            buildRRule(
                ScheduleSpec(
                    kind = PresetKind.DAILY,
                    endMode = EndMode.ON_DATE,
                    endDate = "2027-03-31",
                ),
            ),
        )
        assertEquals(
            "FREQ=WEEKLY;BYDAY=MO,FR;COUNT=5",
            buildRRule(
                ScheduleSpec(
                    kind = PresetKind.WEEKLY,
                    days = setOf(WeekdayKey.MO, WeekdayKey.FR),
                    endMode = EndMode.AFTER_COUNT,
                    endCount = 5,
                ),
            ),
        )
        assertEquals(
            "FREQ=MONTHLY;BYMONTHDAY=-1;BYMONTH=1,7;UNTIL=20261231",
            buildRRule(
                ScheduleSpec(
                    kind = PresetKind.MONTHLY,
                    monthlyDayMode = MonthlyDayMode.LAST_DAY,
                    monthMode = MonthMode.ONLY,
                    selectedMonths = setOf(1, 7),
                    endMode = EndMode.ON_DATE,
                    endDate = "2026-12-31",
                ),
            ),
        )
        assertEquals(
            "FREQ=MONTHLY;BYDAY=FR;BYSETPOS=-1;COUNT=6",
            buildRRule(
                ScheduleSpec(
                    kind = PresetKind.MONTHLY,
                    monthlyDayMode = MonthlyDayMode.NTH_WEEKDAY,
                    nthWeekday = WeekdayKey.FR,
                    nthOrdinal = -1,
                    endMode = EndMode.AFTER_COUNT,
                    endCount = 6,
                ),
            ),
        )
    }

    @Test fun parsesSimpleSchedulesForEditing() {
        assertEquals(
            ScheduleSpec(kind = PresetKind.DAILY, interval = 3),
            parseScheduleSpec("FREQ=DAILY;INTERVAL=3"),
        )
        assertEquals(
            ScheduleSpec(kind = PresetKind.WEEKDAYS),
            parseScheduleSpec("FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR"),
        )
        assertEquals(
            ScheduleSpec(
                kind = PresetKind.WEEKLY,
                days = setOf(WeekdayKey.MO, WeekdayKey.FR),
                interval = 2,
            ),
            parseScheduleSpec("FREQ=WEEKLY;INTERVAL=2;BYDAY=MO,FR"),
        )
        assertEquals(
            ScheduleSpec(
                kind = PresetKind.MONTHLY,
                monthDays = setOf(12, 13, 14),
                monthMode = MonthMode.EXCEPT,
                selectedMonths = setOf(12),
            ),
            parseScheduleSpec("FREQ=MONTHLY;BYMONTHDAY=12,13,14;BYMONTH=1,2,3,4,5,6,7,8,9,10,11"),
        )
        assertEquals(
            ScheduleSpec(
                kind = PresetKind.MONTHLY,
                monthDays = setOf(1, 15),
                monthMode = MonthMode.ONLY,
                selectedMonths = setOf(1, 7),
            ),
            parseScheduleSpec("FREQ=MONTHLY;BYMONTHDAY=1,15;BYMONTH=1,7"),
        )
    }

    @Test fun parsesMonthlyModesAndEndsForEditing() {
        assertEquals(
            ScheduleSpec(
                kind = PresetKind.MONTHLY,
                monthlyDayMode = MonthlyDayMode.NTH_WEEKDAY,
                nthWeekday = WeekdayKey.TU,
                nthOrdinal = 2,
            ),
            parseScheduleSpec("FREQ=MONTHLY;BYDAY=TU;BYSETPOS=2"),
        )
        // Ordinal prefix form (BYDAY=2TU) is equivalent and also editable.
        assertEquals(
            ScheduleSpec(
                kind = PresetKind.MONTHLY,
                monthlyDayMode = MonthlyDayMode.NTH_WEEKDAY,
                nthWeekday = WeekdayKey.TU,
                nthOrdinal = 2,
            ),
            parseScheduleSpec("FREQ=MONTHLY;BYDAY=2TU"),
        )
        assertEquals(
            ScheduleSpec(
                kind = PresetKind.MONTHLY,
                monthlyDayMode = MonthlyDayMode.NTH_WEEKDAY,
                nthWeekday = WeekdayKey.FR,
                nthOrdinal = -1,
            ),
            parseScheduleSpec("FREQ=MONTHLY;BYDAY=FR;BYSETPOS=-1"),
        )
        assertEquals(
            ScheduleSpec(
                kind = PresetKind.MONTHLY,
                monthlyDayMode = MonthlyDayMode.LAST_DAY,
            ),
            parseScheduleSpec("FREQ=MONTHLY;BYMONTHDAY=-1"),
        )
        assertEquals(
            ScheduleSpec(
                kind = PresetKind.DAILY,
                endMode = EndMode.AFTER_COUNT,
                endCount = 3,
            ),
            parseScheduleSpec("FREQ=DAILY;COUNT=3"),
        )
        assertEquals(
            ScheduleSpec(
                kind = PresetKind.WEEKLY,
                days = setOf(WeekdayKey.MO, WeekdayKey.FR),
                endMode = EndMode.ON_DATE,
                endDate = "2026-12-31",
            ),
            parseScheduleSpec("FREQ=WEEKLY;BYDAY=MO,FR;UNTIL=20261231"),
        )
        assertEquals(
            ScheduleSpec(
                kind = PresetKind.MONTHLY,
                monthMode = MonthMode.EXCEPT,
                selectedMonths = setOf(12),
                monthlyDayMode = MonthlyDayMode.NTH_WEEKDAY,
                nthWeekday = WeekdayKey.FR,
                nthOrdinal = -1,
                endMode = EndMode.AFTER_COUNT,
                endCount = 6,
            ),
            parseScheduleSpec(
                "FREQ=MONTHLY;BYDAY=FR;BYSETPOS=-1;BYMONTH=1,2,3,4,5,6,7,8,9,10,11;COUNT=6",
            ),
        )
        assertEquals(
            "2026-09-03",
            parseScheduleSpec("FREQ=DAILY;UNTIL=20260903T000000Z")?.endDate,
        )
    }

    @Test fun builtSpecsRoundTripThroughTheSimpleParser() {
        val specs = listOf(
            ScheduleSpec(kind = PresetKind.DAILY, interval = 2, endMode = EndMode.AFTER_COUNT, endCount = 4),
            ScheduleSpec(
                kind = PresetKind.WEEKLY,
                days = setOf(WeekdayKey.MO, WeekdayKey.WE),
                endMode = EndMode.ON_DATE,
                endDate = "2027-01-31",
            ),
            ScheduleSpec(
                kind = PresetKind.MONTHLY,
                monthDays = setOf(1, 15),
                monthMode = MonthMode.ONLY,
                selectedMonths = setOf(1, 7),
            ),
            ScheduleSpec(
                kind = PresetKind.MONTHLY,
                monthlyDayMode = MonthlyDayMode.NTH_WEEKDAY,
                nthWeekday = WeekdayKey.SU,
                nthOrdinal = -1,
                monthMode = MonthMode.EXCEPT,
                selectedMonths = setOf(12),
                endMode = EndMode.AFTER_COUNT,
                endCount = 12,
            ),
            ScheduleSpec(
                kind = PresetKind.MONTHLY,
                monthlyDayMode = MonthlyDayMode.LAST_DAY,
                interval = 2,
                endMode = EndMode.ON_DATE,
                endDate = "2028-02-29",
            ),
        )
        for (spec in specs) {
            assertEquals(spec, parseScheduleSpec(buildRRule(spec)))
        }
    }

    @Test fun expandsBuiltMonthlyModesToTheExpectedDates() {
        val secondTuesday = ScheduleSpec(
            kind = PresetKind.MONTHLY,
            monthlyDayMode = MonthlyDayMode.NTH_WEEKDAY,
            nthWeekday = WeekdayKey.TU,
            nthOrdinal = 2,
        )
        assertEquals(
            listOf("2026-10-13", "2026-11-10", "2026-12-08"),
            expandRRule(buildRRule(secondTuesday), "2026-09-30", "2026-09-30", "2026-12-31"),
        )

        val lastFriday = ScheduleSpec(
            kind = PresetKind.MONTHLY,
            monthlyDayMode = MonthlyDayMode.NTH_WEEKDAY,
            nthWeekday = WeekdayKey.FR,
            nthOrdinal = -1,
        )
        assertEquals(
            listOf("2026-10-30", "2026-11-27", "2026-12-25"),
            expandRRule(buildRRule(lastFriday), "2026-09-30", "2026-09-30", "2026-12-31"),
        )

        val lastDay = ScheduleSpec(
            kind = PresetKind.MONTHLY,
            monthlyDayMode = MonthlyDayMode.LAST_DAY,
        )
        assertEquals(
            listOf("2026-10-31", "2026-11-30", "2026-12-31"),
            expandRRule(buildRRule(lastDay), "2026-09-30", "2026-10-01", "2026-12-31"),
        )

        val lastDayExceptDecember = lastDay.copy(
            monthMode = MonthMode.EXCEPT,
            selectedMonths = setOf(12),
        )
        assertEquals(
            listOf("2026-10-31", "2026-11-30", "2027-01-31"),
            expandRRule(
                buildRRule(lastDayExceptDecember),
                "2026-09-30",
                "2026-10-01",
                "2027-01-31",
            ),
        )
    }

    @Test fun expandsBuiltEndsToTheExpectedDates() {
        val until = ScheduleSpec(
            kind = PresetKind.DAILY,
            endMode = EndMode.ON_DATE,
            endDate = "2026-10-02",
        )
        assertEquals(
            listOf("2026-09-29", "2026-09-30", "2026-10-01", "2026-10-02"),
            expandRRule(buildRRule(until), "2026-09-29", "2026-09-29", "2026-10-10"),
        )

        val count = ScheduleSpec(
            kind = PresetKind.DAILY,
            endMode = EndMode.AFTER_COUNT,
            endCount = 3,
        )
        assertEquals(
            listOf("2026-09-29", "2026-09-30", "2026-10-01"),
            expandRRule(buildRRule(count), "2026-09-29", "2026-09-29", "2026-10-10"),
        )
    }

    @Test fun upcomingOccurrencesUsesTheSingleExpander() {
        assertEquals(
            listOf("2026-09-30", "2026-10-01", "2026-10-02"),
            upcomingOccurrences("FREQ=DAILY", "2026-09-30", CalendarKind.GREGORIAN, "2026-09-30"),
        )
        assertEquals(
            listOf("2026-10-05", "2026-10-06", "2026-10-07"),
            upcomingOccurrences("FREQ=DAILY", "2026-10-05", CalendarKind.GREGORIAN, "2026-09-30"),
        )
        assertEquals(
            listOf("2026-10-13", "2026-11-10", "2026-12-08"),
            upcomingOccurrences(
                "FREQ=MONTHLY;BYDAY=TU;BYSETPOS=2",
                "2026-09-30",
                CalendarKind.GREGORIAN,
                "2026-09-30",
            ),
        )
        assertEquals(
            listOf("2026-01-31", "2026-02-28", "2026-03-31"),
            upcomingOccurrences(
                "FREQ=MONTHLY;BYMONTHDAY=-1",
                "2026-01-01",
                CalendarKind.GREGORIAN,
                "2026-01-15",
            ),
        )
    }

    @Test fun upcomingOccurrencesRespectsCountUntilAndInvalidRules() {
        // COUNT counts from dtstart, not from the preview anchor.
        assertEquals(
            listOf("2026-09-30", "2026-10-01"),
            upcomingOccurrences(
                "FREQ=DAILY;COUNT=3",
                "2026-09-29",
                CalendarKind.GREGORIAN,
                "2026-09-30",
            ),
        )
        assertEquals(
            listOf("2026-09-29", "2026-09-30"),
            upcomingOccurrences(
                "FREQ=DAILY;UNTIL=20260930",
                "2026-09-29",
                CalendarKind.GREGORIAN,
                "2026-09-29",
            ),
        )
        assertEquals(
            emptyList<String>(),
            upcomingOccurrences("FREQ=DAILY;UNTIL=20260901", "2026-09-01", CalendarKind.GREGORIAN, "2026-09-30"),
        )
        assertEquals(
            emptyList<String>(),
            upcomingOccurrences("NOT-AN-RRULE", "2026-09-01", CalendarKind.GREGORIAN, "2026-09-30"),
        )
    }

    @Test fun advancedRulesStayOnTheRawEditor() {
        assertNull(parseScheduleSpec("FREQ=MONTHLY;BYDAY=MO,TU;BYSETPOS=1"))
        assertNull(parseScheduleSpec("FREQ=MONTHLY;BYMONTHDAY=-2"))
        assertNull(parseScheduleSpec("FREQ=MONTHLY;BYDAY=5MO"))
        assertNull(parseScheduleSpec("FREQ=DAILY;COUNT=3;UNTIL=20260903"))
        assertNull(parseScheduleSpec("FREQ=YEARLY;BYMONTH=1;BYMONTHDAY=15"))
        assertNull(parseScheduleSpec("FREQ=DAILY;EXDATE:20260915"))
        assertNull(parseScheduleSpec("NOT-AN-RRULE"))
    }

    @Test fun reportsIncompleteScheduleSpecs() {
        assertEquals("Pick at least one weekday.", scheduleIssue(ScheduleSpec(kind = PresetKind.WEEKLY)))
        assertEquals(null, scheduleIssue(ScheduleSpec(kind = PresetKind.WEEKLY, days = setOf(WeekdayKey.MO))))
        assertEquals("Pick at least one day of the month.", scheduleIssue(ScheduleSpec(kind = PresetKind.MONTHLY)))
        assertEquals(
            "Pick at least one month to skip.",
            scheduleIssue(
                ScheduleSpec(
                    kind = PresetKind.MONTHLY,
                    monthDays = setOf(1),
                    monthMode = MonthMode.EXCEPT,
                ),
            ),
        )
        assertEquals(
            "Keep at least one month.",
            scheduleIssue(
                ScheduleSpec(
                    kind = PresetKind.MONTHLY,
                    monthDays = setOf(1),
                    monthMode = MonthMode.EXCEPT,
                    selectedMonths = (1..12).toSet(),
                ),
            ),
        )
        assertEquals(
            "Pick a weekday.",
            scheduleIssue(
                ScheduleSpec(
                    kind = PresetKind.MONTHLY,
                    monthlyDayMode = MonthlyDayMode.NTH_WEEKDAY,
                    nthOrdinal = 1,
                ),
            ),
        )
        assertEquals(
            "Pick which weekday occurrence.",
            scheduleIssue(
                ScheduleSpec(
                    kind = PresetKind.MONTHLY,
                    monthlyDayMode = MonthlyDayMode.NTH_WEEKDAY,
                    nthWeekday = WeekdayKey.MO,
                    nthOrdinal = 5,
                ),
            ),
        )
        assertEquals(null, scheduleIssue(ScheduleSpec(kind = PresetKind.MONTHLY, monthlyDayMode = MonthlyDayMode.LAST_DAY)))
        assertEquals(
            "Pick an end date.",
            scheduleIssue(ScheduleSpec(kind = PresetKind.DAILY, endMode = EndMode.ON_DATE)),
        )
        assertEquals(
            "End date must not be before the start date.",
            scheduleIssue(
                ScheduleSpec(kind = PresetKind.DAILY, endMode = EndMode.ON_DATE, endDate = "2026-09-01"),
                dtstart = "2026-09-30",
            ),
        )
        assertEquals(
            "Enter how many times it should repeat.",
            scheduleIssue(ScheduleSpec(kind = PresetKind.DAILY, endMode = EndMode.AFTER_COUNT)),
        )
        assertEquals(
            null,
            scheduleIssue(
                ScheduleSpec(kind = PresetKind.DAILY, endMode = EndMode.AFTER_COUNT, endCount = 3),
            ),
        )
        assertEquals("A schedule is required.", scheduleIssue(ScheduleSpec(kind = PresetKind.CUSTOM)))
    }

    @Test fun floorsIntervalAtOne() {
        assertEquals("FREQ=DAILY", buildRRule(PresetKind.DAILY, interval = 0))
        assertEquals("FREQ=DAILY", buildRRule(PresetKind.DAILY, interval = -4))
    }

    @Test fun passesCustomThroughTrimmed() {
        assertEquals("FREQ=YEARLY", buildRRule(PresetKind.CUSTOM, custom = "  FREQ=YEARLY  "))
    }

    @Test fun describesTheCommonShapes() {
        assertEquals("Every day", describeRRule("FREQ=DAILY"))
        assertEquals("Every 3 days", describeRRule("FREQ=DAILY;INTERVAL=3"))
        assertEquals("Weekdays", describeRRule("FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR"))
        assertEquals("Every week · Mon, Fri", describeRRule("FREQ=WEEKLY;BYDAY=MO,FR"))
        assertEquals("Every 2 weeks · Tue", describeRRule("FREQ=WEEKLY;INTERVAL=2;BYDAY=TU"))
        assertEquals("Every month · 1st", describeRRule("FREQ=MONTHLY;BYMONTHDAY=1"))
        assertEquals("Every month · 13th, 14th, 15th", describeRRule("FREQ=MONTHLY;BYMONTHDAY=13,14,15"))
        assertEquals("Every 2 months · 21st", describeRRule("FREQ=MONTHLY;INTERVAL=2;BYMONTHDAY=21"))
        assertEquals("Every month · 11th, 12th, 13th", describeRRule("FREQ=MONTHLY;BYMONTHDAY=11,12,13"))
    }

    @Test fun describesNthWeekdaysLastDaysAndEnds() {
        assertEquals("Every month · second Tuesday", describeRRule("FREQ=MONTHLY;BYDAY=TU;BYSETPOS=2"))
        assertEquals("Every month · second Tuesday", describeRRule("FREQ=MONTHLY;BYDAY=2TU"))
        assertEquals("Every month · last Friday", describeRRule("FREQ=MONTHLY;BYDAY=FR;BYSETPOS=-1"))
        assertEquals("Every 2 months · last Friday", describeRRule("FREQ=MONTHLY;INTERVAL=2;BYDAY=FR;BYSETPOS=-1"))
        assertEquals("Every month · last day", describeRRule("FREQ=MONTHLY;BYMONTHDAY=-1"))
        assertEquals("Every 3 months · last day", describeRRule("FREQ=MONTHLY;INTERVAL=3;BYMONTHDAY=-1"))
        assertEquals("Every day · 5 times", describeRRule("FREQ=DAILY;COUNT=5"))
        assertEquals("Every day · once", describeRRule("FREQ=DAILY;COUNT=1"))
        assertEquals("Every day · until 3 September 2026", describeRRule("FREQ=DAILY;UNTIL=20260903"))
        assertEquals(
            "Every day · until 3 September 2026",
            describeRRule("FREQ=DAILY;UNTIL=20260903T000000Z"),
        )
        assertEquals(
            "Every month · last Friday · except December · 6 times",
            describeRRule(
                "FREQ=MONTHLY;BYDAY=FR;BYSETPOS=-1;BYMONTH=1,2,3,4,5,6,7,8,9,10,11;COUNT=6",
            ),
        )
    }

    @Test fun describesMonthFilters() {
        assertEquals(
            "Every month · 12th, 13th, 14th · except December",
            describeRRule("FREQ=MONTHLY;BYMONTHDAY=12,13,14;BYMONTH=1,2,3,4,5,6,7,8,9,10,11"),
        )
        assertEquals(
            "Every month · 15th · only in January, July",
            describeRRule("FREQ=MONTHLY;BYMONTHDAY=15;BYMONTH=1,7"),
        )
        // Hijri month numbers use Hijri names.
        assertEquals(
            "Every month · 13th · only in Ramadan",
            describeRRule(
                "FREQ=MONTHLY;BYMONTHDAY=13;BYMONTH=9",
                CalendarKind.ISLAMIC_UMALQURA,
            ),
        )
    }

    @Test fun fallsBackToRawValueForUnrecognised() {
        assertEquals("FREQ=YEARLY;BYMONTH=1", describeRRule("FREQ=YEARLY;BYMONTH=1"))
    }

    @Test fun parsesMonthDaysIgnoringJunk() {
        assertEquals(listOf(1, 15), parseMonthDays("1, 15"))
        assertEquals(listOf(7, 31), parseMonthDays("31,0,32,abc,,7"))
        assertEquals(emptyList<Int>(), parseMonthDays(""))
    }

    @Test fun presetMetadataCoversEveryKindOnce() {
        assertEquals(
            listOf("Custom", "Every day", "Monthly", "Weekdays", "Weekly"),
            PresetKind.entries.map { it.label }.sorted(),
        )
        assertEquals(
            listOf("MO", "TU", "WE", "TH", "FR", "SA", "SU"),
            WEEKDAYS_LIST.map { it.code },
        )
    }
}
