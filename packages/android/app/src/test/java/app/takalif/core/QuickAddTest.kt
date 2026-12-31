package app.takalif.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QuickAddTest {

    private fun assertParsed(
        input: String,
        title: String,
        spec: ScheduleSpec,
    ) {
        val result = parseQuickAdd(input)
        assertEquals("title for '$input'", title, result?.title)
        assertEquals("spec for '$input'", spec, result?.spec)
    }

    @Test fun parsesDailyPhrases() {
        assertParsed("Workout every day", "Workout", ScheduleSpec(kind = PresetKind.DAILY))
        assertParsed("Read daily", "Read", ScheduleSpec(kind = PresetKind.DAILY))
        assertParsed(
            "Stretch every 2 days",
            "Stretch",
            ScheduleSpec(kind = PresetKind.DAILY, interval = 2),
        )
    }

    @Test fun parsesWeekdayAndWeeklyPhrases() {
        assertParsed("Standup weekdays", "Standup", ScheduleSpec(kind = PresetKind.WEEKDAYS))
        assertParsed(
            "Gym Mon Wed Fri",
            "Gym",
            ScheduleSpec(
                kind = PresetKind.WEEKLY,
                days = setOf(WeekdayKey.MO, WeekdayKey.WE, WeekdayKey.FR),
            ),
        )
        assertParsed(
            "Call mom every 2 weeks on Sunday",
            "Call mom",
            ScheduleSpec(
                kind = PresetKind.WEEKLY,
                days = setOf(WeekdayKey.SU),
                interval = 2,
            ),
        )
        assertParsed(
            "Team sync weekly",
            "Team sync",
            ScheduleSpec(kind = PresetKind.WEEKLY, days = setOf(WeekdayKey.MO)),
        )
    }

    @Test fun parsesMonthlyPhrases() {
        assertParsed(
            "Rent on the 1st of every month",
            "Rent",
            ScheduleSpec(kind = PresetKind.MONTHLY, monthDays = setOf(1)),
        )
        assertParsed(
            "Pay bills on the 15th and 30th of each month",
            "Pay bills",
            ScheduleSpec(kind = PresetKind.MONTHLY, monthDays = setOf(15, 30)),
        )
        assertParsed(
            "Team sync every 2nd Tuesday",
            "Team sync",
            ScheduleSpec(
                kind = PresetKind.MONTHLY,
                monthlyDayMode = MonthlyDayMode.NTH_WEEKDAY,
                nthWeekday = WeekdayKey.TU,
                nthOrdinal = 2,
            ),
        )
        assertParsed(
            "Book club last Friday of every month",
            "Book club",
            ScheduleSpec(
                kind = PresetKind.MONTHLY,
                monthlyDayMode = MonthlyDayMode.NTH_WEEKDAY,
                nthWeekday = WeekdayKey.FR,
                nthOrdinal = -1,
            ),
        )
        assertParsed(
            "Report last day of every month",
            "Report",
            ScheduleSpec(
                kind = PresetKind.MONTHLY,
                monthlyDayMode = MonthlyDayMode.LAST_DAY,
            ),
        )
    }

    @Test fun parsesArabicPhrases() {
        assertParsed("الرياضة كل يوم", "الرياضة", ScheduleSpec(kind = PresetKind.DAILY))
        assertParsed(
            "القراءة كل يومين",
            "القراءة",
            ScheduleSpec(kind = PresetKind.DAILY, interval = 2),
        )
        assertParsed("العمل أيام الأسبوع", "العمل", ScheduleSpec(kind = PresetKind.WEEKDAYS))
        assertParsed(
            "الإيجار يوم 1 من كل شهر",
            "الإيجار",
            ScheduleSpec(kind = PresetKind.MONTHLY, monthDays = setOf(1)),
        )
        assertParsed(
            "الاجتماع كل ثاني ثلاثاء",
            "الاجتماع",
            ScheduleSpec(
                kind = PresetKind.MONTHLY,
                monthlyDayMode = MonthlyDayMode.NTH_WEEKDAY,
                nthWeekday = WeekdayKey.TU,
                nthOrdinal = 2,
            ),
        )
        assertParsed(
            "النادي كل 2 أسابيع السبت",
            "النادي",
            ScheduleSpec(
                kind = PresetKind.WEEKLY,
                days = setOf(WeekdayKey.SA),
                interval = 2,
            ),
        )
        assertParsed(
            "التقرير آخر يوم من كل شهر",
            "التقرير",
            ScheduleSpec(
                kind = PresetKind.MONTHLY,
                monthlyDayMode = MonthlyDayMode.LAST_DAY,
            ),
        )
    }

    @Test fun rejectsPhrasesWithoutAScheduleOrTitle() {
        assertNull(parseQuickAdd(""))
        assertNull(parseQuickAdd("Buy milk"))
        assertNull(parseQuickAdd("every day"))
    }
}
