package app.takalif.ui

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.takalif.core.Dates
import app.takalif.data.CreateRuleInput
import app.takalif.data.TakalifDatabase
import app.takalif.data.TakalifRepository
import java.time.Instant
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Startup preloads the pager screen cache so tab switches paint immediately. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ScreenCachePreloadTest {

    private var db: TakalifDatabase? = null

    @After
    fun tearDown() {
        db?.close()
    }

    @Test
    fun startPreloadsTodayWeekStatsAndSharedState() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val room = Room.inMemoryDatabaseBuilder(context, TakalifDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        db = room
        val repo = TakalifRepository(room, clock = { Instant.parse("2026-09-30T12:00:00.000Z") })
        runBlocking {
            repo.createRule(
                CreateRuleInput(
                    title = "Workout",
                    rrule = "FREQ=DAILY",
                    dtstartDate = "2026-09-30",
                    createdDate = "2026-09-30",
                ),
            )
        }
        val viewModel = TakalifViewModel(repo)
        runBlocking { viewModel.start("UTC", WeekStart.MONDAY) }

        val cache = viewModel.screenCache
        assertEquals(0, cache.appRevision)
        assertEquals("2026-09-30", cache.appToday)
        assertNotNull(cache.appSettings)
        assertEquals(1, cache.appRules?.size)
        assertTrue(cache.todayCacheValid)
        assertNotNull(cache.todaySnapshot)
        assertEquals("2026-09-30", cache.todaySnapshot?.today)
        val weekFrom = weekStart("2026-09-30")
        val weekTo = Dates.addDays(weekFrom, 6)
        assertNotNull(cache.cachedOccurrences(weekFrom, weekTo, 0))
        assertEquals(StatsRange.MONTH, cache.statsRange)
        assertEquals(0, cache.statsRevision)
        assertNotNull(cache.statsReport)
        assertTrue(viewModel.state.value.ready)
    }
}
