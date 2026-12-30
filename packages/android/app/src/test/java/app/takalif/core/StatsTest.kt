package app.takalif.core

import org.junit.Test
import org.junit.Assert.*

/**
 * Ported golden cases from the TypeScript core test suite (tag `v0.1.0`).
 */
class StatsTest {

    private var n = 0
    private fun occ(
        status: OccurrenceStatus,
        scheduledDate: String = TODAY,
        dueTime: String? = null,
        completedAt: String? = null,
        ruleId: String = "r1",
    ): Occurrence {
        n++
        return Occurrence(
            id = "o$n", ruleId = ruleId, ruleVersion = 1,
            scheduledDate = scheduledDate, dueTime = dueTime,
            status = status, completedAt = completedAt,
        )
    }

    companion object { const val TODAY = "2026-09-30" }

    private val S = Settings(timezone = "UTC")

    @Test fun excludesPendingFromElapsed() {
        val counts = countOccurrences(
            listOf(
                occ(OccurrenceStatus.DONE), occ(OccurrenceStatus.MISSED),
                occ(OccurrenceStatus.SKIPPED), occ(OccurrenceStatus.PENDING),
            ),
        )
        assertEquals(1, counts.done)
        assertEquals(1, counts.missed)
        assertEquals(1, counts.skipped)
        assertEquals(1, counts.pending)
        assertEquals(3, counts.elapsed)
        assertEquals(4, counts.total)
    }

    @Test fun adherenceIsDoneOverDonePlusMissedExcludingSkips() {
        val rows = List(20) { occ(OccurrenceStatus.DONE) } + List(10) { occ(OccurrenceStatus.MISSED) }
        val s = summarise(rows, TODAY, S)
        assertEquals(20.0 / 30.0, s.adherence!!, 1e-6)
    }

    @Test fun ignoresSkippedInTheDenominator() {
        val withSkip = summarise(
            List(8) { occ(OccurrenceStatus.DONE) } + occ(OccurrenceStatus.SKIPPED), TODAY, S,
        )
        val withoutSkip = summarise(List(8) { occ(OccurrenceStatus.DONE) }, TODAY, S)
        assertEquals(withoutSkip.adherence, withSkip.adherence)
        assertEquals(9, withSkip.counts.elapsed)
    }

    @Test fun reportsSkippedCountSoDenominatorIsNeverHidden() {
        val s = summarise(
            List(8) { occ(OccurrenceStatus.DONE) } + occ(OccurrenceStatus.SKIPPED), TODAY, S,
        )
        assertEquals(1, s.counts.skipped)
        assertEquals(1.0 / 9.0, s.skipRate!!, 1e-6)
    }

    @Test fun adherenceIsNullNotZeroWhenNothingElapsed() {
        assertNull(summarise(listOf(occ(OccurrenceStatus.PENDING)), TODAY, S).adherence)
        assertNull(summarise(emptyList(), TODAY, S).adherence)
    }

    @Test fun adherenceIsZeroWhenEverythingMissed() {
        assertEquals(0.0, summarise(listOf(occ(OccurrenceStatus.MISSED)), TODAY, S).adherence!!, 0.0)
    }

    @Test fun derivesLatenessFromCompletedAt() {
        val late = summarise(
            listOf(
                occ(OccurrenceStatus.DONE, dueTime = "09:00", completedAt = "2026-09-30T11:00:00.000Z"),
                occ(OccurrenceStatus.DONE, dueTime = "09:00", completedAt = "2026-09-30T07:00:00.000Z"),
            ),
            TODAY, S,
        )
        assertEquals(1, late.late)
        assertEquals(0.5, late.lateRate!!, 1e-9)
    }

    @Test fun ignoresOccurrencesWithNoDueTimeForLateness() {
        val s = summarise(
            listOf(occ(OccurrenceStatus.DONE, completedAt = "2026-09-30T23:00:00.000Z")), TODAY, S,
        )
        assertEquals(0, s.late)
    }

