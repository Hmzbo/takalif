package app.takalif.ui

import android.content.Context
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.takalif.core.CalendarKind
import app.takalif.core.OccurrenceStatus
import app.takalif.data.CreateRuleInput
import app.takalif.data.TakalifDatabase
import app.takalif.data.TakalifRepository
import java.time.Instant
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Compose coverage for the Phase 5 Stats, Calendar and rule-detail polish. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Phase5ScreensTest {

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
    fun statsShowsSummaryTableAndOpensRuleDetail() {
        val repo = newRepo()
        val rule = runBlocking {
            repo.createRule(
                CreateRuleInput(
                    title = "Workout",
                    rrule = "FREQ=DAILY",
                    dtstartDate = "2026-09-30",
                    createdDate = "2026-09-30",
                    trackStreak = true,
                ),
            )
        }
        runBlocking {
            val occ = repo.occurrencesOn("2026-09-30").single()
            repo.changeOccurrenceStatus(occ.id, OccurrenceStatus.DONE)
        }
        val opened = AtomicReference<String?>()
        composeRule.setContent {
            TakalifTheme(dynamicColor = false) {
                StatsScreen(repo = repo, refreshToken = 0, onOpenRule = { opened.set(it) })
            }
        }
        waitForText("Adherence")
        waitForText("Workout")
        waitForText("Trend")

        composeRule.onNodeWithText("View as table").performScrollTo().performClick()
        waitForText("Rate")
        waitForText("Missed")
        waitForText("Skipped")
        composeRule.onNodeWithText("Workout").performScrollTo().performClick()
        composeRule.waitUntilPumping("rule detail callback") { opened.get() == rule.id }
    }

    @Test
    fun ruleDetailShowsHeatmapStreakAndTable() {
        val repo = newRepo()
        val rule = runBlocking {
            repo.createRule(
                CreateRuleInput(
                    title = "Workout",
                    rrule = "FREQ=DAILY",
                    dtstartDate = "2026-09-28",
                    createdDate = "2026-09-28",
                    trackStreak = true,
                ),
            )
        }
        runBlocking {
            val today = repo.occurrencesOn("2026-09-30").single()
            repo.changeOccurrenceStatus(today.id, OccurrenceStatus.DONE)
        }
        val back = AtomicBoolean(false)
        composeRule.setContent {
            TakalifTheme(dynamicColor = false) {
                RuleDetailScreen(
                    repo = repo,
                    ruleId = rule.id,
                    refreshToken = 0,
                    onBack = { back.set(true) },
                )
            }
        }
        waitForText("Workout")
        waitForText("Current 1 · Best 1")
        val list = composeRule.onNodeWithTag("rule-detail-list")
        list.performScrollToNode(hasTestTag("rule-heatmap"))
        composeRule.onNodeWithTag("rule-heatmap").assertExists()
        composeRule.onNodeWithContentDescription("1 done, 2 missed", substring = true).assertExists()

        composeRule.onNodeWithText("View as table").performClick()
        waitForText("Occurrences")
        waitForText("Wed 30 Sep")
        composeRule.onNodeWithText("View heatmap").performClick()
        list.performScrollToNode(hasTestTag("rule-heatmap"))
        composeRule.onNodeWithTag("rule-heatmap").assertExists()

        list.performScrollToIndex(0)
        composeRule.onNodeWithContentDescription("Back").performClick()
        composeRule.waitUntilPumping("detail back") { back.get() }
    }

    @Test
    fun calendarWeekOverflowAndMonthDayCellOpenToday() {
        val repo = newRepo()
        runBlocking {
            repeat(5) { index ->
                repo.createRule(
                    CreateRuleInput(
                        title = "Task $index",
                        rrule = "FREQ=DAILY",
                        dtstartDate = "2026-09-30",
                        createdDate = "2026-09-30",
                    ),
                )
            }
        }
        val selected = AtomicReference<String?>()
        composeRule.setContent {
            TakalifTheme(dynamicColor = false) {
                CalendarScreen(
                    repo = repo,
                    refreshToken = 0,
                    onSelectDate = { selected.set(it) },
                )
            }
        }
        waitForText("+1 more")

        composeRule.onNodeWithText("Month").performClick()
        waitForText("Month")
        composeRule.onNodeWithContentDescription("Today, 30 Sep 2026", substring = true)
            .performScrollTo()
            .performClick()
        composeRule.waitUntilPumping("day selection") { selected.get() == "2026-09-30" }
        assertEquals("2026-09-30", selected.get())
        assertTrue(
            composeRule.onAllNodesWithText("Month")
                .fetchSemanticsNodes()
                .isNotEmpty(),
        )
    }

    @Test
    fun timeAwayDatesOpenRangePickerDialog() {
        val repo = newRepo()
        composeRule.setContent {
            TakalifTheme(dynamicColor = false) {
                SettingsScreen(repo = repo, refreshToken = 0, onMutated = {})
            }
        }
        waitForText("General")
        val scrollable = composeRule.onNode(hasScrollAction())
        scrollable.performScrollToNode(hasText("Time away dates"))
        composeRule.onNodeWithText("Time away dates").performClick()
        composeRule.waitUntilPumping("date range picker") {
            composeRule.onAllNodesWithText("OK").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("OK").assertExists()
    }

    @Test
    fun monthSelectsHijriCalendarChipInSettings() {
        val repo = newRepo()
        composeRule.setContent {
            TakalifTheme(dynamicColor = false) {
                SettingsScreen(repo = repo, refreshToken = 0, onMutated = {})
            }
        }
        waitForText("General")
        composeRule.onNodeWithText("Hijri · civil").performScrollTo().performClick()
        composeRule.waitUntilPumping("calendar autosave") {
            runBlocking { repo.settings().defaultCalendar == CalendarKind.ISLAMIC_CIVIL }
        }
    }
}
