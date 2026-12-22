package app.takalif.core

/**
 * Schedule presets, the structured schedule-builder model and human-readable
 * RRULE descriptions. Pure and tested: a wrong RRULE string silently creates a
 * wrong schedule, so building and parsing it gets the same treatment as domain
 * code.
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

/** How a monthly schedule treats the 12 months of the year. */
enum class MonthMode { ALL, ONLY, EXCEPT }

/**
 * Structured form state for the recurrence builder. [custom] is only used
 * when [kind] is [PresetKind.CUSTOM].
 */
data class ScheduleSpec(
    val kind: PresetKind = PresetKind.DAILY,
    val days: Set<WeekdayKey> = emptySet(),
    val monthDays: Set<Int> = emptySet(),
    val monthMode: MonthMode = MonthMode.ALL,
    val selectedMonths: Set<Int> = emptySet(),
    val interval: Int = 1,
    val custom: String = "",
) {
    /** Positive BYMONTH list to emit; empty means every month. */
    fun effectiveMonths(): List<Int> {
        val chosen = selectedMonths.filter { it in 1..12 }.toSet()
        return when (monthMode) {
            MonthMode.ALL -> emptyList()
            MonthMode.ONLY -> chosen.sorted()
            MonthMode.EXCEPT -> (1..12).filter { it !in chosen }
        }
    }
}

/** Build a bare RRULE value (no `CALENDAR=`, no `EXDATE`) from a preset. */
fun buildRRule(
    kind: PresetKind,
    days: List<WeekdayKey> = emptyList(),
    monthDays: List<Int> = emptyList(),
    interval: Int = 1,
    custom: String = "",
    months: List<Int> = emptyList(),
): String {
    if (kind == PresetKind.CUSTOM) return custom.trim()
    val n = maxOf(1, interval)
    val monthList = months.filter { it in 1..12 }.distinct().sorted()
    val monthPart = if (monthList.isNotEmpty() && monthList.size < 12) {
        ";BYMONTH=${monthList.joinToString(",")}"
    } else {
        ""
    }
    return when (kind) {
        PresetKind.DAILY ->
            (if (n == 1) "FREQ=DAILY" else "FREQ=DAILY;INTERVAL=$n") + monthPart
        PresetKind.WEEKDAYS ->
            "FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR" + monthPart
        PresetKind.WEEKLY -> {
            val chosen = (if (days.isEmpty()) listOf(WeekdayKey.MO) else days)
                .sortedBy { WEEKDAYS_LIST.indexOf(it) }
            val byday = "BYDAY=${chosen.joinToString(",") { it.code }}"
            (if (n == 1) "FREQ=WEEKLY;$byday" else "FREQ=WEEKLY;INTERVAL=$n;$byday") + monthPart
        }
        PresetKind.MONTHLY -> {
            val chosen = (if (monthDays.isEmpty()) listOf(1) else monthDays)
                .map { it.coerceIn(1, 31) }
                .distinct()
                .sorted()
            val bymonthday = "BYMONTHDAY=${chosen.joinToString(",")}"
            (if (n == 1) "FREQ=MONTHLY;$bymonthday" else "FREQ=MONTHLY;INTERVAL=$n;$bymonthday") + monthPart
        }
        PresetKind.CUSTOM -> custom.trim()
    }
}

/** Build the RRULE for a structured spec. */
fun buildRRule(spec: ScheduleSpec): String = buildRRule(
    kind = spec.kind,
    days = spec.days.toList(),
    monthDays = spec.monthDays.toList(),
    interval = spec.interval,
    custom = spec.custom,
    months = if (spec.kind == PresetKind.MONTHLY) spec.effectiveMonths() else emptyList(),
)

/** A user-facing reason the spec cannot be saved yet, or null when complete. */
fun scheduleIssue(spec: ScheduleSpec): String? = when (spec.kind) {
    PresetKind.DAILY, PresetKind.WEEKDAYS -> null
    PresetKind.WEEKLY -> if (spec.days.isEmpty()) "Pick at least one weekday." else null
    PresetKind.MONTHLY -> when {
        spec.monthDays.isEmpty() -> "Pick at least one day of the month."
        spec.monthDays.any { it !in 1..31 } -> "Days of the month must be between 1 and 31."
        spec.monthMode == MonthMode.ONLY && spec.selectedMonths.none { it in 1..12 } ->
            "Pick at least one month."
        spec.monthMode == MonthMode.EXCEPT && spec.selectedMonths.none { it in 1..12 } ->
            "Pick at least one month to skip."
        spec.monthMode == MonthMode.EXCEPT && spec.selectedMonths.count { it in 1..12 } >= 12 ->
            "Keep at least one month."
        else -> null
    }
    PresetKind.CUSTOM -> if (spec.custom.isBlank()) "A schedule is required." else null
}

/**
 * Parse the subset of RRULEs the simple builder can round-trip. Returns null
 * for custom/advanced rules (COUNT, UNTIL, BYSETPOS, ordinals, negative days,
 * etc.), which stay on the raw RRULE editor instead of being silently changed.
 */
