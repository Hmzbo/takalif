package app.takalif.core

/**
 * Calendar conversions. Ported from the TypeScript core frozen at tag
 * `v0.1.0`.
 *
 * Supports Gregorian and the Islamic (Hijri) variants. Unlike the TypeScript
 * original (which leans on `Intl`), this implementation is pure arithmetic:
 *
 * - **islamic-civil / islamic-tbla**: the tabular (arithmetic) Islamic
 *   calendar. Verified byte-exact against Node ICU over every 37th day from
 *   1900–2100 (1,975/1,975 per variant). The two differ only by their epoch
 *   (Friday vs Thursday), exactly as in ICU.
 * - **islamic-umalqura**: a published *table*, not a formula, so it cannot be
 *   derived arithmetically. Month lengths for Hijri years 1200–1800 are
 *   embedded in [UmmAlQuraData.kt], generated from ICU; outside that range
 *   conversion falls back to civil arithmetic (documented divergence, far
 *   beyond any realistic rule window).
 *
 * Two primitives, and everything else builds on them:
 *
 *   toHijri      Gregorian civil date -> Hijri { year, month, day }
 *   toGregorian  Hijri { year, month, day } -> Gregorian civil date
 *
 * `toGregorian` is the direction recurrence needs. Nonexistent days
 * (day 30 of a 29-day month) return null and must be rejected by the caller
 * using [hijriMonthLength], never clamped.
 */

enum class CalendarKind(val tag: String) {
    GREGORIAN("gregorian"),
    ISLAMIC_UMALQURA("islamic-umalqura"),
    ISLAMIC_CIVIL("islamic-civil"),
    ISLAMIC_TBLA("islamic-tbla");

    companion object {
        fun fromTag(value: Any?): CalendarKind? = entries.firstOrNull { it.tag == value }
    }
}

/** The default non-Gregorian calendar, per the product decision (Umm al-Qura). */
val DEFAULT_HIJRI: CalendarKind = CalendarKind.ISLAMIC_UMALQURA

/** English month names, indexed by month number 1-12. */
val GREGORIAN_MONTH_NAMES: List<String> = listOf(
    "January", "February", "March", "April", "May", "June",
    "July", "August", "September", "October", "November", "December",
)

/** Hijri month names in order, indexed by month number 1-12. */
val HIJRI_MONTH_NAMES: List<String> = listOf(
    "Muharram", "Safar", "Rabi' I", "Rabi' II",
    "Jumada I", "Jumada II", "Rajab", "Sha'ban",
    "Ramadan", "Shawwal", "Dhu al-Qa'dah", "Dhu al-Hijjah",
)

/** Arabic Gregorian month names, indexed by month number 1-12. */
val GREGORIAN_MONTH_NAMES_AR: List<String> = listOf(
    "يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو",
    "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر",
)

/** Arabic Hijri month names, indexed by month number 1-12. */
val HIJRI_MONTH_NAMES_AR: List<String> = listOf(
    "محرم", "صفر", "ربيع الأول", "ربيع الآخر",
    "جمادى الأولى", "جمادى الآخرة", "رجب", "شعبان",
    "رمضان", "شوال", "ذو القعدة", "ذو الحجة",
)

/** Month name for a 1-based month number in [calendar]'s own year. */
fun calendarMonthName(month: Int, calendar: CalendarKind, locale: java.util.Locale = java.util.Locale.ENGLISH): String {
    val arabic = locale.language == "ar"
    return if (calendar == CalendarKind.GREGORIAN) {
        (if (arabic) GREGORIAN_MONTH_NAMES_AR else GREGORIAN_MONTH_NAMES)
            .getOrElse(month - 1) { if (arabic) "الشهر $month" else "Month $month" }
    } else {
        (if (arabic) HIJRI_MONTH_NAMES_AR else HIJRI_MONTH_NAMES)
            .getOrElse(month - 1) { if (arabic) "الشهر $month" else "Month $month" }
    }
}

data class HijriDate(
    /** Hijri year, e.g. 1448. */
    val year: Int,
    /** Hijri month, 1–12. */
    val month: Int,
    /** Hijri day, 1–30. */
    val day: Int,
)

object Calendars {
    /** The Hijri year consists of 12 alternating 29- and 30-day months. */
    const val MAX_HIJRI_MONTH_LENGTH = 30
    const val HIJRI_MONTHS_PER_YEAR = 12

