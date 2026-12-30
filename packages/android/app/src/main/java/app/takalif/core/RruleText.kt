package app.takalif.core

import java.util.Locale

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

private val WEEKDAY_FULL_NAMES: Map<WeekdayKey, String> = mapOf(
    WeekdayKey.MO to "Monday",
    WeekdayKey.TU to "Tuesday",
    WeekdayKey.WE to "Wednesday",
    WeekdayKey.TH to "Thursday",
    WeekdayKey.FR to "Friday",
    WeekdayKey.SA to "Saturday",
    WeekdayKey.SU to "Sunday",
)

/** How a monthly schedule treats the 12 months of the year. */
enum class MonthMode { ALL, ONLY, EXCEPT }

/** Which day-of-month anchor a monthly schedule uses. */
enum class MonthlyDayMode(val label: String) {
    DAYS("Days of month"),
    NTH_WEEKDAY("Nth weekday"),
    LAST_DAY("Last day"),
}

/** When a recurrence stops. */
enum class EndMode(val label: String) {
    NEVER("Never"),
    ON_DATE("On date"),
    AFTER_COUNT("After N times"),
}

/** Ordinals the monthly "nth weekday" picker supports, in display order. */
val NTH_ORDINALS: List<Int> = listOf(1, 2, 3, 4, -1)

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
    val monthlyDayMode: MonthlyDayMode = MonthlyDayMode.DAYS,
    val nthWeekday: WeekdayKey? = null,
    val nthOrdinal: Int = 1,
    val endMode: EndMode = EndMode.NEVER,
    val endDate: LocalDate = "",
    val endCount: Int = 0,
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
    val monthPart = monthPart(months)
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

private fun monthPart(months: List<Int>): String {
    val monthList = months.filter { it in 1..12 }.distinct().sorted()
    return if (monthList.isNotEmpty() && monthList.size < 12) {
        ";BYMONTH=${monthList.joinToString(",")}"
    } else {
        ""
    }
}

/** Build the RRULE for a structured spec. */
fun buildRRule(spec: ScheduleSpec): String {
    if (spec.kind == PresetKind.CUSTOM) return spec.custom.trim()
    val n = maxOf(1, spec.interval)
    val months = if (spec.kind == PresetKind.MONTHLY) spec.effectiveMonths() else emptyList()
    val base = when (spec.kind) {
        PresetKind.MONTHLY -> when (spec.monthlyDayMode) {
            MonthlyDayMode.DAYS -> buildRRule(
                kind = PresetKind.MONTHLY,
                monthDays = spec.monthDays.toList(),
                interval = n,
                months = months,
            )
            MonthlyDayMode.LAST_DAY -> {
                val core = if (n == 1) {
                    "FREQ=MONTHLY;BYMONTHDAY=-1"
                } else {
                    "FREQ=MONTHLY;INTERVAL=$n;BYMONTHDAY=-1"
                }
                core + monthPart(months)
            }
            MonthlyDayMode.NTH_WEEKDAY -> {
                val day = spec.nthWeekday ?: WeekdayKey.MO
                val ordinal = spec.nthOrdinal.takeIf { it == -1 || it in 1..4 } ?: 1
                val core = if (n == 1) {
                    "FREQ=MONTHLY;BYDAY=${day.code};BYSETPOS=$ordinal"
                } else {
                    "FREQ=MONTHLY;INTERVAL=$n;BYDAY=${day.code};BYSETPOS=$ordinal"
                }
                core + monthPart(months)
            }
        }
        else -> buildRRule(
            kind = spec.kind,
            days = spec.days.toList(),
            monthDays = spec.monthDays.toList(),
            interval = n,
            months = months,
        )
    }
    return base + endPart(spec)
}

private fun endPart(spec: ScheduleSpec): String = when (spec.endMode) {
    EndMode.NEVER -> ""
    EndMode.ON_DATE ->
        if (Dates.isValidDate(spec.endDate)) ";UNTIL=${spec.endDate.replace("-", "")}" else ""
    EndMode.AFTER_COUNT ->
        if (spec.endCount >= 1) ";COUNT=${spec.endCount}" else ""
}

