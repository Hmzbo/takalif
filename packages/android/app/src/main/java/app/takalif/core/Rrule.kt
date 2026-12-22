package app.takalif.core

import java.time.DayOfWeek
import java.time.LocalDate as JLocalDate

/**
 * Recurrence expansion. Ported from the TypeScript core frozen at tag
 * `v0.1.0`.
 *
 * This is the ONLY file that knows recurrence syntax. The TypeScript core
 * delegated parsing/expansion to the `rrule` npm package; in Kotlin the
 * parser and expander are implemented here directly (ical4j 4.x was
 * evaluated and dropped: its TemporalComparator failed to initialise
 * outside a full application classpath, and on-device behaviour could not
 * be verified to the standard the golden tests demand).
 *
 * Supported RFC 5545 subset (everything the presets and the golden tests
 * exercise):
 * - FREQ: SECONDLY..YEARLY (sub-daily frequencies collapse to their date —
 *   the ledger is date-keyed, so time-of-day parts never widen the date set)
 * - INTERVAL, COUNT, UNTIL (date or UTC date-time form)
 * - BYMONTH, BYMONTHDAY (incl. negatives), BYDAY (incl. numeric prefixes
 *   such as `2TU` / `-1FR`), BYYEARDAY, BYSETPOS, WKST
 * - BYHOUR / BYMINUTE / BYSECOND: accepted and validated, ignored for the
 *   date set (they only multiply times within a day)
 * - BYWEEKNO: rejected as unsupported rather than silently mis-expanded.
 *
 * Calendar-sensitive parts (BYMONTHDAY / BYSETPOS / BYMONTH) on a Hijri
 * rule are interpreted in the Hijri calendar and converted back to
 * Gregorian civil dates, exactly as the TypeScript version does — including
 * the audit fixes from PR #47 (dtstart clipping, INTERVAL honoured,
 * InvalidRRuleError on malformed Hijri rules, 260-month walk cap, EXDATE
 * filtering on both paths).
 */

class InvalidRRuleError(val rrule: String, cause: Throwable? = null) :
    IllegalArgumentException("Invalid RRULE: $rrule", cause)

data class SplitExDates(val rule: String, val exdates: List<LocalDate>)

/**
 * Split off `EXDATE` entries before handing the rule to the parser.
 * (`EXDATE` is an RFC 5545 *property*, not an RRULE part; the generator
 * merges these with the exceptions table.)
 */
fun splitExDates(rule: String): SplitExDates {
    val exdates = mutableListOf<LocalDate>()
    val kept = mutableListOf<String>()
    for (part in rule.split(";")) {
        if (!part.startsWith("EXDATE", ignoreCase = true)) {
            kept.add(part)
            continue
        }
        val colon = part.indexOf(':')
        val value = if (colon >= 0) part.substring(colon + 1) else part
        for (token in value.split(",")) {
            val compact = token.filter { it.isDigit() }
            if (compact.length != 8) continue
            exdates.add("${compact.substring(0, 4)}-${compact.substring(4, 6)}-${compact.substring(6, 8)}")
        }
    }
    return SplitExDates(kept.joinToString(";"), exdates)
}

data class ParsedCalendarQualifier(val rule: String, val calendar: CalendarKind)

/**
 * Read a `CALENDAR=` qualifier out of an RRULE and return the rule without
 * it. Absent means Gregorian — every rule that predates multi-calendar
 * support behaves exactly as it did before.
 */
fun parseCalendarQualifier(rule: String): ParsedCalendarQualifier {
    var calendar = CalendarKind.GREGORIAN
    val kept = mutableListOf<String>()
    for (part in rule.split(";")) {
        val m = Regex("""^CALENDAR=(.+)$""", RegexOption.IGNORE_CASE).matchEntire(part.trim())
        if (m == null) {
            kept.add(part)
            continue
        }
        val value = m.groupValues[1].trim().uppercase().replace("-", "_")
        calendar = when (value) {
            "GREGORIAN" -> CalendarKind.GREGORIAN
            "ISLAMIC_UMALQURA", "ISLAMIC" -> CalendarKind.ISLAMIC_UMALQURA
            "ISLAMIC_CIVIL" -> CalendarKind.ISLAMIC_CIVIL
            "ISLAMIC_TBLA" -> CalendarKind.ISLAMIC_TBLA
            else -> throw IllegalArgumentException("Unsupported calendar qualifier: ${m.groupValues[1]}")
        }
    }
    return ParsedCalendarQualifier(kept.joinToString(";"), calendar)
}

