package app.takalif.core

import java.time.Instant

/**
 * Statistics. Ported from the TypeScript core frozen at tag `v0.1.0`.
 *
 * Adherence is `done / (done + missed)`: skipped days leave the denominator
 * (a holiday is not a failure), pending days are not elapsed yet, and with
 * nothing elapsed adherence is null (rendered as an em dash, never 0%).
 */

data class OccurrenceCounts(
    val done: Int = 0,
    val missed: Int = 0,
    val skipped: Int = 0,
    val pending: Int = 0,
    /** done + missed + skipped. Pending is not elapsed yet. */
    val elapsed: Int = 0,
    /** Every row in range, including those still pending. */
    val total: Int = 0,
)

fun countOccurrences(occurrences: List<Occurrence>): OccurrenceCounts {
    var done = 0
    var missed = 0
    var skipped = 0
    var pending = 0
    var elapsed = 0
    for (occ in occurrences) {
        if (occ.status == OccurrenceStatus.PENDING) {
            pending++
            continue
        }
        elapsed++
        when (occ.status) {
            OccurrenceStatus.DONE -> done++
            OccurrenceStatus.MISSED -> missed++
            else -> skipped++
        }
    }
    return OccurrenceCounts(done, missed, skipped, pending, elapsed, occurrences.size)
}

data class Behind(val last7: Int, val last30: Int)

data class AdherenceSummary(
    val counts: OccurrenceCounts,
    /**
     * `done / (done + missed)`. Null when nothing has elapsed yet, which the
     * UI renders as an em dash rather than a misleading 0%.
     */
    val adherence: Double?,
    /** Fraction of elapsed occurrences that were skipped, for display context. */
    val skipRate: Double?,
    /** Completed after `dueTime`, only for occurrences that carry one. */
    val late: Int,
    val lateRate: Double?,
    /** Misses in the trailing 7 / 30 days — "you are 3 days behind". */
    val behind: Behind,
)

fun summarise(
    occurrences: List<Occurrence>,
    today: LocalDate,
    settings: Settings,
    @Suppress("UNUSED_PARAMETER") now: Instant = Instant.now(),
): AdherenceSummary {
    val counts = countOccurrences(occurrences)
    val denominator = counts.done + counts.missed

    // Lateness is derived from `completed_at` versus the occurrence's own due
    // time, so it never needs to be stored as a separate state.
    var late = 0
    for (occ in occurrences) {
        if (occ.status != OccurrenceStatus.DONE || occ.dueTime == null || occ.completedAt == null) continue
        val due = Timezones.zonedTimeToUtc(occ.scheduledDate, occ.dueTime, settings.timezone)
        val completed = runCatching { Instant.parse(occ.completedAt) }.getOrNull() ?: continue
        if (completed.isAfter(due)) late++
    }

    val cutoff7 = Dates.addDays(today, -7)
    val cutoff30 = Dates.addDays(today, -30)
    val behind = Behind(
        last7 = occurrences.count {
            it.status == OccurrenceStatus.MISSED && Dates.isWithin(it.scheduledDate, cutoff7, today)
        },
        last30 = occurrences.count {
            it.status == OccurrenceStatus.MISSED && Dates.isWithin(it.scheduledDate, cutoff30, today)
        },
    )

    return AdherenceSummary(
        counts = counts,
        adherence = if (denominator == 0) null else counts.done.toDouble() / denominator,
        skipRate = if (counts.elapsed == 0) null else counts.skipped.toDouble() / counts.elapsed,
        late = late,
        lateRate = if (counts.done == 0) null else late.toDouble() / counts.done,
        behind = behind,
    )
}

data class Streak(
    val current: Int,
    val best: Int,
    val longestRunStart: LocalDate?,
)

/**
 * Walk elapsed occurrences newest-first. `done` extends the run, `missed`
 * breaks it, and `skipped` is neutral: a holiday neither extends a streak
 * nor destroys one. `pending` is not a terminal state, so it is skipped
 * rather than treated as a break.
 */
