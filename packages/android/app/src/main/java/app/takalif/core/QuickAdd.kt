package app.takalif.core

import java.util.Locale

/** A title plus a schedule spec inferred from a short natural-language phrase. */
data class QuickAddResult(
    val title: String,
    val spec: ScheduleSpec,
)

private const val EN_WEEKDAYS =
    "monday|tuesday|wednesday|thursday|friday|saturday|sunday|mon|tue|wed|thu|fri|sat|sun"
private const val AR_WEEKDAYS =
    "الاثنين|الإثنين|اثنين|إثنين|الثلاثاء|ثلاثاء|الأربعاء|الاربعاء|أربعاء|اربعاء|" +
        "الخميس|خميس|الجمعة|جمعة|السبت|سبت|الأحد|الاحد|أحد|احد"
private const val ORDINAL_WORDS =
    "first|second|third|fourth|last|1st|2nd|3rd|4th|الأول|الاول|أول|اول|" +
        "الثاني|ثاني|الثالث|ثالث|الرابع|رابع|الأخير|الاخير|أخير|اخير"
private const val MONTH_CONTEXT =
    """\b(?:every|each)\s+month\b|\bmonthly\b|كل\s+شهر|شهرياً|شهريا"""

/**
 * Parse a short quick-add phrase such as "Gym Mon Wed Fri", "Rent on the 1st
 * of every month" or "Team sync every 2nd Tuesday" (English or Arabic) into a
 * title and a [ScheduleSpec]. Returns null when no schedule phrase is found.
 */
fun parseQuickAdd(raw: String): QuickAddResult? {
    val input = raw.trim().replace(Regex("""\s+"""), " ")
    if (input.isEmpty()) return null
    val removed = mutableListOf<IntRange>()
    fun remove(range: IntRange) {
        if (!range.isEmpty()) removed.add(range)
    }

    var spec: ScheduleSpec? = null

    fun regex(pattern: String) = Regex(pattern, RegexOption.IGNORE_CASE)
    fun firstMatch(pattern: String): MatchResult? = regex(pattern).find(input)

    // 1. Last day of the month.
    if (spec == null) {
        firstMatch(
            """(?:\b(?:on\s+)?(?:the\s+)?last\s+day\s+of\s+(?:every|each|the)\s+month\b)|\b(?:last\s+day\s+monthly\b)|(?:آخر\s+يوم\s+(?:من\s+)?(?:كل\s+|ال)?شهر|اخر\s+يوم\s+(?:من\s+)?(?:كل\s+|ال)?شهر)""",
        )?.let { match ->
            spec = ScheduleSpec(kind = PresetKind.MONTHLY, monthlyDayMode = MonthlyDayMode.LAST_DAY)
            remove(match.range)
        }
    }

    // 2. Nth weekday of the month, e.g. "second Tuesday", "last Friday",
    //    "every 2nd Tuesday", "كل ثاني ثلاثاء".
    if (spec == null) {
        firstMatch(
            """(?:\b(?:every\s+|on\s+)?(?:the\s+)?($ORDINAL_WORDS)\s+($EN_WEEKDAYS)\b(?:\s+(?:of\s+)?(?:every|each|the)\s+month|\s+monthly)?)|(?:(?:كل\s+|في\s+)?($ORDINAL_WORDS)\s+($AR_WEEKDAYS)(?:\s+من\s+كل\s+شهر)?)""",
        )?.let { match ->
            val ordinalToken = match.groupValues[1].ifEmpty { match.groupValues[3] }
            val dayToken = match.groupValues[2].ifEmpty { match.groupValues[4] }
            val ordinal = parseOrdinal(ordinalToken)
            val day = parseWeekday(dayToken)
            if (ordinal != null && day != null) {
                spec = ScheduleSpec(
                    kind = PresetKind.MONTHLY,
                    monthlyDayMode = MonthlyDayMode.NTH_WEEKDAY,
                    nthWeekday = day,
                    nthOrdinal = ordinal,
                )
                remove(match.range)
            }
        }
    }

    // 3. Explicit days of the month with a month context.
    if (spec == null) {
        val monthMatch = firstMatch(MONTH_CONTEXT)
        if (monthMatch != null) {
            val dayPattern = regex("""(?:on\s+(?:the\s+)?|day\s+|the\s+|يوم\s+)?(\d{1,2})(st|nd|rd|th)?\b""")
            val dayMatches = dayPattern.findAll(input).mapNotNull { match ->
                val prefix = match.value.substringBefore(match.groupValues[1])
                val suffix = match.groupValues[2]
                if (prefix.isBlank() && suffix.isBlank()) return@mapNotNull null
                val day = match.groupValues[1].toIntOrNull()?.takeIf { it in 1..31 }
                    ?: return@mapNotNull null
                match.range to day
            }.toList()
            if (dayMatches.isNotEmpty()) {
                spec = ScheduleSpec(
                    kind = PresetKind.MONTHLY,
                    monthDays = dayMatches.map { it.second }.toSet(),
                )
                remove(monthMatch.range)
                dayMatches.forEach { remove(it.first) }
            }
        }
    }

    // 4. Weekdays shortcut.
    if (spec == null) {
        firstMatch(
            """\b(?:every\s+)?weekdays?\b|\b(?:mon(?:day)?\s*(?:-|to|through)\s*fri(?:day)?)\b|(?:أيام\s+العمل|ايام\s+العمل|أيام\s+الأسبوع|ايام\s+الاسبوع)""",
        )?.let { match ->
            spec = ScheduleSpec(kind = PresetKind.WEEKDAYS)
            remove(match.range)
        }
    }

    // 5. Weekly on named weekdays (with optional "every N weeks").
    if (spec == null) {
        val weekdayPattern = regex("""\b(?:$EN_WEEKDAYS)\b|(?:$AR_WEEKDAYS)""")
        val dayMatches = weekdayPattern.findAll(input).toList()
        if (dayMatches.isNotEmpty()) {
            val intervalMatch = firstMatch("""\bevery\s+(\d+)\s+weeks?\b|كل\s+(\d+)\s+(?:أسابيع|اسابيع|أسبوع|اسبوع)""")
            val interval = intervalMatch?.let {
                (it.groupValues[1].ifEmpty { it.groupValues[2] }).toIntOrNull()
            } ?: 1
            val days = dayMatches.mapNotNull { parseWeekday(it.value) }.toSet()
            spec = ScheduleSpec(
                kind = PresetKind.WEEKLY,
                days = days,
                interval = maxOf(1, interval),
            )
            dayMatches.forEach { remove(it.range) }
            intervalMatch?.let { remove(it.range) }
        }
    }

    // 6. Daily (with optional interval).
    if (spec == null) {
        val dualMatch = firstMatch("""كل\s+يومين""")
        val intervalMatch = firstMatch("""\bevery\s+(\d+)\s+days?\b|كل\s+(\d+)\s+يوم\b""")
        val dailyMatch = firstMatch("""\b(?:every\s+day|daily)\b|كل\s+يوم|يومياً|يوميا""")
        if (dualMatch != null || intervalMatch != null || dailyMatch != null) {
            val interval = if (dualMatch != null) {
                2
            } else {
                intervalMatch?.let {
                    (it.groupValues[1].ifEmpty { it.groupValues[2] }).toIntOrNull()
                } ?: 1
            }
            spec = ScheduleSpec(kind = PresetKind.DAILY, interval = maxOf(1, interval))
            dualMatch?.let { remove(it.range) }
            intervalMatch?.let { remove(it.range) }
            dailyMatch?.let { remove(it.range) }
        }
    }

    // 7. Generic weekly / monthly phrases.
    if (spec == null) {
        firstMatch("""\b(?:every\s+week|weekly)\b|(?:أسبوعياً|أسبوعيا|اسبوعيا|كل\s+أسبوع|كل\s+اسبوع)""")
            ?.let { match ->
                spec = ScheduleSpec(kind = PresetKind.WEEKLY, days = setOf(WeekdayKey.MO))
                remove(match.range)
            }
    }
    if (spec == null) {
        firstMatch(MONTH_CONTEXT)?.let { match ->
            spec = ScheduleSpec(kind = PresetKind.MONTHLY, monthDays = setOf(1))
            remove(match.range)
        }
    }

    val resolved = spec ?: return null
    val title = stripScheduleText(input, removed)
    if (title.isBlank()) return null
    return QuickAddResult(title = title, spec = resolved)
}