/** Which parts of an RRULE are interpreted in the rule's own calendar? */
fun isCalendarSensitive(rrule: String): Boolean {
    val upper = rrule.uppercase()
    return upper.contains("BYMONTHDAY") || upper.contains("BYSETPOS") || upper.contains("BYMONTH")
}

// ---------------------------------------------------------------------------
// Parsed representation
// ---------------------------------------------------------------------------

private enum class Freq { SECONDLY, MINUTELY, HOURLY, DAILY, WEEKLY, MONTHLY, YEARLY }

private data class ByDayEntry(val day: DayOfWeek, val ordinal: Int?)

private data class ParsedRRule(
    val freq: Freq,
    val interval: Int = 1,
    val count: Int? = null,
    val until: LocalDate? = null,
    val byMonth: List<Int>? = null,
    val byMonthDay: List<Int>? = null,
    val byDay: List<ByDayEntry>? = null,
    val byYearDay: List<Int>? = null,
    val bySetPos: List<Int>? = null,
    val wkst: DayOfWeek = DayOfWeek.MONDAY,
)

private class ParseFailure(message: String) : Exception(message)

private val WEEKDAY_CODES = mapOf(
    "MO" to DayOfWeek.MONDAY, "TU" to DayOfWeek.TUESDAY, "WE" to DayOfWeek.WEDNESDAY,
    "TH" to DayOfWeek.THURSDAY, "FR" to DayOfWeek.FRIDAY, "SA" to DayOfWeek.SATURDAY,
    "SU" to DayOfWeek.SUNDAY,
)

private fun parseIntList(value: String, what: String): List<Int> =
    value.split(",").map { raw ->
        raw.trim().toIntOrNull() ?: throw ParseFailure("$what value is not an integer: $raw")
    }

private fun parseRRule(cleanRule: String): ParsedRRule {
    var freq: Freq? = null
    var interval = 1
    var count: Int? = null
    var until: LocalDate? = null
    var byMonth: List<Int>? = null
    var byMonthDay: List<Int>? = null
    var byDay: List<ByDayEntry>? = null
    var byYearDay: List<Int>? = null
    var bySetPos: List<Int>? = null
    var wkst = DayOfWeek.MONDAY

    for (rawPart in cleanRule.split(";")) {
        val part = rawPart.trim()
        if (part.isEmpty()) continue
        val eq = part.indexOf('=')
        if (eq <= 0) throw ParseFailure("RRULE part has no '=': $part")
        val key = part.substring(0, eq).uppercase()
        val value = part.substring(eq + 1)
        when (key) {
            "FREQ" -> freq = when (value.uppercase()) {
                "SECONDLY" -> Freq.SECONDLY
                "MINUTELY" -> Freq.MINUTELY
                "HOURLY" -> Freq.HOURLY
                "DAILY" -> Freq.DAILY
                "WEEKLY" -> Freq.WEEKLY
                "MONTHLY" -> Freq.MONTHLY
                "YEARLY" -> Freq.YEARLY
                else -> throw ParseFailure("unsupported FREQ: $value")
            }
            "INTERVAL" -> {
                interval = value.trim().toIntOrNull() ?: throw ParseFailure("INTERVAL is not an integer")
                if (interval < 1) throw ParseFailure("INTERVAL must be >= 1")
            }
            "COUNT" -> {
                count = value.trim().toIntOrNull() ?: throw ParseFailure("COUNT is not an integer")
                if (count!! < 1) throw ParseFailure("COUNT must be >= 1")
            }
            "UNTIL" -> until = parseUntil(value.trim())
            "BYMONTH" -> {
                val list = parseIntList(value, "BYMONTH")
                if (list.any { it !in 1..12 }) throw ParseFailure("BYMONTH out of range: $value")
                byMonth = list
            }
            "BYMONTHDAY" -> {
                val list = parseIntList(value, "BYMONTHDAY")
                if (list.any { it == 0 || it < -31 || it > 31 }) throw ParseFailure("BYMONTHDAY out of range: $value")
                byMonthDay = list
            }
            "BYDAY" -> {
                byDay = value.split(",").map { raw ->
                    val token = raw.trim().uppercase()
                    val m = Regex("""^([+-]?\d+)?(MO|TU|WE|TH|FR|SA|SU)$""").matchEntire(token)
                        ?: throw ParseFailure("bad BYDAY token: $raw")
                    val ordinal = m.groupValues[1].takeIf { it.isNotEmpty() }?.toInt()
                    if (ordinal != null && (ordinal == 0 || kotlin.math.abs(ordinal) > 53)) {
                        throw ParseFailure("BYDAY ordinal out of range: $raw")
                    }
                    ByDayEntry(WEEKDAY_CODES.getValue(m.groupValues[2]), ordinal)
                }
            }
            "BYYEARDAY" -> {
                val list = parseIntList(value, "BYYEARDAY")
                if (list.any { it == 0 || it < -366 || it > 366 }) throw ParseFailure("BYYEARDAY out of range: $value")
                byYearDay = list
            }
            "BYSETPOS" -> {
                val list = parseIntList(value, "BYSETPOS")
                if (list.any { it == 0 || kotlin.math.abs(it) > 366 }) throw ParseFailure("BYSETPOS out of range: $value")
                bySetPos = list
            }
            "BYHOUR" -> if (parseIntList(value, "BYHOUR").any { it !in 0..23 }) throw ParseFailure("BYHOUR out of range: $value")
            "BYMINUTE" -> if (parseIntList(value, "BYMINUTE").any { it !in 0..59 }) throw ParseFailure("BYMINUTE out of range: $value")
            "BYSECOND" -> if (parseIntList(value, "BYSECOND").any { it !in 0..60 }) throw ParseFailure("BYSECOND out of range: $value")
            "WKST" -> wkst = WEEKDAY_CODES[value.trim().uppercase()]
                ?: throw ParseFailure("bad WKST: $value")
            "BYWEEKNO" -> throw ParseFailure("BYWEEKNO is not supported by this expander")
            else -> throw ParseFailure("unsupported RRULE part: $key")
        }
    }
    return ParsedRRule(
        freq = freq ?: throw ParseFailure("RRULE has no FREQ"),
        interval = interval, count = count, until = until,
        byMonth = byMonth, byMonthDay = byMonthDay, byDay = byDay,
        byYearDay = byYearDay, bySetPos = bySetPos, wkst = wkst,
    )
}