fun computeStreak(occurrences: List<Occurrence>, today: LocalDate): Streak {
    val elapsed = occurrences
        .filter { it.status != OccurrenceStatus.PENDING }
        .sortedByDescending { it.scheduledDate }

    // Walking newest-first, a run is only complete once a miss or the end of
    // the list is reached. `start` therefore holds the chronologically oldest
    // date of that run, because the last write within a run is its earliest.
    data class Run(val length: Int, val start: LocalDate?)

    var run = 0
    var start: LocalDate? = null
    val runs = mutableListOf<Run>()

    for (occ in elapsed) {
        if (occ.status == OccurrenceStatus.MISSED) {
            runs.add(Run(run, start))
            run = 0
            start = null
            continue
        }
        // `skipped` is neutral: it neither extends a streak nor destroys one.
        if (occ.status != OccurrenceStatus.DONE) continue
        start = occ.scheduledDate
        run++
    }
    runs.add(Run(run, start))

    val current = runs.firstOrNull()?.length ?: 0
    val bestRun = runs.reduce { a, b -> if (b.length > a.length) b else a }

    return Streak(
        current = current,
        best = bestRun.length,
        longestRunStart = if (bestRun.length > 0) bestRun.start else null,
    )
}

/** Granularity of a trend series, chosen from the length of the range. */
enum class TrendUnit(val label: String) {
    DAY("Daily"),
    WEEK("Weekly"),
    MONTH("Monthly"),
}

data class TrendPoint(
    /** Start date of the bucket (a day, 7-day span from the range start, or month). */
    val bucket: LocalDate,
    val adherence: Double?,
    val counts: OccurrenceCounts,
)

/**
 * Pick a readable trend resolution: weeks get daily points, months get
 * weekly spans, and quarters/years get monthly points.
 */
fun trendUnitFor(from: LocalDate, to: LocalDate): TrendUnit {
    val span = Dates.daysBetween(from, to)
    return when {
        span <= 9 -> TrendUnit.DAY
        span <= 44 -> TrendUnit.WEEK
        else -> TrendUnit.MONTH
    }
}

private fun trendPoint(bucket: LocalDate, rows: List<Occurrence>): TrendPoint {
    val counts = countOccurrences(rows)
    val denominator = counts.done + counts.missed
    return TrendPoint(
        bucket = bucket,
        adherence = if (denominator == 0) null else counts.done.toDouble() / denominator,
        counts = counts,
    )
}

/** Adherence per civil day over [from]..[to], including empty days as null. */
fun dailyTrend(
    occurrences: List<Occurrence>,
    from: LocalDate,
    to: LocalDate,
): List<TrendPoint> {
    if (from > to) return emptyList()
    val byDate = occurrences.groupBy { it.scheduledDate }
    return Dates.eachDate(from, to).map { day ->
        trendPoint(day, byDate[day].orEmpty())
    }
}

/** Adherence in 7-day spans starting at [from], so partial final spans are kept. */
fun weeklyTrend(
    occurrences: List<Occurrence>,
    from: LocalDate,
    to: LocalDate,
): List<TrendPoint> {
    if (from > to) return emptyList()
    val byDate = occurrences.groupBy { it.scheduledDate }
    val out = mutableListOf<TrendPoint>()
    var cursor = from
    while (cursor <= to) {
        val end = Dates.minDate(to, Dates.addDays(cursor, 6))
        val rows = Dates.eachDate(cursor, end).flatMap { byDate[it].orEmpty() }
        out.add(trendPoint(cursor, rows))
        cursor = Dates.addDays(end, 1)
    }
    return out
}

/**
 * Adherence bucketed by month, for a sparkline across months. Single pass:
 * occurrences are grouped by their `YYYY-MM` prefix and each bucket is then
 * read off the group.
 */
fun monthlyTrend(
    occurrences: List<Occurrence>,
    from: LocalDate,
    to: LocalDate,
): List<TrendPoint> {
    val grouped = HashMap<String, MutableList<Occurrence>>()
    for (occ in occurrences) {
        grouped.getOrPut(occ.scheduledDate.take(7)) { mutableListOf() }.add(occ)
    }
    return Dates.eachMonth(from, to).map { bucket ->
        trendPoint(bucket, grouped[bucket.take(7)] ?: emptyList())
    }
}

/** Range-appropriate trend series; the default unit follows [trendUnitFor]. */
fun trendForRange(
    occurrences: List<Occurrence>,
    from: LocalDate,
    to: LocalDate,
    unit: TrendUnit = trendUnitFor(from, to),
): List<TrendPoint> = when (unit) {
    TrendUnit.DAY -> dailyTrend(occurrences, from, to)
    TrendUnit.WEEK -> weeklyTrend(occurrences, from, to)
    TrendUnit.MONTH -> monthlyTrend(occurrences, from, to)
}