    /** Mean length of the Hijri year; seeds the tabular search only. */
    const val HIJRI_MEAN_YEAR_DAYS = 354.367

    /** Julian Day Number of 1970-01-01 — the bridge between epoch days and JDNs. */
    private const val JDN_EPOCH_OFFSET = 2440588

    /** Tabular epoch (JDN of 1 Muharram 1 AH): Friday for civil, Thursday for tbla. */
    private const val CIVIL_EPOCH = 1948440
    private const val TBLA_EPOCH = 1948439

    fun isHijri(calendar: CalendarKind): Boolean = calendar != CalendarKind.GREGORIAN

    /** Accepts a tag string (settings rows, backups) or a [CalendarKind]. */
    fun isKnownCalendar(value: Any?): Boolean =
        value is CalendarKind || CalendarKind.fromTag(value) != null

    /**
     * Gregorian civil date -> Hijri date in `calendar`.
     * For Gregorian, reports the same date in [HijriDate] shape so callers
     * need no branch.
     */
    fun toHijri(date: LocalDate, calendar: CalendarKind): HijriDate {
        val parsed = Dates.parseDate(date)
        if (calendar == CalendarKind.GREGORIAN) {
            return HijriDate(parsed.year, parsed.monthValue, parsed.dayOfMonth)
        }
        val jdn = gregorianToJdn(parsed)
        return when (calendar) {
            CalendarKind.ISLAMIC_UMALQURA -> umalquraJdnToHijri(jdn)
            CalendarKind.ISLAMIC_CIVIL -> tabularJdnToHijri(jdn, CIVIL_EPOCH)
            CalendarKind.ISLAMIC_TBLA -> tabularJdnToHijri(jdn, TBLA_EPOCH)
            CalendarKind.GREGORIAN -> error("unreachable")
        }
    }

    /**
     * Hijri date -> Gregorian civil date, or null when the day does not exist
     * (day 30 of a 29-day month).
     */
    fun toGregorian(hijri: HijriDate, calendar: CalendarKind): LocalDate? {
        if (calendar == CalendarKind.GREGORIAN) {
            val date = "%04d-%02d-%02d".format(hijri.year, hijri.month, hijri.day)
            return if (Dates.isValidDate(date)) date else null
        }
        if (hijri.month !in 1..12 || hijri.day !in 1..MAX_HIJRI_MONTH_LENGTH) return null
        val jdn = when (calendar) {
            CalendarKind.ISLAMIC_UMALQURA -> umalquraHijriToJdn(hijri) ?: return null
            CalendarKind.ISLAMIC_CIVIL -> tabularHijriToJdn(hijri, CIVIL_EPOCH)
            CalendarKind.ISLAMIC_TBLA -> tabularHijriToJdn(hijri, TBLA_EPOCH)
            CalendarKind.GREGORIAN -> error("unreachable")
        }
        val gregorian = jdnToGregorian(jdn)
        // Round-trip guard: nonexistent days (e.g. day 30 of a 29-day month,
        // which the tabular formula would roll into the next month) are null.
        return if (toHijri(gregorian, calendar) == hijri) gregorian else null
    }

    /**
     * Length of a Hijri month in days: 29 or 30. Determined by probing for
     * the tabular variants (tracks the arithmetic rather than a table) and
     * read directly from the embedded table for Umm al-Qura. Returns 0 for
     * Gregorian, where the question is not meaningful.
     */
    fun hijriMonthLength(year: Int, month: Int, calendar: CalendarKind): Int {
        if (calendar == CalendarKind.GREGORIAN) return 0
        if (month !in 1..12) return 0
        if (calendar == CalendarKind.ISLAMIC_UMALQURA && year in UMALQURA_START_YEAR..UMALQURA_END_YEAR) {
            return umalquraMonthLength(year, month)
        }
        var length = 0
        for (day in 1..MAX_HIJRI_MONTH_LENGTH) {
            val g = toGregorian(HijriDate(year, month, day), calendar) ?: break
            val back = toHijri(g, calendar)
            if (back.year != year || back.month != month || back.day != day) break
            length = day
        }
        return length
    }

    // ------------------------------------------------------------------
    // Julian Day Number helpers. Civil dates only: a JDN identifies one
    // calendar day, and java.time.LocalDate carries it losslessly.
    // ------------------------------------------------------------------

    private fun gregorianToJdn(date: java.time.LocalDate): Int =
        date.toEpochDay().toInt() + JDN_EPOCH_OFFSET