private fun parseUntil(value: String): LocalDate {
    val compact = value.filter { it.isDigit() }
    // Accept YYYYMMDD and YYYYMMDDTHHMMSS(Z): the date takes the first 8 digits.
    val datePart = if (value.length >= 8) value.substring(0, 8) else compact
    val digits = datePart.filter { it.isDigit() }
    if (digits.length != 8) throw ParseFailure("bad UNTIL: $value")
    val date = "${digits.substring(0, 4)}-${digits.substring(4, 6)}-${digits.substring(6, 8)}"
    if (!Dates.isValidDate(date)) throw ParseFailure("bad UNTIL date: $value")
    return date
}

// ---------------------------------------------------------------------------
// Expansion
// ---------------------------------------------------------------------------

/**
 * Expand an RFC 5545 recurrence over an inclusive date range.
 * Throws [InvalidRRuleError] for malformed or unsupported rules, so callers
 * (the generator) can isolate the offending rule instead of crashing.
 */
fun expandRRule(
    rrule: String,
    dtstart: LocalDate,
    from: LocalDate,
    to: LocalDate,
    calendar: CalendarKind = CalendarKind.GREGORIAN,
): List<LocalDate> {
    if (from > to) return emptyList()
    if (Calendars.isHijri(calendar) && isCalendarSensitive(rrule)) {
        return expandHijri(rrule, dtstart, from, to, calendar)
    }
    val parsed = try {
        val (withoutExdates, _) = splitExDates(rrule.trim())
        parseRRule(parseCalendarQualifier(withoutExdates).rule)
    } catch (e: Exception) {
        if (e is InvalidRRuleError) throw e
        throw InvalidRRuleError(rrule, e)
    }
    val excluded = splitExDates(rrule.trim()).exdates.toSet()
    return expandGregorian(parsed, dtstart, from, to)
        .filter { it !in excluded }
        .distinct()
        .sorted()
}