fun parseScheduleSpec(rrule: String): ScheduleSpec? {
    val raw = rrule.trim()
    if (raw.isEmpty()) return null
    val parts = LinkedHashMap<String, String>()
    for (part in raw.split(";")) {
        if (part.isBlank()) continue
        val eq = part.indexOf('=')
        if (eq <= 0) return null
        val key = part.substring(0, eq).trim().uppercase()
        val value = part.substring(eq + 1).trim()
        if (key in parts) return null
        parts[key] = value
    }
    val allowed = setOf("FREQ", "INTERVAL", "BYDAY", "BYMONTHDAY", "BYMONTH")
    if (parts.keys.any { it !in allowed }) return null

    val freq = parts["FREQ"]?.uppercase() ?: return null
    val interval = parts["INTERVAL"]?.let { value ->
        value.toIntOrNull()?.takeIf { it >= 1 } ?: return null
    } ?: 1
    val byMonth = parts["BYMONTH"]?.let { value ->
        val list = value.split(",").map { token ->
            token.trim().toIntOrNull()?.takeIf { it in 1..12 } ?: return null
        }
        if (list.isEmpty() || list.distinct().size != list.size) return null
        list.toSet()
    }
    val byDay = parts["BYDAY"]?.let { value ->
        val tokens = value.split(",").map { token ->
            val code = token.trim().uppercase()
            WEEKDAYS_LIST.firstOrNull { it.code == code } ?: return null
        }
        if (tokens.isEmpty() || tokens.distinct().size != tokens.size) return null
        tokens.toSet()
    }
    val byMonthDay = parts["BYMONTHDAY"]?.let { value ->
        val tokens = value.split(",").map { token ->
            token.trim().toIntOrNull()?.takeIf { it in 1..31 } ?: return null
        }
        if (tokens.isEmpty() || tokens.distinct().size != tokens.size) return null
        tokens.toSet()
    }

    return when (freq) {
        "DAILY" -> {
            if (byDay != null || byMonthDay != null || byMonth != null) return null
            ScheduleSpec(kind = PresetKind.DAILY, interval = interval)
        }
        "WEEKLY" -> {
            if (byMonth != null || byMonthDay != null || byDay == null) return null
            val weekdays = setOf(
                WeekdayKey.MO, WeekdayKey.TU, WeekdayKey.WE, WeekdayKey.TH, WeekdayKey.FR,
            )
            if (interval == 1 && byDay == weekdays) {
                ScheduleSpec(kind = PresetKind.WEEKDAYS)
            } else {
                ScheduleSpec(kind = PresetKind.WEEKLY, days = byDay, interval = interval)
            }
        }
        "MONTHLY" -> {
            if (byDay != null || byMonthDay == null) return null
            val allMonths = (1..12).toSet()
            val mode: MonthMode
            val selected: Set<Int>
            when {
                byMonth == null || byMonth == allMonths -> {
                    mode = MonthMode.ALL
                    selected = emptySet()
                }
                byMonth.size <= 6 -> {
                    mode = MonthMode.ONLY
                    selected = byMonth
                }
                else -> {
                    mode = MonthMode.EXCEPT
                    selected = allMonths - byMonth
                }
            }
            ScheduleSpec(
                kind = PresetKind.MONTHLY,
                monthDays = byMonthDay,
                monthMode = mode,
                selectedMonths = selected,
                interval = interval,
            )
        }
        else -> null
    }
}

/** One-line human description of an RRULE value, for lists and previews. */
fun describeRRule(rrule: String, calendar: CalendarKind = CalendarKind.GREGORIAN): String {
    val upper = rrule.uppercase()
    val interval = Regex("INTERVAL=(\\d+)").find(upper)?.groupValues?.get(1)
    val every = if (interval != null && interval != "1") "Every $interval " else "Every "
    val byMonth = Regex("BYMONTH=([\\d,]+)").find(upper)?.groupValues?.get(1)
        ?.split(",")
        ?.mapNotNull { it.toIntOrNull() }
    val monthNote = describeMonthFilter(byMonth, calendar).let { if (it.isEmpty()) "" else " · $it" }

    if (upper.startsWith("FREQ=DAILY")) {
        if (interval == null || interval == "1") return "Every day$monthNote"
        return "${every}days$monthNote"
    }
    val byday = Regex("BYDAY=([A-Z,]+)").find(upper)?.groupValues?.get(1)
    if (
        upper.startsWith("FREQ=WEEKLY") &&
        byday == "MO,TU,WE,TH,FR" &&
        (interval == null || interval == "1")
    ) return "Weekdays$monthNote"
    if (upper.startsWith("FREQ=WEEKLY") && byday != null) {
        val labels = byday.split(",").joinToString(", ") { code ->
            WEEKDAYS_LIST.firstOrNull { it.code == code }?.label ?: code
        }
        val unit = if (interval != null && interval != "1") "weeks" else "week"
        return "$every$unit · $labels$monthNote"
    }
    val bymonthday = Regex("BYMONTHDAY=([-\\d,]+)").find(upper)?.groupValues?.get(1)
    if (upper.startsWith("FREQ=MONTHLY") && bymonthday != null) {
        val days = bymonthday.split(",").joinToString(", ") { ordinal(it.toIntOrNull() ?: 0) }
        val unit = if (interval != null && interval != "1") "months" else "month"
        return "$every$unit · $days$monthNote"
    }
    return rrule
}

private fun describeMonthFilter(months: List<Int>?, calendar: CalendarKind): String {
    val chosen = months?.filter { it in 1..12 }?.distinct()?.sorted().orEmpty()
    if (chosen.isEmpty() || chosen.size >= 12) return ""
    return if (chosen.size <= 6) {
        "only in ${chosen.joinToString(", ") { calendarMonthName(it, calendar) }}"
    } else {
        val excluded = (1..12).filter { it !in chosen }
        "except ${excluded.joinToString(", ") { calendarMonthName(it, calendar) }}"
    }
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