    @Test fun countsRecentMissesOverTrailingWindows() {
        val s = summarise(
            listOf(
                occ(OccurrenceStatus.MISSED, scheduledDate = "2026-09-29"),
                occ(OccurrenceStatus.MISSED, scheduledDate = "2026-09-20"),
                occ(OccurrenceStatus.MISSED, scheduledDate = "2026-08-01"),
            ),
            TODAY, S,
        )
        assertEquals(1, s.behind.last7)
        assertEquals(2, s.behind.last30)
    }

    @Test fun countsConsecutiveCompletions() {
        val s = computeStreak(
            listOf(
                occ(OccurrenceStatus.DONE, scheduledDate = "2026-09-28"),
                occ(OccurrenceStatus.DONE, scheduledDate = "2026-09-29"),
                occ(OccurrenceStatus.DONE, scheduledDate = "2026-09-30"),
            ),
            TODAY,
        )
        assertEquals(3, s.current)
        assertEquals(3, s.best)
    }

    @Test fun streakBreaksOnAMiss() {
        val s = computeStreak(
            listOf(
                occ(OccurrenceStatus.DONE, scheduledDate = "2026-09-27"),
                occ(OccurrenceStatus.MISSED, scheduledDate = "2026-09-28"),
                occ(OccurrenceStatus.DONE, scheduledDate = "2026-09-29"),
            ),
            TODAY,
        )
        assertEquals(1, s.current)
        assertEquals(1, s.best)
    }

    @Test fun skippedIsNeutralNotABreak() {
        val s = computeStreak(
            listOf(
                occ(OccurrenceStatus.DONE, scheduledDate = "2026-09-27"),
                occ(OccurrenceStatus.SKIPPED, scheduledDate = "2026-09-28"),
                occ(OccurrenceStatus.DONE, scheduledDate = "2026-09-29"),
            ),
            TODAY,
        )
        assertEquals(2, s.current)
    }

    @Test fun remembersBestRunAfterBroken() {
        val s = computeStreak(
            listOf(
                occ(OccurrenceStatus.DONE, scheduledDate = "2026-09-21"),
                occ(OccurrenceStatus.DONE, scheduledDate = "2026-09-22"),
                occ(OccurrenceStatus.DONE, scheduledDate = "2026-09-23"),
                occ(OccurrenceStatus.DONE, scheduledDate = "2026-09-24"),
                occ(OccurrenceStatus.MISSED, scheduledDate = "2026-09-25"),
                occ(OccurrenceStatus.DONE, scheduledDate = "2026-09-26"),
            ),
            TODAY,
        )
        assertEquals(1, s.current)
        assertEquals(4, s.best)
        assertEquals("2026-09-21", s.longestRunStart)
    }

    @Test fun ignoresPendingRows() {
        val s = computeStreak(
            listOf(
                occ(OccurrenceStatus.DONE, scheduledDate = "2026-09-29"),
                occ(OccurrenceStatus.PENDING, scheduledDate = TODAY),
            ),
            TODAY,
        )
        assertEquals(1, s.current)
    }

    private fun reportRows(): List<Occurrence> =
        (1..6).map { occ(OccurrenceStatus.DONE, scheduledDate = "2026-09-0$it") } +
            listOf(
                occ(OccurrenceStatus.MISSED, scheduledDate = "2026-09-07"),
                occ(OccurrenceStatus.SKIPPED, scheduledDate = "2026-09-08"),
                occ(OccurrenceStatus.DONE, scheduledDate = "2026-10-01"),
            )

    @Test fun scopesEverythingToTheRequestedPeriod() {
        val report = buildReport(
            settings = S, today = TODAY, from = "2026-09-01", to = "2026-09-30",
            occurrences = reportRows(),
            rules = listOf(RuleSummaryRef("r1", "Workout", trackStreak = true)),
        )
        assertEquals(8, report.overall.counts.total)
        assertEquals(6, report.overall.counts.done)
        assertEquals(6.0 / 7.0, report.overall.adherence!!, 1e-6)
    }

    @Test fun includesStreaksOnlyForRulesThatOptIn() {
        val rows = reportRows()
        val withStreak = buildReport(
            S, TODAY, "2026-09-01", "2026-09-30", rows,
            listOf(RuleSummaryRef("r1", "Workout", trackStreak = true)),
        )
        val withoutStreak = buildReport(
            S, TODAY, "2026-09-01", "2026-09-30", rows,
            listOf(RuleSummaryRef("r1", "Workout", trackStreak = false)),
        )
        assertNotNull(withStreak.perRule[0].streak)
        assertNull(withoutStreak.perRule[0].streak)
    }

