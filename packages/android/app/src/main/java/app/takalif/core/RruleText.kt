package app.takalif.core

/**
 * Schedule presets and human-readable RRULE descriptions — Kotlin port of
 * `packages/web/src/rrulePresets.ts`. Pure and tested: a wrong RRULE string
 * silently creates a wrong schedule, so building it gets the same treatment
 * as domain code.
 */

enum class WeekdayKey(val code: String, val label: String) {
    MO("MO", "Mon"),
    TU("TU", "Tue"),
    WE("WE", "Wed"),
    TH("TH", "Thu"),
    FR("FR", "Fri"),
    SA("SA", "Sat"),
    SU("SU", "Sun"),
}

enum class PresetKind(val label: String, val hint: String) {
    DAILY("Every day", "Once per calendar day"),
    WEEKDAYS("Weekdays", "Monday to Friday"),
    WEEKLY("Weekly", "On chosen days of the week"),
    MONTHLY("Monthly", "On chosen days of the month"),
    CUSTOM("Custom", "Write the RRULE yourself"),
}

val WEEKDAYS_LIST: List<WeekdayKey> = listOf(
    WeekdayKey.MO, WeekdayKey.TU, WeekdayKey.WE,
    WeekdayKey.TH, WeekdayKey.FR, WeekdayKey.SA, WeekdayKey.SU,
)

/** Build a bare RRULE value (no `CALENDAR=`, no `EXDATE`) from a preset. */
fun buildRRule(
    kind: PresetKind,
    days: List<WeekdayKey> = emptyList(),
    monthDays: List<Int> = emptyList(),
    interval: Int = 1,
    custom: String = "",
): String {
    val n = maxOf(1, interval)
    return when (kind) {
        PresetKind.DAILY ->
            if (n == 1) "FREQ=DAILY" else "FREQ=DAILY;INTERVAL=$n"
        PresetKind.WEEKDAYS ->
            "FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR"
        PresetKind.WEEKLY -> {
            val chosen = (if (days.isEmpty()) listOf(WeekdayKey.MO) else days)
                .sortedBy { WEEKDAYS_LIST.indexOf(it) }
            val byday = "BYDAY=${chosen.joinToString(",") { it.code }}"
            if (n == 1) "FREQ=WEEKLY;$byday" else "FREQ=WEEKLY;INTERVAL=$n;$byday"
        }
        PresetKind.MONTHLY -> {
            val chosen = (if (monthDays.isEmpty()) listOf(1) else monthDays)
                .map { it.coerceIn(1, 31) }
                .distinct()
                .sorted()
            val bymonthday = "BYMONTHDAY=${chosen.joinToString(",")}"
            if (n == 1) "FREQ=MONTHLY;$bymonthday" else "FREQ=MONTHLY;INTERVAL=$n;$bymonthday"
        }
        PresetKind.CUSTOM -> custom.trim()
    }
}

/** One-line human description of an RRULE value, for lists and previews. */
fun describeRRule(rrule: String): String {
    val upper = rrule.uppercase()
    val interval = Regex("INTERVAL=(\\d+)").find(upper)?.groupValues?.get(1)
    val every = if (interval != null && interval != "1") "Every $interval " else "Every "

    if (upper.startsWith("FREQ=DAILY")) {
        if (interval == null || interval == "1") return "Every day"
        return "${every}days"
    }
    if (Regex("BYDAY=MO,TU,WE,TH,FR").containsMatchIn(upper)) return "Weekdays"
    val byday = Regex("BYDAY=([A-Z,]+)").find(upper)?.groupValues?.get(1)
    if (upper.startsWith("FREQ=WEEKLY") && byday != null) {
        val labels = byday.split(",").joinToString(", ") { code ->
            WEEKDAYS_LIST.firstOrNull { it.code == code }?.label ?: code
        }
        val unit = if (interval != null && interval != "1") "weeks" else "week"
        return "$every$unit · $labels"
    }
    val bymonthday = Regex("BYMONTHDAY=([-\\d,]+)").find(upper)?.groupValues?.get(1)
    if (upper.startsWith("FREQ=MONTHLY") && bymonthday != null) {
        val days = bymonthday.split(",").joinToString(", ") { ordinal(it.toIntOrNull() ?: 0) }
        val unit = if (interval != null && interval != "1") "months" else "month"
        return "$every$unit · $days"
    }
    return rrule
}

private fun ordinal(n: Int): String {
    val suffix = when {
        n % 100 in 11..13 -> "th"
        n % 10 == 1 -> "st"
        n % 10 == 2 -> "nd"
        n % 10 == 3 -> "rd"
        else -> "th"
    }
    return "$n$suffix"
}

/** Parse a comma-separated month-day field ("1, 15") into numbers. */
fun parseMonthDays(text: String): List<Int> =
    text.split(",")
        .mapNotNull { it.trim().toIntOrNull() }
        .filter { it in 1..31 }
        .distinct()
        .sorted()
