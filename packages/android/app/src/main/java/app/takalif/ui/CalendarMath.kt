package app.takalif.ui

import app.takalif.core.Dates

/**
 * Pure date-grid math for the Calendar tab. Ported from the v0.1.0 web
 * client; display-only arithmetic on `java.time.LocalDate`.
 * Weeks start Monday (ISO).
 */

/** Monday of the week containing `date`. */
fun weekStart(date: String): String {
    val d = Dates.parseDate(date)
    val back = (d.dayOfWeek.value + 6) % 7 // days since Monday
    return Dates.addDays(date, -back)
}

/** Seven consecutive dates starting at a Monday. */
fun weekDays(monday: String): List<String> =
    (0..6).map { Dates.addDays(monday, it) }

/** First civil date of the month containing `date`. */
fun monthFirst(date: String): String = Dates.startOfMonth(date)

/** Shift a date by whole calendar months, clamping to the target month length. */
fun shiftMonth(date: String, delta: Int): String = Dates.addMonths(date, delta)

/**
 * Monday-first grid covering a calendar month: leading days from the previous
 * month and trailing days from the next, so every row is a full week. Always
 * a multiple of 7 cells.
 */
fun monthGrid(year: Int, month: Int): List<String> {
    require(month in 1..12) { "Invalid month: $year-$month" }
    val first = java.time.LocalDate.of(year, month, 1)
    val lead = (first.dayOfWeek.value + 6) % 7
    val totalDays = first.lengthOfMonth()
    val lastDay = first.withDayOfMonth(totalDays)
    val trail = 6 - ((lastDay.dayOfWeek.value + 6) % 7)
    val start = first.minusDays(lead.toLong())
    return (0 until (lead + totalDays + trail)).map { i -> start.plusDays(i.toLong()).toString() }
}
