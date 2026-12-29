package app.takalif.ui

import android.content.Context
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.takalif.core.CalendarKind
import app.takalif.data.TakalifDatabase
import app.takalif.data.TakalifRepository
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant

/**
 * Compose test for the task form: the schedule builder describes weekly and
 * monthly rules in plain language without writing an RRULE by hand.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TasksScreenTest {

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

    private fun waitForText(text: String) {
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun builderShowsWeeklyAndMonthlySchedulesInPlainLanguage() {
        val repo = newRepo()
        composeRule.setContent {
            TakalifTheme(dynamicColor = false) {
                TaskFormScreen(
                    repo = repo,
                    rule = null,
                    today = "2026-09-30",
                    defaultCalendar = CalendarKind.GREGORIAN,
                    onSaved = {},
                    onCancel = {},
                )
            }
        }
        waitForText("Every day")

        // Weekly on Monday and Friday: nothing is preselected, so the days
        // the user taps are exactly the days selected.
        composeRule.onNodeWithText("Weekly").performScrollTo().performClick()
        composeRule.onNodeWithText("Mon").performScrollTo().performClick()
        composeRule.onNodeWithText("Fri").performScrollTo().performClick()
        waitForText("Every week · Mon, Fri")

        // Monthly on the 12th, 13th and 14th, skipping December.
        composeRule.onNodeWithText("Monthly").performScrollTo().performClick()
        composeRule.onNodeWithText("12").performScrollTo().performClick()
        composeRule.onNodeWithText("13").performScrollTo().performClick()
        composeRule.onNodeWithText("14").performScrollTo().performClick()
        composeRule.onNodeWithText("Except these").performScrollTo().performClick()
        composeRule.onNodeWithText("December").performScrollTo().performClick()
        waitForText("Every month · 12th, 13th, 14th · except December")
    }

    @Test
    fun newTaskUsesTheDefaultCalendarFromSettings() {
        val repo = newRepo()
        runBlocking {
            repo.updateSettings(
                repo.settings().copy(defaultCalendar = CalendarKind.ISLAMIC_UMALQURA),
            )
        }
        composeRule.setContent {
            TakalifTheme(dynamicColor = false) {
                TaskFormScreen(
                    repo = repo,
                    rule = null,
                    today = "2026-09-30",
                    defaultCalendar = CalendarKind.ISLAMIC_UMALQURA,
                    onSaved = {},
                    onCancel = {},
                )
            }
        }
        waitForText("Every day")
        composeRule.onNodeWithText("Hijri · Umm al-Qura")
            .performScrollTo()
            .assertIsSelected()
    }
}