/** A user-facing reason the spec cannot be saved yet, or null when complete. */
fun scheduleIssue(
    spec: ScheduleSpec,
    dtstart: LocalDate? = null,
    locale: Locale = Locale.ENGLISH,
): String? {
    val ar = locale.language == "ar"
    fun message(english: String, arabic: String): String = if (ar) arabic else english
    when (spec.kind) {
        PresetKind.DAILY, PresetKind.WEEKDAYS -> Unit
        PresetKind.WEEKLY -> if (spec.days.isEmpty()) {
            return message("Pick at least one weekday.", "اختر يوماً واحداً على الأقل من أيام الأسبوع.")
        }
        PresetKind.MONTHLY -> when (spec.monthlyDayMode) {
            MonthlyDayMode.DAYS -> when {
                spec.monthDays.isEmpty() -> return message(
                    "Pick at least one day of the month.",
                    "اختر يوماً واحداً على الأقل من أيام الشهر.",
                )
                spec.monthDays.any { it !in 1..31 } -> return message(
                    "Days of the month must be between 1 and 31.",
                    "يجب أن تكون أيام الشهر بين 1 و31.",
                )
            }
            MonthlyDayMode.NTH_WEEKDAY -> when {
                spec.nthWeekday == null -> return message("Pick a weekday.", "اختر يوماً من أيام الأسبوع.")
                spec.nthOrdinal !in NTH_ORDINALS -> return message(
                    "Pick which weekday occurrence.",
                    "اختر ترتيب اليوم في الشهر.",
                )
            }
            MonthlyDayMode.LAST_DAY -> Unit
        }
        PresetKind.CUSTOM -> return if (spec.custom.isBlank()) {
            message("A schedule is required.", "الجدول مطلوب.")
        } else {
            null
        }
    }
    if (spec.kind == PresetKind.MONTHLY) {
        when {
            spec.monthMode == MonthMode.ONLY && spec.selectedMonths.none { it in 1..12 } ->
                return message("Pick at least one month.", "اختر شهراً واحداً على الأقل.")
            spec.monthMode == MonthMode.EXCEPT && spec.selectedMonths.none { it in 1..12 } ->
                return message(
                    "Pick at least one month to skip.",
                    "اختر شهراً واحداً على الأقل لتخطيه.",
                )
            spec.monthMode == MonthMode.EXCEPT && spec.selectedMonths.count { it in 1..12 } >= 12 ->
                return message("Keep at least one month.", "أبقِ شهراً واحداً على الأقل.")
        }
    }
    return when (spec.endMode) {
        EndMode.NEVER -> null
        EndMode.ON_DATE -> when {
            !Dates.isValidDate(spec.endDate) -> message("Pick an end date.", "اختر تاريخ الانتهاء.")
            dtstart != null && Dates.isValidDate(dtstart) && spec.endDate < dtstart ->
                message(
                    "End date must not be before the start date.",
                    "يجب ألا يسبق تاريخ الانتهاء تاريخ البدء.",
                )
            else -> null
        }
        EndMode.AFTER_COUNT -> if (spec.endCount < 1) {
            message(
                "Enter how many times it should repeat.",
                "أدخل عدد مرات التكرار.",
            )
        } else {
            null
        }
    }
}