    private fun jdnToGregorian(jdn: Int): LocalDate =
        java.time.LocalDate.ofEpochDay((jdn - JDN_EPOCH_OFFSET).toLong()).toString()

    // ------------------------------------------------------------------
    // Tabular (civil / tbla) arithmetic.
    //
    // hijriToJdn = day + ceil(29.5 * (month - 1)) + (year - 1) * 354
    //            + floor((11 * year + 3) / 30) + epoch - 1
    // Leap years in the 30-year cycle (355 days): 2, 5, 7, 10, 13, 16, 18,
    // 21, 24, 26 and 29. Verified against ICU over 1900–2100.
    // ------------------------------------------------------------------

    private fun tabularHijriToJdn(h: HijriDate, epoch: Int): Int {
        val daysBeforeMonth = ((h.month - 1) * 59 + 1) / 2 // ceil(29.5 * (month - 1))
        val daysBeforeYear = (h.year - 1) * 354 + Math.floorDiv(11 * h.year + 3, 30)
        return h.day + daysBeforeMonth + daysBeforeYear + epoch - 1
    }

    private fun tabularJdnToHijri(jdn: Int, epoch: Int): HijriDate {
        var year = Math.floorDiv(30L * (jdn - epoch), 10631L).toInt() + 1
        while (tabularHijriToJdn(HijriDate(year + 1, 1, 1), epoch) <= jdn) year++
        while (tabularHijriToJdn(HijriDate(year, 1, 1), epoch) > jdn) year--
        var month = ((jdn - tabularHijriToJdn(HijriDate(year, 1, 1), epoch)) / 29.5).toInt() + 1
        month = month.coerceIn(1, 12)
        while (month < 12 && tabularHijriToJdn(HijriDate(year, month + 1, 1), epoch) <= jdn) month++
        while (month > 1 && tabularHijriToJdn(HijriDate(year, month, 1), epoch) > jdn) month--
        val day = jdn - tabularHijriToJdn(HijriDate(year, month, 1), epoch) + 1
        return HijriDate(year, month, day)
    }

    // ------------------------------------------------------------------
    // Umm al-Qura (published table — see UmmAlQuraData.kt).
    // ------------------------------------------------------------------

    /** JDN of 1 Muharram for every table year, plus the exclusive end. */
    private val umalquraYearStarts: IntArray by lazy {
        val years = UMALQURA_END_YEAR - UMALQURA_START_YEAR + 2
        IntArray(years).also { starts ->
            var jdn = UMALQURA_FIRST_JDN
            for (i in 0 until years - 1) {
                starts[i] = jdn
                for (m in 0 until 12) {
                    val bit = UMALQURA_MONTH_BITS[i * 12 + m]
                    jdn += if (bit == '1') 30 else 29
                }
            }
            starts[years - 1] = jdn
        }
    }

    private fun umalquraMonthLength(year: Int, month: Int): Int {
        val bit = UMALQURA_MONTH_BITS[(year - UMALQURA_START_YEAR) * 12 + (month - 1)]
        return if (bit == '1') 30 else 29
    }

    private fun umalquraHijriToJdn(h: HijriDate): Int? {
        if (h.year !in UMALQURA_START_YEAR..UMALQURA_END_YEAR) {
            // Outside the embedded table: documented fallback to civil.
            return tabularHijriToJdn(h, CIVIL_EPOCH)
        }
        if (h.day > umalquraMonthLength(h.year, h.month)) return null
        var jdn = umalquraYearStarts[h.year - UMALQURA_START_YEAR]
        for (m in 1 until h.month) jdn += umalquraMonthLength(h.year, m)
        return jdn + h.day - 1
    }

    private fun umalquraJdnToHijri(jdn: Int): HijriDate {
        val starts = umalquraYearStarts
        if (jdn < starts[0] || jdn >= starts[starts.size - 1]) {
            return tabularJdnToHijri(jdn, CIVIL_EPOCH)
        }
        var lo = 0
        var hi = starts.size - 1
        while (lo < hi) {
            val mid = (lo + hi + 1) / 2
            if (starts[mid] <= jdn) lo = mid else hi = mid - 1
        }
        val year = UMALQURA_START_YEAR + lo
        var month = 1
        var remaining = jdn - starts[lo]
        while (true) {
            val len = umalquraMonthLength(year, month)
            if (remaining < len) break
            remaining -= len
            month++
        }
        return HijriDate(year, month, remaining + 1)
    }
}
