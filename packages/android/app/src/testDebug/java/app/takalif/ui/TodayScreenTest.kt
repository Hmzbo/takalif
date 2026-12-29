package app.takalif.ui

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.takalif.core.OccurrenceStatus
import app.takalif.data.CreateRuleInput
import app.takalif.data.TakalifDatabase
import app.takalif.data.TakalifRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Compose UI test for Today: the core loop — see the day's task, tap a status
 * chip, and the repository records it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TodayScreenTest {

    private val composeRule = createComposeRule()

    private var db: TakalifDatabase? = null

    @get:Rule
    val rules = composeRuleWithDatabase(composeRule) { db }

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
        val mutated = AtomicBoolean(false)
        composeRule.setContent {
            TakalifTheme(dynamicColor = false) {
                TodayScreen(
                    repo = repo,
                    refreshToken = 0,
                    date = "2026-09-30",
                    onDateChange = {},
                    onMutated = { mutated.set(true) },
                    onNewTask = {},
                )
            }
        }
        // The initial load runs in a LaunchedEffect on Room's query executor,
        // which waitForIdle() does not track; wait for the card to render.
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("Workout").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Workout").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Mark Workout done").performClick()
        // onMutated fires only after the repo call (including its trailing
        // materialize) has finished, so nothing is still touching the database
        // when the test tears down.
        composeRule.waitUntil(5_000) { mutated.get() }
        composeRule.waitForIdle()
        val occ = runBlocking { repo.occurrencesOn("2026-09-30").single() }
        assertEquals(OccurrenceStatus.DONE, occ.status)
    }

    @Test
    fun emptyFirstRunShowsTemplatesAndNewTaskButton() {
        val repo = newRepo()
        composeRule.setContent {
            TakalifTheme(dynamicColor = false) {
                TodayScreen(
                    repo = repo,
                    refreshToken = 0,
                    date = "2026-09-30",
                    onDateChange = {},
                    onMutated = {},
                    onNewTask = {},
                )
            }
        }
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("New task").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("Start with a template").assertExists()
        composeRule.onNodeWithText("Workout · Mon, Wed, Fri").assertExists()
    }
}