/**
 * Parse the subset of RRULEs the simple builder can round-trip. Returns null
 * for custom/advanced rules (BYWEEKNO, BYYEARDAY, multi-weekday BYSETPOS,
 * EXDATE, etc.), which stay on the raw RRULE editor instead of being silently
 * changed.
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
    val allowed = setOf("FREQ", "INTERVAL", "BYDAY", "BYMONTHDAY", "BYMONTH", "BYSETPOS", "COUNT", "UNTIL")
    if (parts.keys.any { it !in allowed }) return null

    val freq = parts["FREQ"]?.uppercase() ?: return null
    val interval = parts["INTERVAL"]?.let { value ->
        value.toIntOrNull()?.takeIf { it >= 1 } ?: return null
    } ?: 1
    val count = parts["COUNT"]?.let { value ->
        value.toIntOrNull()?.takeIf { it >= 1 } ?: return null
    }
    val until = parts["UNTIL"]?.let { value -> parseUntilDate(value) ?: return null }
    if (count != null && until != null) return null
    val endMode = when {
        count != null -> EndMode.AFTER_COUNT
        until != null -> EndMode.ON_DATE
        else -> EndMode.NEVER
    }
    val byMonth = parts["BYMONTH"]?.let { value ->
        val list = value.split(",").map { token ->
            token.trim().toIntOrNull()?.takeIf { it in 1..12 } ?: return null
        }
        if (list.isEmpty() || list.distinct().size != list.size) return null
        list.toSet()
    }
    val byDay = parts["BYDAY"]?.let { value ->
        val tokens = value.split(",").map { token ->
            parseWeekdayToken(token) ?: return null
        }
        if (tokens.isEmpty() || tokens.map { it.first }.distinct().size != tokens.size) return null
        tokens
    }
    val bySetPos = parts["BYSETPOS"]?.let { value ->
        val values = value.split(",").map { token ->
            token.trim().toIntOrNull()?.takeIf { it in -366..366 && it != 0 } ?: return null
        }
        if (values.size != 1) return null
        values.single()
    }
    val byMonthDay = parts["BYMONTHDAY"]?.let { value ->
        val tokens = value.split(",").map { token ->
            token.trim().toIntOrNull()?.takeIf { it in -31..31 && it != 0 } ?: return null
        }
        val distinct = tokens.distinct()
        if (tokens.size != distinct.size) return null
        if (distinct.any { it < 0 } && distinct != listOf(-1)) return null
        distinct.toSet()
    }

    return when (freq) {
        "DAILY" -> {
            if (byDay != null || byMonthDay != null || byMonth != null || bySetPos != null) return null
            ScheduleSpec(
                kind = PresetKind.DAILY,
                interval = interval,
                endMode = endMode,
                endDate = until.orEmpty(),
                endCount = count ?: 0,
            )
        }
        "WEEKLY" -> {
            if (byMonth != null || byMonthDay != null || bySetPos != null || byDay == null) return null
            if (byDay.any { it.second != null }) return null
            val days = byDay.map { it.first }.toSet()
            val weekdays = setOf(
                WeekdayKey.MO, WeekdayKey.TU, WeekdayKey.WE, WeekdayKey.TH, WeekdayKey.FR,
            )
            if (interval == 1 && days == weekdays) {
                ScheduleSpec(
                    kind = PresetKind.WEEKDAYS,
                    endMode = endMode,
                    endDate = until.orEmpty(),
                    endCount = count ?: 0,
                )
            } else {
                ScheduleSpec(
                    kind = PresetKind.WEEKLY,
                    days = days,
                    interval = interval,
                    endMode = endMode,
                    endDate = until.orEmpty(),
                    endCount = count ?: 0,
                )
            }
        }
        "MONTHLY" -> {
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

            val dayMode: MonthlyDayMode
            val monthDays: Set<Int>
            val nthWeekday: WeekdayKey?
            val nthOrdinal: Int
            when {
                byDay != null -> {
                    if (byMonthDay != null || byDay.size != 1) return null
                    val (weekday, tokenOrdinal) = byDay.single()
                    val ordinal = when {
                        bySetPos != null -> {
                            if (tokenOrdinal != null) return null
                            bySetPos
                        }
                        tokenOrdinal != null -> tokenOrdinal
                        else -> return null
                    }
                    if (ordinal !in NTH_ORDINALS) return null
                    dayMode = MonthlyDayMode.NTH_WEEKDAY
                    monthDays = emptySet()
                    nthWeekday = weekday
                    nthOrdinal = ordinal
                }
                bySetPos != null -> return null
                byMonthDay == setOf(-1) -> {
                    dayMode = MonthlyDayMode.LAST_DAY
                    monthDays = emptySet()
                    nthWeekday = null
                    nthOrdinal = 1
                }
                byMonthDay != null && byMonthDay.all { it in 1..31 } -> {
                    dayMode = MonthlyDayMode.DAYS
                    monthDays = byMonthDay
                    nthWeekday = null
                    nthOrdinal = 1
                }
                else -> return null
            }
            ScheduleSpec(
                kind = PresetKind.MONTHLY,
                monthDays = monthDays,
                monthMode = mode,
                selectedMonths = selected,
                interval = interval,
                monthlyDayMode = dayMode,
                nthWeekday = nthWeekday,
                nthOrdinal = nthOrdinal,
                endMode = endMode,
                endDate = until.orEmpty(),
                endCount = count ?: 0,
            )
        }
        else -> null
    }
}

private fun parseWeekdayToken(token: String): Pair<WeekdayKey, Int?>? {
    val match = Regex("""^([+-]?\d+)?(MO|TU|WE|TH|FR|SA|SU)$""", RegexOption.IGNORE_CASE)
        .matchEntire(token.trim()) ?: return null
    val rawOrdinal = match.groupValues[1]
    val ordinal = if (rawOrdinal.isEmpty()) null else (rawOrdinal.toIntOrNull() ?: return null)
    val code = match.groupValues[2].uppercase()
    val weekday = WEEKDAYS_LIST.firstOrNull { it.code == code } ?: return null
    return weekday to ordinal
}

private fun parseUntilDate(value: String): LocalDate? {
    val head = if (value.length >= 8) value.substring(0, 8) else value
    val digits = head.filter { it.isDigit() }
    if (digits.length != 8) return null
    val date = "${digits.substring(0, 4)}-${digits.substring(4, 6)}-${digits.substring(6, 8)}"
    return date.takeIf { Dates.isValidDate(it) }
}

/** One-line human description of an RRULE value, for lists and previews. */
fun describeRRule(
    rrule: String,
    calendar: CalendarKind = CalendarKind.GREGORIAN,
    locale: Locale = Locale.ENGLISH,
): String {
    val ar = locale.language == "ar"
    val upper = rrule.uppercase()
    val interval = Regex("INTERVAL=(\\d+)").find(upper)?.groupValues?.get(1)
    val n = interval?.toIntOrNull() ?: 1
    val every = if (ar) {
        if (n > 1) "كل $n " else "كل "
    } else {
        if (interval != null && interval != "1") "Every $interval " else "Every "
    }
    val byMonth = Regex("BYMONTH=([\\d,]+)").find(upper)?.groupValues?.get(1)
        ?.split(",")
        ?.mapNotNull { it.toIntOrNull() }
    val monthNote = describeMonthFilter(byMonth, calendar, locale)
    val endNote = describeEnd(upper, locale)
    val suffix = (if (monthNote.isEmpty()) "" else " · $monthNote") + endNote

    if (upper.startsWith("FREQ=DAILY")) {
        if (ar) {
            val base = if (n <= 1) "كل يوم" else "كل $n أيام"
            return base + suffix
        }
        if (interval == null || interval == "1") return "Every day$suffix"
        return "${every}days$suffix"
    }
    val bydayRaw = Regex("BYDAY=([A-Z0-9,+-]+)").find(upper)?.groupValues?.get(1)
    if (
        upper.startsWith("FREQ=WEEKLY") &&
        bydayRaw == "MO,TU,WE,TH,FR" &&
        (interval == null || interval == "1")
    ) return (if (ar) "أيام العمل" else "Weekdays") + suffix
    if (upper.startsWith("FREQ=WEEKLY") && bydayRaw != null) {
        val labels = bydayRaw.split(",").joinToString(if (ar) "، " else ", ") { code ->
            weekdayName(code, ar)
        }
        if (ar) {
            val unit = if (n > 1) "أسابيع" else "أسبوع"
            return "$every$unit · $labels$suffix"
        }
        val unit = if (interval != null && interval != "1") "weeks" else "week"
        return "$every$unit · $labels$suffix"
    }
    if (upper.startsWith("FREQ=MONTHLY")) {
        val bymonthday = Regex("BYMONTHDAY=([-\\d,]+)").find(upper)?.groupValues?.get(1)
        if (bymonthday != null) {
            val tokens = bymonthday.split(",")
            val days = if (tokens == listOf("-1")) {
                if (ar) "آخر يوم" else "last day"
            } else if (ar) {
                tokens.joinToString("، ") { it }
            } else {
                tokens.joinToString(", ") { ordinal(it.toIntOrNull() ?: 0) }
            }
            if (ar) {
                val unit = if (n > 1) "أشهر" else "شهر"
                return "$every$unit · $days$suffix"
            }
            val unit = if (interval != null && interval != "1") "months" else "month"
            return "$every$unit · $days$suffix"
        }
        val bySetPos = Regex("BYSETPOS=([+-]?\\d+)").find(upper)?.groupValues?.get(1)?.toIntOrNull()
        val tokens = bydayRaw?.split(",").orEmpty()
        if (tokens.size == 1) {
            val token = tokens.single()
            val match = Regex("""^([+-]?\d+)?(MO|TU|WE|TH|FR|SA|SU)$""").matchEntire(token)
            if (match != null) {
                val ordinal = when {
                    bySetPos != null -> bySetPos
                    match.groupValues[1].isNotEmpty() -> match.groupValues[1].toIntOrNull()
                    else -> null
                }
                if (ordinal != null) {
                    val code = match.groupValues[2]
                    if (ar) {
                        val dayName = weekdayName(code, true, full = true)
                        val unit = if (n > 1) "أشهر" else "شهر"
                        return "$every$unit · $dayName ${ordinalWord(ordinal, true)}$suffix"
                    }
                    val dayName = weekdayName(code, false, full = true)
                    val unit = if (interval != null && interval != "1") "months" else "month"
                    return "$every$unit · ${ordinalWord(ordinal, false)} $dayName$suffix"
                }
            }
        }
    }
    return rrule
}