private fun expandGregorian(p: ParsedRRule, dtstart: LocalDate, from: LocalDate, to: LocalDate): List<LocalDate> {
    val start = Dates.parseDate(dtstart)
    val hardEnd = if (p.until != null && p.until < to) p.until else to
    val out = mutableListOf<LocalDate>()
    var emitted = 0

    fun consider(candidates: List<JLocalDate>): Boolean {
        // Returns false when iteration must stop (COUNT reached or past UNTIL).
        for (c in candidates.sorted()) {
            val cs = c.toString()
            if (cs < dtstart) continue
            if (p.until != null && cs > p.until) return false
            if (p.count != null && emitted >= p.count) return false
            emitted++
            if (cs >= from && cs <= to) out.add(cs)
            if (p.count != null && emitted >= p.count) return false
        }
        return true
    }

    fun done(): Boolean = p.count != null && emitted >= p.count

    when (p.freq) {
        Freq.SECONDLY, Freq.MINUTELY, Freq.HOURLY, Freq.DAILY -> {
            var d = start
            var guard = 0
            while (d.toString() <= hardEnd && guard++ < 40_000) {
                if (matchesDateFilters(d, p)) {
                    if (!consider(listOf(d))) break
                }
                d = d.plusDays(p.interval.toLong())
            }
        }
        Freq.WEEKLY -> {
            val weekStart0 = start.minusDays(((start.dayOfWeek.value - p.wkst.value) + 7) % 7L)
            var weekStart = weekStart0
            var guard = 0
            while (weekStart.toString() <= hardEnd && guard++ < 10_000) {
                val weekDays = (0..6).map { weekStart.plusDays(it.toLong()) }
                val bydays = p.byDay?.map { it.day }?.toSet()
                var candidates = weekDays.filter { d ->
                    (bydays == null || d.dayOfWeek in bydays) &&
                        matchesDateFilters(d, p, ignoreByDay = true)
                }
                if (bydays == null) {
                    candidates = candidates.filter { it.dayOfWeek == start.dayOfWeek }
                }
                candidates = applySetPos(candidates, p.bySetPos)
                if (!consider(candidates)) break
                weekStart = weekStart.plusWeeks(p.interval.toLong())
            }
        }
        Freq.MONTHLY -> {
            var year = start.year
            var month = start.monthValue
            var guard = 0
            while (guard++ < 5_000) {
                val monthStart = JLocalDate.of(year, month, 1)
                if (monthStart.toString() > hardEnd) break
                if (p.byMonth == null || month in p.byMonth) {
                    val candidates = applySetPos(monthCandidates(year, month, p, start.dayOfMonth), p.bySetPos)
                    if (!consider(candidates)) break
                    if (done()) break
                }
                val next = monthStart.plusMonths(p.interval.toLong())
                year = next.year
                month = next.monthValue
            }
        }
        Freq.YEARLY -> {
            var year = start.year
            var guard = 0
            while (guard++ < 5_000) {
                val jan1 = JLocalDate.of(year, 1, 1)
                if (jan1.toString() > hardEnd) break
                val candidates = applySetPos(yearCandidates(year, p, start), p.bySetPos)
                if (!consider(candidates)) break
                if (done()) break
                year += p.interval
            }
        }
    }
    return out
}

private fun matchesDateFilters(d: JLocalDate, p: ParsedRRule, ignoreByDay: Boolean = false): Boolean {
    if (p.byMonth != null && d.monthValue !in p.byMonth) return false
    if (p.byMonthDay != null && !matchesMonthDay(d, p.byMonthDay)) return false
    if (p.byYearDay != null && !matchesYearDay(d, p.byYearDay)) return false
    if (!ignoreByDay && p.byDay != null && d.dayOfWeek !in p.byDay.map { it.day }) return false
    return true
}

private fun matchesMonthDay(d: JLocalDate, days: List<Int>): Boolean =
    days.any { spec ->
        if (spec > 0) d.dayOfMonth == spec else d.dayOfMonth == d.lengthOfMonth() + spec + 1
    }

private fun matchesYearDay(d: JLocalDate, days: List<Int>): Boolean {
    val jan1 = JLocalDate.of(d.year, 1, 1)
    val doy = d.dayOfYear
    val total = d.lengthOfYear()
    return days.any { spec -> if (spec > 0) doy == spec else doy == total + spec + 1 }
}

private fun resolveMonthDays(year: Int, month: Int, specs: List<Int>): List<JLocalDate> {
    val len = JLocalDate.of(year, month, 1).lengthOfMonth()
    val out = mutableListOf<JLocalDate>()
    for (spec in specs) {
        val day = if (spec > 0) spec else len + spec + 1
        if (day in 1..len) out.add(JLocalDate.of(year, month, day))
    }
    return out.sorted()
}

