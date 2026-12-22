package app.takalif.ui

import app.takalif.core.CalendarKind
import app.takalif.core.Calendars
import app.takalif.core.Dates
import app.takalif.core.OccurrenceCounts
import app.takalif.core.Settings
import app.takalif.core.Timezones
import app.takalif.core.calendarMonthName
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Display formatting, including the Hijri label helpers, on `java.time`.
 */

/** `0.667` → `"67%"`. `null` (nothing elapsed) renders as an em dash, never `0%`. */
fun formatAdherence(value: Double?): String {
    if (value == null) return "—"
    return "${(value * 100).roundToInt()}%"
}

/** `"20 / 30"` with the skipped count beside it, so the denominator is never hidden. */
fun formatCounts(counts: OccurrenceCounts): String {
    val base = "${counts.done} / ${counts.done + counts.missed}"
    return if (counts.skipped > 0) "$base · ${counts.skipped} skipped" else base
}

/** `"2026-10-04"` → `"Sun 4 Oct"`. */
fun formatDayLabel(date: String): String {
    val d = Dates.parseDate(date)
    val dow = d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)
    val month = d.month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)
    return "$dow ${d.dayOfMonth} $month"
}

/** `"2026-10-04"` → `"Sunday, 4 October 2026"` for the Today headline. */
fun formatDateLong(date: String): String {
    val d = Dates.parseDate(date)
    val dow = d.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
    val month = d.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
    return "$dow, ${d.dayOfMonth} $month ${d.year}"
}

/** `"2026-10-04"` → `"4 Oct 2026"` for picker fields and leave ranges. */
fun formatDateMedium(date: String): String {
    val d = Dates.parseDate(date)
    val month = d.month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)
    return "${d.dayOfMonth} $month ${d.year}"
}

/** Add (or subtract) whole days from a civil date. */
fun shiftDate(date: String, days: Int): String = Dates.addDays(date, days)

/** Format an `HH:MM` wall-clock value for display; falls back to the raw value. */
fun formatTimeLabel(value: String, is24Hour: Boolean): String {
    val (hour, minute) = runCatching { Timezones.parseTime(value) }.getOrNull() ?: return value
    if (is24Hour) return String.format(Locale.US, "%02d:%02d", hour, minute)
    val hour12 = when {
        hour == 0 -> 12
        hour > 12 -> hour - 12
        else -> hour
    }
    val suffix = if (hour < 12) "AM" else "PM"
    return String.format(Locale.US, "%d:%02d %s", hour12, minute, suffix)
}

/** Render a date in a Hijri calendar, e.g. `21 Rabi' II 1448`. */
fun formatHijriDate(date: String, calendar: CalendarKind): String? {
    if (calendar == CalendarKind.GREGORIAN) return null
    val h = runCatching { Calendars.toHijri(date, calendar) }.getOrNull() ?: return null
    val month = calendarMonthName(h.month, calendar)
    return "${h.day} $month ${h.year}"
}

/** The Hijri sub-label for a date when the user's display calendar is Hijri. */
fun hijriSubLabel(date: String, settings: Settings?): String? {
    val calendar = settings?.defaultCalendar ?: CalendarKind.GREGORIAN
    return formatHijriDate(date, calendar)
}

fun calendarLabel(kind: CalendarKind): String = when (kind) {
    CalendarKind.GREGORIAN -> "Gregorian"
    CalendarKind.ISLAMIC_UMALQURA -> "Hijri · Umm al-Qura"
    CalendarKind.ISLAMIC_CIVIL -> "Hijri · civil"
    CalendarKind.ISLAMIC_TBLA -> "Hijri · tabular"
}

val CALENDAR_KINDS: List<CalendarKind> = listOf(
    CalendarKind.GREGORIAN,
    CalendarKind.ISLAMIC_UMALQURA,
    CalendarKind.ISLAMIC_CIVIL,
    CalendarKind.ISLAMIC_TBLA,
)