private fun weekdayName(code: String, arabic: Boolean, full: Boolean = false): String {
    val weekday = WEEKDAYS_LIST.firstOrNull { it.code == code }
    val english = if (full) {
        weekday?.let { WEEKDAY_FULL_NAMES[it] } ?: code
    } else {
        weekday?.label ?: code
    }
    if (!arabic) return english
    return when (code) {
        "MO" -> "الاثنين"
        "TU" -> "الثلاثاء"
        "WE" -> "الأربعاء"
        "TH" -> "الخميس"
        "FR" -> "الجمعة"
        "SA" -> "السبت"
        "SU" -> "الأحد"
        else -> code
    }
}

private fun describeEnd(upper: String, locale: Locale): String {
    val ar = locale.language == "ar"
    val count = Regex("(?:^|;)COUNT=(\\d+)").find(upper)?.groupValues?.get(1)?.toIntOrNull()
    if (count != null) {
        if (ar) {
            return when (count) {
                1 -> " · مرة واحدة"
                2 -> " · مرتين"
                else -> " · $count مرات"
            }
        }
        return if (count == 1) " · once" else " · $count times"
    }
    val until = Regex("(?:^|;)UNTIL=([0-9TZ]+)").find(upper)?.groupValues?.get(1)
    val date = until?.let { parseUntilDate(it) }
    if (date != null) {
        val parsed = Dates.parseDate(date)
        val month = calendarMonthName(parsed.monthValue, CalendarKind.GREGORIAN, locale)
        return if (ar) {
            " · حتى ${parsed.dayOfMonth} $month ${parsed.year}"
        } else {
            " · until ${parsed.dayOfMonth} $month ${parsed.year}"
        }
    }
    return ""
}

