package app.takalif.ui

import android.content.Context
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.takalif.core.CalendarKind
import app.takalif.data.CreateRuleInput
import app.takalif.data.TakalifDatabase
import app.takalif.data.TakalifRepository
import java.time.Instant
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Compose tests for the task form and task list: the schedule builder explains
 * monthly anchors and ends in plain language, previews next dates, and shows a
 * ledger-change preview before applying an edit.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TasksScreenTest {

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
    fun builderSupportsNthWeekdayLastDayEndsAndNextOccurrences() {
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

        composeRule.onNodeWithText("Monthly").performScrollTo().performClick()
        composeRule.onNodeWithText("Nth weekday").performScrollTo().performClick()
        composeRule.onNodeWithText("Second").performScrollTo().performClick()
        composeRule.onNodeWithText("Tue").performScrollTo().performClick()
        waitForText("Every month · second Tuesday")
        // The live preview uses the single core expander.
        composeRule.onNodeWithText("13 Oct 2026 · 10 Nov 2026 · 8 Dec 2026")
            .performScrollTo()
            .assertExists()

        composeRule.onNodeWithText("Last day").performScrollTo().performClick()
        waitForText("Every month · last day")

        composeRule.onNodeWithText("On date").performScrollTo().performClick()
        waitForText("Every month · last day · until 30 September 2027")
        composeRule.onNodeWithText("30 Sep 2027").performScrollTo().assertExists()

        composeRule.onNodeWithText("After N times").performScrollTo().performClick()
        waitForText("Every month · last day · 10 times")
        composeRule.onNodeWithContentDescription("Increase occurrence count")
            .performScrollTo()
            .performClick()
        waitForText("Every month · last day · 11 times")
    }

    @Test
    fun editingScheduleShowsLedgerPreviewBeforeSaving() {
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
        val saved = AtomicBoolean(false)
        composeRule.setContent {
            TakalifTheme(dynamicColor = false) {
                TaskFormScreen(
                    repo = repo,
                    rule = rule,
                    today = "2026-09-30",
                    defaultCalendar = CalendarKind.GREGORIAN,
                    onSaved = { saved.set(true) },
                    onCancel = {},
                )
            }
        }
        waitForText("Edit task")

        composeRule.onNodeWithText("Weekdays").performScrollTo().performClick()
        composeRule.onNodeWithText("Save changes").performScrollTo().performClick()
        waitForText("Schedule change preview")
        waitForText("Withdraws 4 pending occurrences")
        assertFalse(saved.get())

        // ModalBottomSheet lives in its own dialog window, which Robolectric's
        // pointer input does not route to; invoke the semantics click directly.
        composeRule.onNodeWithText("Keep editing")
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitUntilPumping("preview sheet dismissal") {
            composeRule.onAllNodesWithText("Schedule change preview").fetchSemanticsNodes().isEmpty()
        }
        assertFalse(saved.get())

        composeRule.onNodeWithText("Save changes").performScrollTo().performClick()
        waitForText("Schedule change preview")
        composeRule.onNodeWithText("Apply change")
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitUntilPumping("save completion") { saved.get() }
        composeRule.waitForIdle()

        val updated = runBlocking { repo.rules(includeArchived = true).single { it.id == rule.id } }
        assertEquals("FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR", updated.rrule)
        assertEquals(2, runBlocking { repo.versions().count { it.ruleId == rule.id } })
    }

    @Test
    fun timeQuickPicksSelectCommonTimes() {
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
        composeRule.onNodeWithTag("quick-due-09:00").performScrollTo().performClick()
        composeRule.onNodeWithTag("quick-due-09:00").assertIsSelected()
        composeRule.onNodeWithTag("quick-remind-18:00").performScrollTo().performClick()
        composeRule.onNodeWithTag("quick-remind-18:00").assertIsSelected()
    }

    @Test
    fun tasksOverflowCanDuplicatePauseAndResume() {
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
        val refreshToken = mutableIntStateOf(0)
        val mutations = AtomicInteger(0)
        composeRule.setContent {
            TakalifTheme(dynamicColor = false) {
                TasksScreen(
                    repo = repo,
                    refreshToken = refreshToken.intValue,
                    onMutated = {
                        mutations.incrementAndGet()
                        refreshToken.intValue += 1
                    },
                )
            }
        }
        waitForText("Workout")

        composeRule.onNodeWithContentDescription("More actions for Workout").performClick()
        composeRule.onNodeWithText("Duplicate").performClick()
        waitForText("Copy of Workout")
        assertTrue(mutations.get() >= 1)

        composeRule.onNodeWithContentDescription("More actions for Workout").performClick()
        composeRule.onNodeWithText("Pause").performClick()
        waitForText("Paused · not generating")
        composeRule.waitUntilPumping("pause persisted") {
            runCatching {
                runBlocking {
                    repo.rules(includeArchived = true).single { it.title == "Workout" }.paused
                }
            }.getOrDefault(false)
        }

        composeRule.onNodeWithContentDescription("More actions for Workout").performClick()
        composeRule.onNodeWithText("Resume").performClick()
        composeRule.waitUntilPumping("resume persisted") {
            runCatching {
                runBlocking {
                    !repo.rules(includeArchived = true).single { it.title == "Workout" }.paused
                }
            }.getOrDefault(false)
        }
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
