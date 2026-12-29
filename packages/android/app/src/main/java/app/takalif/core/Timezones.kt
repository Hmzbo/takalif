package app.takalif.core

import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

object Timezones {
    private val ISO_DATE = Regex("""^\d{4}-\d{2}-\d{2}$""")

    fun todayInTimeZone(timeZone: String, now: java.time.Instant = java.time.Instant.now()): LocalDate {
        val zone = ZoneId.of(timeZone)
        return now.atZone(zone).toLocalDate().toString()
    }

    fun zonedTimeToUtc(date: LocalDate, time: String, timeZone: String): java.time.Instant {
        val zone = ZoneId.of(timeZone)
        val (hh, mm) = parseTime(time)
        val local = java.time.LocalDate.parse(date)
            .atTime(hh, mm)
            .atZone(zone)
        // Resolve DST ambiguity by iterating the offset once.
        var offset = local.offset
        var instant = local.toInstant()
        val refined = java.time.ZonedDateTime.ofInstant(instant, zone).offset
        if (refined != offset) {
            offset = refined
            instant = java.time.ZonedDateTime.of(java.time.LocalDate.parse(date), java.time.LocalTime.of(hh, mm), zone).toInstant()
        }
        return instant
    }

    fun parseTime(time: String): Pair<Int, Int> {
        val m = Regex("""^(\d{1,2}):(\d{2})$""").matchEntire(time)
            ?: throw IllegalArgumentException("Invalid time: $time")
        val hh = m.groupValues[1].toInt()
        val mm = m.groupValues[2].toInt()
        require(hh <= 23 && mm <= 59) { "Invalid time: $time" }
        return hh to mm
    }

    fun isValidTime(time: Any?): Boolean = time is String && runCatching { parseTime(time) }.isSuccess

    fun startOfDayInstant(date: LocalDate, timeZone: String): java.time.Instant =
        zonedTimeToUtc(date, "00:00", timeZone)

    /**
     * The ledger day that began at the most recent rollover boundary. Before
     * the rollover time it is yesterday's date; at the rollover it becomes
     * today. Used as a cache boundary: the set of closed days changes exactly
     * when this value changes.
     */
    fun rolloverDay(timeZone: String, dayRollover: String, now: java.time.Instant): LocalDate {
        val zone = ZoneId.of(timeZone)
        val local = now.atZone(zone)
        val (hh, mm) = parseTime(dayRollover)
        val date = local.toLocalDate()
        return if (local.toLocalTime().isBefore(java.time.LocalTime.of(hh, mm))) {
            date.minusDays(1).toString()
        } else {
            date.toString()
        }
    }
}
