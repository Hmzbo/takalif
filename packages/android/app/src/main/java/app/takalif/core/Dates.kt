package app.takalif.core

/**
 * A calendar date with no time or offset, e.g. "2026-09-30".
 * Represented as a String so it is immutable, comparable, and serialisable
 * without any timezone ambiguity. All arithmetic runs on java.time.LocalDate,
 * which is a civil date by construction — the D2 invariant is enforced by
 * the type system rather than by convention.
 */
typealias LocalDate = String

object Dates {
    private val ISO_DATE = Regex("""^\d{4}-\d{2}-\d{2}$""")

    /** Parse `YYYY-MM-DD` into a java.time.LocalDate. Throws on impossible dates. */
    fun parseDate(date: LocalDate): java.time.LocalDate {
        require(ISO_DATE.matches(date)) { "Invalid LocalDate: $date" }
        return java.time.LocalDate.parse(date)
    }

    /** Format a java.time.LocalDate back into a `YYYY-MM-DD` string. */
    fun formatDate(dt: java.time.LocalDate): LocalDate = dt.toString()

    fun isValidDate(date: Any?): Boolean =
        date is String && ISO_DATE.matches(date) && runCatching { parseDate(date) }.isSuccess

    fun addDays(date: LocalDate, days: Int): LocalDate =
        formatDate(parseDate(date).plusDays(days.toLong()))

    fun addMonths(date: LocalDate, months: Int): LocalDate {
        val d = parseDate(date)
        val target = d.plusMonths(months.toLong())
        val clampedDay = minOf(d.dayOfMonth, target.lengthOfMonth())
        return formatDate(target.withDayOfMonth(clampedDay))
    }

    fun daysBetween(a: LocalDate, b: LocalDate): Int =
        java.time.temporal.ChronoUnit.DAYS.between(parseDate(a), parseDate(b)).toInt()

    fun compareDates(a: LocalDate, b: LocalDate): Int = a.compareTo(b)

    fun isWithin(date: LocalDate, from: LocalDate, to: LocalDate): Boolean =
        date >= from && date <= to

    fun minDate(a: LocalDate, b: LocalDate): LocalDate = if (a <= b) a else b

    fun maxDate(a: LocalDate, b: LocalDate): LocalDate = if (a >= b) a else b

    /** Inclusive list of dates from `from` to `to`. */
    fun eachDate(from: LocalDate, to: LocalDate): List<LocalDate> {
        val out = mutableListOf<LocalDate>()
        var d = from
        while (d <= to) { out.add(d); d = addDays(d, 1) }
        return out
    }

    fun eachMonth(from: LocalDate, to: LocalDate): List<LocalDate> {
        val out = mutableListOf<LocalDate>()
        var cursor = "${from.take(7)}-01"
        while (cursor <= to) { out.add(cursor); cursor = addMonths(cursor, 1) }
        return out
    }

    fun startOfMonth(date: LocalDate): LocalDate = "${date.take(7)}-01"

    fun endOfMonth(date: LocalDate): LocalDate {
        val d = parseDate(date)
        return formatDate(d.withDayOfMonth(d.lengthOfMonth()))
    }
}
