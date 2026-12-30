package app.takalif.ui

import androidx.annotation.StringRes
import app.takalif.R
import app.takalif.core.CalendarKind
import app.takalif.core.PresetKind
import app.takalif.core.ScheduleSpec
import app.takalif.core.WeekdayKey

/**
 * Starting points offered on Today's first-run empty state. Selecting one
 * opens the normal task form with the title and schedule prefilled; the user
 * can still edit anything before saving. Templates never pin a calendar: they
 * are interpreted in the user's default calendar (Gregorian or Hijri).
 */
data class QuickTaskTemplate(
    val id: String,
    @param:StringRes val titleRes: Int,
    @param:StringRes val subtitleRes: Int,
    val spec: ScheduleSpec,
    val calendar: CalendarKind? = null,
)

/** Calendar a template starts in: the template override, else the user's default. */
fun templateCalendar(template: QuickTaskTemplate?, defaultCalendar: CalendarKind): CalendarKind =
    template?.calendar ?: defaultCalendar

val QUICK_TASK_TEMPLATES: List<QuickTaskTemplate> = listOf(
    QuickTaskTemplate(
        id = "workout",
        titleRes = R.string.template_workout,
        subtitleRes = R.string.template_workout_subtitle,
        spec = ScheduleSpec(
            kind = PresetKind.WEEKLY,
            days = setOf(WeekdayKey.MO, WeekdayKey.WE, WeekdayKey.FR),
        ),
    ),
    QuickTaskTemplate(
        id = "reading",
        titleRes = R.string.template_reading,
        subtitleRes = R.string.template_reading_subtitle,
        spec = ScheduleSpec(kind = PresetKind.DAILY),
    ),
    QuickTaskTemplate(
        id = "rent",
        titleRes = R.string.template_rent,
        subtitleRes = R.string.template_rent_subtitle,
        spec = ScheduleSpec(
            kind = PresetKind.MONTHLY,
            monthDays = setOf(1),
        ),
    ),
)