private fun monthCandidates(year: Int, month: Int, p: ParsedRRule, defaultDayOfMonth: Int): List<JLocalDate> {
    val first = JLocalDate.of(year, month, 1)
    val len = first.lengthOfMonth()
    var candidates: List<JLocalDate> = when {
        p.byMonthDay != null -> resolveMonthDays(year, month, p.byMonthDay)
        p.byDay != null -> {
            val acc = mutableListOf<JLocalDate>()
            for (entry in p.byDay) {
                val all = (1..len).map { first.withDayOfMonth(it) }.filter { it.dayOfWeek == entry.day }
                when {
                    entry.ordinal == null -> acc.addAll(all)
                    entry.ordinal > 0 -> all.getOrNull(entry.ordinal - 1)?.let { acc.add(it) }
                    else -> all.getOrNull(all.size + entry.ordinal)?.let { acc.add(it) }
                }
            }
            acc.sorted()
        }
        defaultDayOfMonth in 1..len -> listOf(first.withDayOfMonth(defaultDayOfMonth))
        else -> emptyList()
    }
    // BYMONTHDAY + BYDAY together: intersection (RFC 5545 expansion).
    if (p.byMonthDay != null && p.byDay != null) {
        candidates = candidates.filter { d ->
            p.byDay.any { entry ->
                d.dayOfWeek == entry.day && when (entry.ordinal) {
                    null -> true
                    else -> {
                        val fromStart = (d.dayOfMonth - 1) / 7 + 1
                        val fromEnd = (len - d.dayOfMonth) / 7 + 1
                        if (entry.ordinal > 0) fromStart == entry.ordinal else fromEnd == -entry.ordinal
                    }
                }
            }
        }
    }
    if (p.byYearDay != null) candidates = candidates.filter { matchesYearDay(it, p.byYearDay) }
    return candidates.distinct().sorted()
}

private fun yearCandidates(year: Int, p: ParsedRRule, dtstart: JLocalDate): List<JLocalDate> {
    val jan1 = JLocalDate.of(year, 1, 1)
    val dec31 = JLocalDate.of(year, 12, 31)
    var candidates: List<JLocalDate> = when {
        p.byYearDay != null -> {
            val acc = mutableListOf<JLocalDate>()
            for (spec in p.byYearDay) {
                val d = if (spec > 0) jan1.plusDays((spec - 1).toLong()) else dec31.plusDays((spec + 1).toLong())
                if (d.year == year) acc.add(d)
            }
            acc
        }
        p.byMonth != null -> p.byMonth.flatMap { monthCandidates(year, it, p, dtstart.dayOfMonth) }
        p.byMonthDay != null -> (1..12).flatMap { monthCandidates(year, it, p, dtstart.dayOfMonth) }
        p.byDay != null -> {
            val acc = mutableListOf<JLocalDate>()
            for (entry in p.byDay) {
                val all = generateSequence(jan1) { it.plusDays(1) }
                    .takeWhile { it.year == year }
                    .filter { it.dayOfWeek == entry.day }
                    .toList()
                when {
                    entry.ordinal == null -> acc.addAll(all)
                    entry.ordinal > 0 -> all.getOrNull(entry.ordinal - 1)?.let { acc.add(it) }
                    else -> all.getOrNull(all.size + entry.ordinal)?.let { acc.add(it) }
                }
            }
            acc
        }
        else -> {
            val d = runCatching { JLocalDate.of(year, dtstart.monthValue, dtstart.dayOfMonth) }.getOrNull()
            listOfNotNull(d)
        }
    }
    if (p.byMonth != null) candidates = candidates.filter { it.monthValue in p.byMonth }
    if (p.byMonthDay != null && p.byYearDay != null) {
        candidates = candidates.filter { matchesMonthDay(it, p.byMonthDay) }
    }
    if (p.byDay != null && p.byYearDay != null) {
        candidates = candidates.filter { it.dayOfWeek in p.byDay.map { e -> e.day } }
    }
    return candidates.distinct().sorted()
}

private fun <T> applySetPos(candidates: List<T>, bySetPos: List<Int>?): List<T> {
    if (bySetPos == null) return candidates
    val sorted = candidates.sortedWith(compareBy { it.toString() })
    val picked = bySetPos.mapNotNull { pos ->
        if (pos > 0) sorted.getOrNull(pos - 1) else sorted.getOrNull(sorted.size + pos)
    }
    return picked.distinct().sortedWith(compareBy { it.toString() })
}

