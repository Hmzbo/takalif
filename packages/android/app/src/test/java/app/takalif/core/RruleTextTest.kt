package app.takalif.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Ported from the v0.1.0 web client's RRULE preset tests. */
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

    @Test fun advancedRulesStayOnTheRawEditor() {
        assertNull(parseScheduleSpec("FREQ=MONTHLY;BYDAY=FR;BYSETPOS=-1"))
        assertNull(parseScheduleSpec("FREQ=MONTHLY;BYMONTHDAY=-1"))
        assertNull(parseScheduleSpec("FREQ=DAILY;COUNT=3"))
        assertNull(parseScheduleSpec("FREQ=DAILY;UNTIL=20260903"))
        assertNull(parseScheduleSpec("FREQ=YEARLY;BYMONTH=1;BYMONTHDAY=15"))
        assertNull(parseScheduleSpec("FREQ=DAILY;EXDATE:20260915"))
        assertNull(parseScheduleSpec("FREQ=MONTHLY;BYDAY=2TU"))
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