data class RuleBreakdown(
    val ruleId: String,
    val title: String,
    val summary: AdherenceSummary,
    val streak: Streak?,
)

data class PeriodReport(
    val from: LocalDate,
    val to: LocalDate,
    val overall: AdherenceSummary,
    val trend: List<TrendPoint>,
    val perRule: List<RuleBreakdown>,
    val trendUnit: TrendUnit = TrendUnit.MONTH,
)

/** Minimal rule projection a report needs: id, title, streak opt-in. */
data class RuleSummaryRef(val id: String, val title: String, val trackStreak: Boolean)

/**
 * The primary view: overall adherence for a period, its trend, and a per-rule
 * breakdown. Failures are present in every figure but never the headline.
 */
fun buildReport(
    settings: Settings,
    today: LocalDate,
    from: LocalDate,
    to: LocalDate,
    occurrences: List<Occurrence>,
    rules: List<RuleSummaryRef>,
): PeriodReport {
    val inRange = occurrences.filter { Dates.isWithin(it.scheduledDate, from, to) }
    val trendUnit = trendUnitFor(from, to)
    return PeriodReport(
        from = from,
        to = to,
        overall = summarise(inRange, today, settings),
        trend = trendForRange(inRange, from, to, trendUnit),
        trendUnit = trendUnit,
        perRule = rules.mapNotNull { rule ->
            val slice = inRange.filter { it.ruleId == rule.id }
            if (slice.isEmpty()) {
                null
            } else {
                RuleBreakdown(
                    ruleId = rule.id,
                    title = rule.title,
                    summary = summarise(slice, today, settings),
                    streak = if (rule.trackStreak) computeStreak(slice, today) else null,
                )
            }
        },
    )
}

/** One month's slice of a year-in-review. */
data class MonthReview(
    val month: Int,
    val adherence: Double?,
    val counts: OccurrenceCounts,
)

/**
 * Optional year-in-review: the whole year's adherence, the strongest and
 * toughest month, and the most consistent task. Everything is derived from the
 * same ledger rows as [buildReport]; months with nothing elapsed stay null
 * rather than reading as 0%.
 */
data class YearReview(
    val year: Int,
    val overall: AdherenceSummary,
    val months: List<MonthReview>,
    val bestMonth: MonthReview?,
    val toughestMonth: MonthReview?,
    val mostConsistentRule: RuleBreakdown?,
)

fun buildYearReview(
    settings: Settings,
    today: LocalDate,
    year: Int,
    occurrences: List<Occurrence>,
    rules: List<RuleSummaryRef>,
): YearReview {
    val inYear = occurrences.filter { it.scheduledDate.startsWith("$year-") }
    val months = (1..12).map { month ->
        val prefix = "$year-${month.toString().padStart(2, '0')}"
        val slice = inYear.filter { it.scheduledDate.startsWith(prefix) }
        val counts = countOccurrences(slice)
        val denominator = counts.done + counts.missed
        MonthReview(
            month = month,
            adherence = if (denominator == 0) null else counts.done.toDouble() / denominator,
            counts = counts,
        )
    }
    val withData = months.filter { it.adherence != null }
    val bestMonth = withData.maxWithOrNull(
        compareBy<MonthReview> { it.adherence ?: 0.0 }
            .thenBy { it.counts.done }
            .thenByDescending { it.month },
    )
    val toughestMonth = months
        .filter { it.counts.missed > 0 }
        .maxWithOrNull(compareBy<MonthReview> { it.counts.missed }.thenByDescending { it.month })
    val perRule = buildReport(
        settings = settings,
        today = today,
        from = "$year-01-01",
        to = "$year-12-31",
        occurrences = inYear,
        rules = rules,
    ).perRule
    val mostConsistent = perRule
        .filter { it.summary.counts.done + it.summary.counts.missed > 0 }
        .maxWithOrNull(
            compareBy<RuleBreakdown> { it.summary.adherence ?: 0.0 }
                .thenBy { it.summary.counts.done },
        )
    return YearReview(
        year = year,
        overall = summarise(inYear, today, settings),
        months = months,
        bestMonth = bestMonth,
        toughestMonth = toughestMonth,
        mostConsistentRule = mostConsistent,
    )
}