private fun ordinalWord(ordinal: Int, arabic: Boolean = false): String {
    if (arabic) {
        return when (ordinal) {
            -1 -> "الأخير"
            1 -> "الأول"
            2 -> "الثاني"
            3 -> "الثالث"
            4 -> "الرابع"
            5 -> "الخامس"
            else -> if (ordinal < 0) "الأخير" else "$ordinal"
        }
    }
    return when (ordinal) {
        -1 -> "last"
        1 -> "first"
        2 -> "second"
        3 -> "third"
        4 -> "fourth"
        5 -> "fifth"
        else -> if (ordinal < 0) "last" else "${ordinal}th"
    }
}

private fun describeMonthFilter(
    months: List<Int>?,
    calendar: CalendarKind,
    locale: Locale,
): String {
    val ar = locale.language == "ar"
    val chosen = months?.filter { it in 1..12 }?.distinct()?.sorted().orEmpty()
    if (chosen.isEmpty() || chosen.size >= 12) return ""
    val names = { list: List<Int> ->
        list.joinToString(if (ar) "، " else ", ") { calendarMonthName(it, calendar, locale) }
    }
    return if (chosen.size <= 6) {
        if (ar) "فقط في ${names(chosen)}" else "only in ${names(chosen)}"
    } else {
        val excluded = (1..12).filter { it !in chosen }
        if (ar) "ما عدا ${names(excluded)}" else "except ${names(excluded)}"
    }
}

private fun ordinal(n: Int): String {
    if (n == -1) return "last day"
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

/**
 * The next few dates a rule will produce on or after [from], for the schedule
 * builder's live preview. Uses the single RRULE expander; invalid rules simply
 * preview as empty. Bounded by [horizonYears] so sparse rules (29 February,
 * every 5 years) still find their next date without unbounded work.
 */
fun upcomingOccurrences(
    rrule: String,
    dtstart: LocalDate,
    calendar: CalendarKind = CalendarKind.GREGORIAN,
    from: LocalDate,
    limit: Int = 3,
    horizonYears: Long = 12,
): List<LocalDate> {
    if (limit <= 0 || rrule.isBlank()) return emptyList()
    if (!Dates.isValidDate(dtstart) || !Dates.isValidDate(from)) return emptyList()
    val startDate = Dates.parseDate(dtstart)
    val fromDate = Dates.parseDate(from)
    val searchFrom = if (fromDate.isBefore(startDate)) startDate else fromDate
    val horizon = Dates.formatDate(searchFrom.plusYears(horizonYears.coerceAtLeast(1)))
    return try {
        expandRRule(rrule, dtstart, Dates.formatDate(searchFrom), horizon, calendar)
            .filter { it >= Dates.formatDate(fromDate) }
            .take(limit)
    } catch (e: InvalidRRuleError) {
        emptyList()
    }
}
