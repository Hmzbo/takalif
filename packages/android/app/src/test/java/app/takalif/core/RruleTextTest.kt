package app.takalif.core

import org.junit.Assert.assertEquals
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
