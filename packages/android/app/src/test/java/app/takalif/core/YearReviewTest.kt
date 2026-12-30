package app.takalif.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class YearReviewTest {

    private val utc = Settings(timezone = "UTC")

    private fun occ(
        id: String,
        date: String,
        status: OccurrenceStatus,
        ruleId: String = "r1",
    ) = Occurrence(
        id = id,
        ruleId = ruleId,
        ruleVersion = 1,
        scheduledDate = date,
        status = status,
    )

    @Test
    fun summarisesBestToughestMonthAndMostConsistentRule() {
        val occurrences = listOf(
            occ("jan-done", "2026-01-05", OccurrenceStatus.DONE, "r1"),
            occ("jan-miss", "2026-01-06", OccurrenceStatus.MISSED, "r1"),
            occ("feb-done-1", "2026-02-05", OccurrenceStatus.DONE, "r1"),
            occ("feb-done-2", "2026-02-06", OccurrenceStatus.DONE, "r1"),
            occ("mar-miss-1", "2026-03-05", OccurrenceStatus.MISSED, "r1"),
            occ("mar-miss-2", "2026-03-06", OccurrenceStatus.MISSED, "r1"),
            occ("mar-skip", "2026-03-07", OccurrenceStatus.SKIPPED, "r1"),
            occ("apr-done", "2026-04-05", OccurrenceStatus.DONE, "r2"),
            occ("may-done", "2026-05-05", OccurrenceStatus.DONE, "r2"),
            // Previous year is excluded.
            occ("old", "2025-12-31", OccurrenceStatus.DONE, "r2"),
        )
        val review = buildYearReview(
            settings = utc,
            today = "2026-12-31",
            year = 2026,
            occurrences = occurrences,
            rules = listOf(
                RuleSummaryRef("r1", "Gym", false),
                RuleSummaryRef("r2", "Read", false),
            ),
        )
        assertEquals(2026, review.year)
        assertEquals(5, review.overall.counts.done)
        assertEquals(3, review.overall.counts.missed)
        assertEquals(1, review.overall.counts.skipped)
        assertEquals(2, review.bestMonth?.month)
        assertEquals(1.0, review.bestMonth?.adherence)
        assertEquals(3, review.toughestMonth?.month)
        assertEquals(2, review.toughestMonth?.counts?.missed)
        assertEquals("Read", review.mostConsistentRule?.title)
        assertEquals(1.0, review.mostConsistentRule?.summary?.adherence)
        assertNull(review.months[11].adherence)
    }

    @Test
    fun emptyYearHasNoFakeZeroPercent() {
        val review = buildYearReview(utc, "2026-06-01", 2026, emptyList(), emptyList())
        assertNull(review.overall.adherence)
        assertNull(review.bestMonth)
        assertNull(review.toughestMonth)
        assertNull(review.mostConsistentRule)
        assertNotNull(review.months)
        assertEquals(12, review.months.size)
        review.months.forEach { assertNull(it.adherence) }
    }
}
