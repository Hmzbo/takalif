package app.takalif.ui

import app.takalif.core.CalendarKind
import app.takalif.core.Calendars
import app.takalif.core.Dates
import app.takalif.core.OccurrenceCounts
import app.takalif.core.Settings
import app.takalif.core.Timezones
import app.takalif.core.TrendUnit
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
fun formatCounts(counts: OccurrenceCounts, skippedLabel: String = "skipped"): String {
    val base = "${counts.done} / ${counts.done + counts.missed}"
    return if (counts.skipped > 0) "$base · ${counts.skipped} $skippedLabel" else base
}

/** `"2026-10-04"` → `"Sun 4 Oct"`. [locale] lets calendar headers localize. */
fun formatDayLabel(date: String, locale: Locale = Locale.ENGLISH): String {
    val d = Dates.parseDate(date)
    val dow = d.dayOfWeek.getDisplayName(TextStyle.SHORT, locale)
    val month = d.month.getDisplayName(TextStyle.SHORT, locale)
    return "$dow ${d.dayOfMonth} $month"
}

/** `"2026-10-05"` → `"Mon"` (localized short weekday for calendar headers). */
fun formatWeekdayShort(date: String, locale: Locale = Locale.ENGLISH): String =
    Dates.parseDate(date).dayOfWeek.getDisplayName(TextStyle.SHORT, locale)

/** `"2026-10-05"` → `"October 2026"` (localized month heading). */
fun formatMonthYear(date: String, locale: Locale = Locale.ENGLISH): String {
    val d = Dates.parseDate(date)
    val month = d.month.getDisplayName(TextStyle.FULL, locale)
    return "$month ${d.year}"
}

/**
 * Readable trend bucket label: day, 7-day span or month, widening month labels
 * with a year when the range crosses a year boundary.
 */
fun formatTrendLabel(
    bucket: String,
    unit: TrendUnit,
    rangeTo: String,
    includeYear: Boolean = false,
    locale: Locale = Locale.ENGLISH,
): String {
    val d = Dates.parseDate(bucket)
    val short = { month: java.time.Month -> month.getDisplayName(TextStyle.SHORT, locale) }
    return when (unit) {
        TrendUnit.DAY -> {
            val base = "${d.dayOfMonth} ${short(d.month)}"
            if (includeYear) "$base ${d.year}" else base
        }
        TrendUnit.WEEK -> {
            val end = Dates.minDate(rangeTo, Dates.addDays(bucket, 6))
            val e = Dates.parseDate(end)
            val base = if (d.month == e.month && d.year == e.year) {
                "${d.dayOfMonth}–${e.dayOfMonth} ${short(d.month)}"
            } else {
                "${d.dayOfMonth} ${short(d.month)}–${e.dayOfMonth} ${short(e.month)}"
            }
            if (includeYear) "$base ${d.year}" else base
        }
        TrendUnit.MONTH -> {
            val month = short(d.month)
            if (includeYear) "$month ${d.year}" else month
        }
    }
}

private const val DAY_MILLIS = 24 * 60 * 60 * 1000L

/** Human status for the Settings backup nudge. */
fun formatBackupNudge(lastBackupMillis: Long?, nowMillis: Long): String {
    if (lastBackupMillis == null) return "No backup yet — export one to keep your ledger safe."
    val days = ((nowMillis - lastBackupMillis).coerceAtLeast(0L)) / DAY_MILLIS
    return when {
        days == 0L -> "Last backup: today."
        days == 1L -> "Last backup: yesterday."
        days < 30L -> "Last backup: $days days ago."
        else -> "Last backup: $days days ago — consider exporting a fresh backup."
    }
}

fun backupNeedsNudge(lastBackupMillis: Long?, nowMillis: Long): Boolean {
    if (lastBackupMillis == null) return true
    return nowMillis - lastBackupMillis > 30 * DAY_MILLIS
}

/** `"2026-10-04"` → `"Sunday, 4 October 2026"` for the Today headline. */
fun formatDateLong(date: String, locale: Locale = Locale.ENGLISH): String {
    val d = Dates.parseDate(date)
    val dow = d.dayOfWeek.getDisplayName(TextStyle.FULL, locale)
    val month = d.month.getDisplayName(TextStyle.FULL, locale)
    return "$dow, ${d.dayOfMonth} $month ${d.year}"
}

/** `"2026-10-04"` → `"4 Oct 2026"` for picker fields and leave ranges. */
fun formatDateMedium(date: String, locale: Locale = Locale.ENGLISH): String {
    val d = Dates.parseDate(date)
    val month = d.month.getDisplayName(TextStyle.SHORT, locale)
    return "${d.dayOfMonth} $month ${d.year}"
}

/** Full month name for year-in-review labels. */
fun formatMonthName(month: Int, locale: Locale = Locale.ENGLISH): String =
    java.time.Month.of(month).getDisplayName(TextStyle.FULL, locale)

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
fun formatHijriDate(
    date: String,
    calendar: CalendarKind,
    locale: Locale = Locale.ENGLISH,
): String? {
    if (calendar == CalendarKind.GREGORIAN) return null
    val h = runCatching { Calendars.toHijri(date, calendar) }.getOrNull() ?: return null
    val month = calendarMonthName(h.month, calendar, locale)
    return "${h.day} $month ${h.year}"
}

/** The Hijri sub-label for a date when the user's display calendar is Hijri. */
fun hijriSubLabel(
    date: String,
    settings: Settings?,
    locale: Locale = Locale.ENGLISH,
): String? {
    val calendar = settings?.defaultCalendar ?: CalendarKind.GREGORIAN
    return formatHijriDate(date, calendar, locale)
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
