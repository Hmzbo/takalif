package app.takalif.ui

import app.takalif.core.PresetKind
import app.takalif.core.ScheduleSpec
import app.takalif.core.WeekdayKey

/**
 * Starting points offered on Today's first-run empty state. Selecting one
 * opens the normal task form with the title and schedule prefilled; the user
 * can still edit anything before saving.
 */
data class QuickTaskTemplate(
    val id: String,
    val title: String,
    val subtitle: String,
    val spec: ScheduleSpec,
)

val QUICK_TASK_TEMPLATES: List<QuickTaskTemplate> = listOf(
    QuickTaskTemplate(
        id = "workout",
        title = "Workout",
        subtitle = "Mon, Wed, Fri",
        spec = ScheduleSpec(
            kind = PresetKind.WEEKLY,
            days = setOf(WeekdayKey.MO, WeekdayKey.WE, WeekdayKey.FR),
        ),
    ),
    QuickTaskTemplate(
        id = "reading",
        title = "Reading",
        subtitle = "Every day",
        spec = ScheduleSpec(kind = PresetKind.DAILY),
    ),
    QuickTaskTemplate(
        id = "rent",
        title = "Rent",
        subtitle = "1st of every month",
        spec = ScheduleSpec(
            kind = PresetKind.MONTHLY,
            monthDays = setOf(1),
        ),
    ),
)
