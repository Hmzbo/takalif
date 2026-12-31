package app.takalif.ui

import app.takalif.core.Dates
import java.time.DayOfWeek

/**
 * Pure date-grid math for the Calendar tab. Ported from the v0.1.0 web
 * client; display-only arithmetic on `java.time.LocalDate`.
 * Weeks start on Monday by default; the user can choose Sunday or Saturday.
 */

/** Start of the week containing `date` for the chosen first day of week. */
fun weekStart(date: String, weekStartsOn: DayOfWeek = DayOfWeek.MONDAY): String {
    val d = Dates.parseDate(date)
    val back = (d.dayOfWeek.value - weekStartsOn.value + 7) % 7
    return Dates.addDays(date, -back)
}

/** Seven consecutive dates starting at the given week start. */
fun weekDays(start: String): List<String> =
    (0..6).map { Dates.addDays(start, it) }

/** First civil date of the month containing `date`. */
fun monthFirst(date: String): String = Dates.startOfMonth(date)

/** Shift a date by whole calendar months, clamping to the target month length. */
fun shiftMonth(date: String, delta: Int): String = Dates.addMonths(date, delta)

/**
 * Week-start-aware grid covering a calendar month: leading days from the
 * previous month and trailing days from the next, so every row is a full week.
 * Always a multiple of 7 cells.
 */
fun monthGrid(
    year: Int,
    month: Int,
    weekStartsOn: DayOfWeek = DayOfWeek.MONDAY,
): List<String> {
    require(month in 1..12) { "Invalid month: $year-$month" }
    val first = java.time.LocalDate.of(year, month, 1)
    val lead = (first.dayOfWeek.value - weekStartsOn.value + 7) % 7
    val totalDays = first.lengthOfMonth()
    val lastDay = first.withDayOfMonth(totalDays)
    val trail = 6 - ((lastDay.dayOfWeek.value - weekStartsOn.value + 7) % 7)
    val start = first.minusDays(lead.toLong())
    return (0 until (lead + totalDays + trail)).map { i -> start.plusDays(i.toLong()).toString() }
}
