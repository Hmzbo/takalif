package app.takalif.core

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class RruleTextArabicTest {

    private val ar = Locale.forLanguageTag("ar")

    @Test
    fun describesCommonSchedulesInArabic() {
        assertEquals("كل يوم · 5 مرات", describeRRule("FREQ=DAILY;COUNT=5", locale = ar))
        assertEquals(
            "كل أسبوع · الاثنين، الجمعة",
            describeRRule("FREQ=WEEKLY;BYDAY=MO,FR", locale = ar),
        )
        assertEquals(
            "كل شهر · الثلاثاء الثاني",
            describeRRule("FREQ=MONTHLY;BYDAY=TU;BYSETPOS=2", locale = ar),
        )
        assertEquals(
            "كل شهر · آخر يوم · فقط في يناير، يوليو",
            describeRRule("FREQ=MONTHLY;BYMONTHDAY=-1;BYMONTH=1,7", locale = ar),
        )
        assertEquals(
            "كل يوم · حتى 3 سبتمبر 2026",
            describeRRule("FREQ=DAILY;UNTIL=20260903", locale = ar),
        )
        assertEquals(
            "كل شهر · آخر يوم · ما عدا ديسمبر · 6 مرات",
            describeRRule(
                "FREQ=MONTHLY;BYMONTHDAY=-1;BYMONTH=1,2,3,4,5,6,7,8,9,10,11;COUNT=6",
                locale = ar,
            ),
        )
    }

    @Test
    fun localizesMonthNamesAndValidationMessages() {
        assertEquals("سبتمبر", calendarMonthName(9, CalendarKind.GREGORIAN, ar))
        assertEquals("رمضان", calendarMonthName(9, CalendarKind.ISLAMIC_UMALQURA, ar))
        assertEquals("September", calendarMonthName(9, CalendarKind.GREGORIAN))
        assertEquals(
            "اختر يوماً واحداً على الأقل من أيام الأسبوع.",
            scheduleIssue(ScheduleSpec(kind = PresetKind.WEEKLY), locale = ar),
        )
        assertEquals(
            "Pick at least one weekday.",
            scheduleIssue(ScheduleSpec(kind = PresetKind.WEEKLY)),
        )
    }
}
