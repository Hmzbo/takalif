package app.takalif.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.takalif.core.OccurrenceStatus
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class YearReviewRepositoryTest {

    private var db: TakalifDatabase? = null

    @After
    fun tearDown() {
        db?.close()
    }

    @Test
    fun aggregatesRetainedLedgerRowsForTheYear() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val room = Room.inMemoryDatabaseBuilder(context, TakalifDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        db = room
        val now = Instant.parse("2026-09-30T12:00:00.000Z")
        val repo = TakalifRepository(room, clock = { now })
        runBlocking {
            repo.createRule(
                CreateRuleInput(
                    title = "Workout",
                    rrule = "FREQ=DAILY",
                    dtstartDate = "2026-09-01",
                    createdDate = "2026-09-01",
                ),
            )
            val today = repo.occurrencesOn("2026-09-30").single()
            repo.changeOccurrenceStatus(today.id, OccurrenceStatus.DONE)
            val review = repo.yearReview(2026)
            assertEquals(2026, review.year)
            assertEquals(1, review.overall.counts.done)
            assertNotNull(review.bestMonth)
            assertEquals(9, review.bestMonth?.month)
            assertEquals("Workout", review.mostConsistentRule?.title)
            assertEquals(1, review.mostConsistentRule?.summary?.counts?.done)
        }
    }
}