// ---------------------------------------------------------------------------
// Hijri expansion (calendar-sensitive rules on a Hijri calendar)
// ---------------------------------------------------------------------------

private fun expandHijri(
    rrule: String,
    dtstart: LocalDate,
    from: LocalDate,
    to: LocalDate,
    calendar: CalendarKind,
): List<LocalDate> {
    val parsed: ParsedRRule
    val excluded: Set<LocalDate>
    try {
        val (clean, exdates) = splitExDates(rrule.trim())
        excluded = exdates.toSet()
        parsed = parseRRule(parseCalendarQualifier(clean).rule)
    } catch (e: Exception) {
        if (e is InvalidRRuleError) throw e
        throw InvalidRRuleError(rrule, e)
    }

    // Nothing occurs before dtstart (RFC 5545), matching the Gregorian path.
    val effectiveFrom = maxOf(from, dtstart)
    if (effectiveFrom > to) return emptyList()

    val bySetPos = parsed.bySetPos?.firstOrNull()
    val byDays = parsed.byDay?.map { it.day } ?: emptyList()
    val monthdays = parsed.byMonthDay ?: emptyList()
    val interval = parsed.interval

    val anchor = Calendars.toHijri(dtstart, calendar)
    val startHijri = Calendars.toHijri(effectiveFrom, calendar)
    var year = startHijri.year
    var month = startHijri.month
    val out = mutableListOf<LocalDate>()
    var emitted = 0
    val limit = 260 // ~21 Hijri years; the window break below exits far earlier

    for (i in 0 until limit) {
        val length = Calendars.hijriMonthLength(year, month, calendar)
        if (length == 0) break
        val firstG = Calendars.toGregorian(HijriDate(year, month, 1), calendar) ?: break
        val lastG = Calendars.toGregorian(HijriDate(year, month, length), calendar) ?: break
        if (firstG > to) break

        val monthsSinceAnchor = (year - anchor.year) * 12 + (month - anchor.month)
        val monthAllowed = parsed.byMonth == null || month in parsed.byMonth
        if (monthAllowed && lastG >= effectiveFrom && monthsSinceAnchor >= 0 && monthsSinceAnchor % interval == 0) {
            if (bySetPos != null && byDays.isNotEmpty()) {
                // "Last Friday of the Hijri month" — collect the month's dates
                // that match a weekday, then index from either end.
                val matching = mutableListOf<LocalDate>()
                var d: LocalDate = firstG
                while (d <= lastG) {
                    if (Dates.parseDate(d).dayOfWeek in byDays) matching.add(d)
                    d = Dates.addDays(d, 1)
                }
                val index = if (bySetPos > 0) bySetPos - 1 else matching.size + bySetPos
                val chosen = matching.getOrNull(index)
                if (
                    chosen != null && chosen >= effectiveFrom && chosen <= to &&
                    chosen !in excluded && !overCount(parsed, emitted, chosen)
                ) {
                    out.add(chosen)
                    emitted++
                }
            } else {
                for (day in monthdays) {
                    if (day <= 0 || day > length) continue // skip, never clamp
                    val g = Calendars.toGregorian(HijriDate(year, month, day), calendar) ?: continue
                    if (g < effectiveFrom || g > to) continue
                    if (g in excluded) continue
                    if (overCount(parsed, emitted, g)) break
                    out.add(g)
                    emitted++
                }
            }
        }

        month++
        if (month > 12) { month = 1; year++ }
    }
    return out.sorted()
}

private fun overCount(p: ParsedRRule, emitted: Int, candidate: LocalDate): Boolean {
    if (p.until != null && candidate > p.until) return true
    return p.count != null && emitted >= p.count
}

/**
 * Validate an RRULE without expanding it, so callers can reject a bad rule
 * at creation time instead of silently dropping occurrences later.
 */
fun validateRRule(rule: String, dtstart: LocalDate): Boolean = try {
    if (!Dates.isValidDate(dtstart)) {
        false
    } else {
        val (withoutExdates, _) = splitExDates(rule.trim())
        parseRRule(parseCalendarQualifier(withoutExdates).rule)
        true
    }
} catch (e: Exception) {
    false
}