private fun stripScheduleText(input: String, removed: List<IntRange>): String {
    val kept = buildString {
        for (index in input.indices) {
            if (removed.none { index in it }) append(input[index])
        }
    }
    var title = kept.replace(Regex("""\s+"""), " ").trim()
    title = title.trim(' ', ',', '.', '-', ':', ';', '،', '؛', '&')
    // Drop leading/trailing connectors left behind by the schedule phrase.
    val leading = Regex("""^(?:on|at|for|every|each|the|of|في|على|كل|من)\s+""", RegexOption.IGNORE_CASE)
    val trailing = Regex("""\s+(?:on|at|for|every|each|the|of|and|&|في|على|كل|من)$""", RegexOption.IGNORE_CASE)
    var changed = true
    while (changed) {
        val before = title
        title = title.replace(leading, "").replace(trailing, "").trim()
        title = title.trim(' ', ',', '.', '-', ':', ';', '،', '؛', '&')
        changed = title != before
    }
    return title
}

private fun parseOrdinal(token: String): Int? = when (token.lowercase(Locale.ROOT)) {
    "first", "1st", "1", "الأول", "الاول", "أول", "اول" -> 1
    "second", "2nd", "2", "الثاني", "ثاني" -> 2
    "third", "3rd", "3", "الثالث", "ثالث" -> 3
    "fourth", "4th", "4", "الرابع", "رابع" -> 4
    "last", "الأخير", "الاخير", "أخير", "اخير" -> -1
    else -> null
}

private fun parseWeekday(token: String): WeekdayKey? = when (token.lowercase(Locale.ROOT)) {
    "monday", "mon", "الاثنين", "الإثنين", "اثنين", "إثنين" -> WeekdayKey.MO
    "tuesday", "tue", "الثلاثاء", "ثلاثاء" -> WeekdayKey.TU
    "wednesday", "wed", "الأربعاء", "الاربعاء", "أربعاء", "اربعاء" -> WeekdayKey.WE
    "thursday", "thu", "الخميس", "خميس" -> WeekdayKey.TH
    "friday", "fri", "الجمعة", "جمعة" -> WeekdayKey.FR
    "saturday", "sat", "السبت", "سبت" -> WeekdayKey.SA
    "sunday", "sun", "الأحد", "الاحد", "أحد", "احد" -> WeekdayKey.SU
    else -> null
}
