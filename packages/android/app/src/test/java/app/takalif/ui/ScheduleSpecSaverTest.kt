package app.takalif.ui

import androidx.compose.runtime.saveable.SaverScope
import app.takalif.core.EndMode
import app.takalif.core.MonthMode
import app.takalif.core.MonthlyDayMode
import app.takalif.core.PresetKind
import app.takalif.core.ScheduleSpec
import app.takalif.core.WeekdayKey
import org.junit.Assert.assertEquals
import org.junit.Test

class ScheduleSpecSaverTest {

    @Test
    fun roundTripsTheFullScheduleBuilderState() {
        val spec = ScheduleSpec(
            kind = PresetKind.MONTHLY,
            days = setOf(WeekdayKey.MO, WeekdayKey.FR),
            monthDays = setOf(12, 13, 14, 31),
            monthMode = MonthMode.EXCEPT,
            selectedMonths = setOf(12),
            interval = 2,
            custom = "FREQ=YEARLY;BYMONTH=1",
            monthlyDayMode = MonthlyDayMode.NTH_WEEKDAY,
            nthWeekday = WeekdayKey.FR,
            nthOrdinal = -1,
            endMode = EndMode.ON_DATE,
            endDate = "2027-03-31",
            endCount = 7,
        )
        val scope = object : SaverScope {
            override fun canBeSaved(value: Any): Boolean = true
        }
        val saved = with(ScheduleSpecSaver) { scope.save(spec) }
        assertEquals(spec, ScheduleSpecSaver.restore(saved!!))
    }
}