    @Test fun producesPerMonthTrendWithGapsNull() {
        val report = buildReport(
            S, TODAY, "2026-07-01", "2026-10-31", reportRows(),
            listOf(RuleSummaryRef("r1", "Workout", trackStreak = false)),
        )
        assertEquals(
            listOf("2026-07-01", "2026-08-01", "2026-09-01", "2026-10-01"),
            report.trend.map { it.bucket },
        )
        assertNull(report.trend[0].adherence)
        assertNull(report.trend[1].adherence)
        assertEquals(6.0 / 7.0, report.trend[2].adherence!!, 1e-6)
    }

    @Test fun choosesReadableTrendGranularityForTheRange() {
        assertEquals(TrendUnit.DAY, trendUnitFor("2026-09-24", "2026-09-30"))
        assertEquals(TrendUnit.WEEK, trendUnitFor("2026-09-01", "2026-09-30"))
        assertEquals(TrendUnit.MONTH, trendUnitFor("2026-07-01", "2026-09-30"))
    }

    @Test fun dailyTrendCoversEveryDayInAWeekIncludingEmptyDays() {
        val rows = listOf(
            occ(OccurrenceStatus.DONE, scheduledDate = "2026-09-28"),
            occ(OccurrenceStatus.MISSED, scheduledDate = "2026-09-30"),
        )
        val points = dailyTrend(rows, "2026-09-24", "2026-09-30")
        assertEquals(7, points.size)
        assertEquals("2026-09-24", points.first().bucket)
        assertEquals("2026-09-30", points.last().bucket)
        assertNull(points.first().adherence)
        assertEquals(1.0, points[4].adherence!!, 1e-9)
        assertEquals(0.0, points[6].adherence!!, 1e-9)
    }

    @Test fun weeklyTrendSpansMonthWithPartialFinalBucket() {
        val rows = listOf(
            occ(OccurrenceStatus.DONE, scheduledDate = "2026-09-01"),
            occ(OccurrenceStatus.MISSED, scheduledDate = "2026-09-07"),
            occ(OccurrenceStatus.DONE, scheduledDate = "2026-09-29"),
            occ(OccurrenceStatus.SKIPPED, scheduledDate = "2026-09-30"),
        )
        val points = weeklyTrend(rows, "2026-09-01", "2026-09-30")
        assertEquals(
            listOf("2026-09-01", "2026-09-08", "2026-09-15", "2026-09-22", "2026-09-29"),
            points.map { it.bucket },
        )
        assertEquals(0.5, points[0].adherence!!, 1e-9)
        assertNull(points[1].adherence)
        assertEquals(1.0, points[4].adherence!!, 1e-9)
        assertEquals(1, points[4].counts.skipped)
    }

    @Test fun buildReportUsesRangeAppropriateTrend() {
        val week = buildReport(
            S, TODAY, "2026-09-24", "2026-09-30", reportRows(),
            listOf(RuleSummaryRef("r1", "Workout", trackStreak = false)),
        )
        assertEquals(TrendUnit.DAY, week.trendUnit)
        assertEquals(7, week.trend.size)

        val month = buildReport(
            S, TODAY, "2026-09-01", "2026-09-30", reportRows(),
            listOf(RuleSummaryRef("r1", "Workout", trackStreak = false)),
        )
        assertEquals(TrendUnit.WEEK, month.trendUnit)
        assertEquals(5, month.trend.size)
    }

    @Test fun omitsRulesWithNoActivityInThePeriod() {
        val report = buildReport(
            S, TODAY, "2026-09-01", "2026-09-30", reportRows(),
            listOf(
                RuleSummaryRef("r1", "Workout", trackStreak = false),
                RuleSummaryRef("r2", "Nothing", trackStreak = true),
            ),
        )
        assertEquals(listOf("r1"), report.perRule.map { it.ruleId })
    }
}
