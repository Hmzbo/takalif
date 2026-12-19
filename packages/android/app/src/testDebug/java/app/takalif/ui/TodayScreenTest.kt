package app.takalif.ui

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.takalif.core.OccurrenceStatus
import app.takalif.data.CreateRuleInput
import app.takalif.data.TakalifDatabase
import app.takalif.data.TakalifRepository
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant

/**
 * Compose UI test for Today: the core loop — see the day's task, tap a status
 * chip, and the repository records it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TodayScreenTest {

    @get:Rule
    val composeRule = createComposeRule()

    private var db: TakalifDatabase? = null

    @After
    fun tearDown() {
        db?.close()
    }

    private fun newRepo(): TakalifRepository {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val room = Room.inMemoryDatabaseBuilder(context, TakalifDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        db = room
        return TakalifRepository(room, clock = { Instant.parse("2026-09-30T12:00:00.000Z") })
    }

    @Test
    fun tappingDoneMarksTodayOccurrenceDone() {
        val repo = newRepo()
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
        var mutated = false
        composeRule.setContent {
            TakalifTheme(dynamicColor = false) {
                TodayScreen(
                    repo = repo,
                    refreshToken = 0,
                    date = "2026-09-30",
                    onDateChange = {},
                    onMutated = { mutated = true },
                    onNewTask = {},
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Workout").assertIsDisplayed()
        composeRule.onNodeWithText("Done").performClick()
        // onMutated fires only after the repo call (including its trailing
        // materialize) has finished, so nothing is still touching the database
        // when the test tears down.
        composeRule.waitUntil(5_000) { mutated }
        composeRule.waitForIdle()
        val occ = runBlocking { repo.occurrencesOn("2026-09-30").single() }
        assertEquals(OccurrenceStatus.DONE, occ.status)
    }
}
