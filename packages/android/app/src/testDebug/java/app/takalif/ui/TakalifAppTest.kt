package app.takalif.ui

import android.content.Context
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.takalif.data.CreateRuleInput
import app.takalif.data.TakalifDatabase
import app.takalif.data.TakalifRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant

/**
 * App-shell tests: Today's New task button opens the form directly in one tap,
 * and swiping the pager keeps the bottom navigation in sync.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TakalifAppTest {

    private val composeRule = createComposeRule(Dispatchers.Main)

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

    private fun waitForText(text: String) = composeRule.waitForText(text)

    private fun waitForTabSelected(tab: Tab) {
        composeRule.waitUntilPumping("tab ${tab.name}") {
            runCatching {
                composeRule.onNodeWithTag("nav-${tab.name.lowercase()}").assertIsSelected()
            }.isSuccess
        }
    }

    @Test
    fun todayNewTaskOpensTheFormDirectlyAndBackReturnsToToday() {
        val viewModel = TakalifViewModel(newRepo())
        composeRule.setContent {
            TakalifTheme(dynamicColor = false) {
                TakalifApp(viewModel = viewModel, deviceTimeZone = "UTC")
            }
        }
        waitForText("New task")
        composeRule.onNodeWithText("New task").performScrollTo().performClick()

        waitForText("Create task")
        // Full-screen form hides the bottom navigation (no bounce through Tasks).
        assertTrue(composeRule.onAllNodesWithText("Stats").fetchSemanticsNodes().isEmpty())

        composeRule.onNodeWithContentDescription("Back").performClick()
        composeRule.waitUntilPumping("Today after closing the form") {
            composeRule.onAllNodesWithText("Stats").fetchSemanticsNodes().isNotEmpty() &&
                composeRule.onAllNodesWithText("New task").fetchSemanticsNodes().isNotEmpty()
        }
        waitForTabSelected(Tab.TODAY)
    }

    @Test
    fun swipingBetweenPagesKeepsTheBottomBarInSync() {
        val viewModel = TakalifViewModel(newRepo())
        composeRule.setContent {
            TakalifTheme(dynamicColor = false) {
                TakalifApp(viewModel = viewModel, deviceTimeZone = "UTC")
            }
        }
        waitForTabSelected(Tab.TODAY)
        waitForText("New task")

        composeRule.onRoot().performTouchInput { swipeLeft() }
        waitForTabSelected(Tab.CALENDAR)

        composeRule.onNodeWithTag("nav-today").performClick()
        waitForTabSelected(Tab.TODAY)
    }

    @Test
    fun switchingAcrossMultipleTabsKeepsPageStateAndSelectedTab() {
        val viewModel = TakalifViewModel(newRepo())
        composeRule.setContent {
            TakalifTheme(dynamicColor = false) {
                TakalifApp(viewModel = viewModel, deviceTimeZone = "UTC")
            }
        }
        waitForTabSelected(Tab.TODAY)
        waitForText("New task")

        composeRule.onNodeWithTag("nav-calendar").performClick()
        waitForTabSelected(Tab.CALENDAR)
        waitForText("Month")
        composeRule.onNodeWithText("Month").performClick()
        composeRule.waitUntilPumping("calendar month mode") {
            runCatching { composeRule.onNodeWithText("Month").assertIsSelected() }.isSuccess
        }

        composeRule.onNodeWithTag("nav-stats").performClick()
        waitForTabSelected(Tab.STATS)
        waitForText("Adherence")

        composeRule.onNodeWithTag("nav-settings").performClick()
        waitForTabSelected(Tab.SETTINGS)
        waitForText("General")

        composeRule.onNodeWithTag("nav-today").performClick()
        waitForTabSelected(Tab.TODAY)
        waitForText("New task")

        // Returning to Calendar restores its saved month mode.
        composeRule.onNodeWithTag("nav-calendar").performClick()
        waitForTabSelected(Tab.CALENDAR)
        composeRule.waitUntilPumping("calendar month mode restored") {
            runCatching { composeRule.onNodeWithText("Month").assertIsSelected() }.isSuccess
        }
    }

    @Test
    fun statsRuleOpensDetailOverlayAndBackReturnsToStats() {
        val repo = newRepo()
        val rule = runBlocking {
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
        composeRule.setContent {
            TakalifTheme(dynamicColor = false) {
                TakalifApp(viewModel = viewModel, deviceTimeZone = "UTC")
            }
        }
        waitForTabSelected(Tab.TODAY)
        composeRule.onNodeWithTag("nav-stats").performClick()
        waitForText("Adherence")
        waitForText("Workout")
        composeRule.onNodeWithTag("stat-card-${rule.id}")
            .performScrollTo()
            .performClick()
        composeRule.waitUntilPumping("detail overlay") {
            composeRule.onAllNodesWithContentDescription("Back").fetchSemanticsNodes().isNotEmpty()
        }
        assertTrue(composeRule.onAllNodesWithTag("nav-today").fetchSemanticsNodes().isEmpty())
        composeRule.onNodeWithContentDescription("Back").performClick()
        waitForTabSelected(Tab.STATS)
        composeRule.waitUntilPumping("bottom bar returns") {
            composeRule.onAllNodesWithTag("nav-today").fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun templateChipOpensTheTaskFormPrefilled() {
        val viewModel = TakalifViewModel(newRepo())
        composeRule.setContent {
            TakalifTheme(dynamicColor = false) {
                TakalifApp(viewModel = viewModel, deviceTimeZone = "UTC")
            }
        }
        waitForText("Workout · Mon, Wed, Fri")
        composeRule.onNodeWithText("Workout · Mon, Wed, Fri").performScrollTo().performClick()
        waitForText("Create task")
        composeRule.onNodeWithText("Weekly").performScrollTo().assertIsSelected()
    }
}
