package app.takalif.ui

import android.content.Context
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.takalif.core.CalendarKind
import app.takalif.data.TakalifDatabase
import app.takalif.data.TakalifRepository
import java.time.Instant
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Natural-language quick add creates a real rule through the repository. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class QuickAddFieldTest {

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

    @Test
    fun parsesPhraseAndCreatesRuleInDefaultCalendar() {
        val repo = newRepo()
        val created = AtomicBoolean(false)
        composeRule.setContent {
            TakalifTheme(dynamicColor = false) {
                QuickAddField(
                    repo = repo,
                    today = "2026-09-30",
                    defaultCalendar = CalendarKind.ISLAMIC_UMALQURA,
                    onCreated = { created.set(true) },
                )
            }
        }
        composeRule.onNodeWithTag("quick-add-input").performTextInput("Gym Mon Wed Fri")
        composeRule.onNodeWithTag("quick-add-submit").performClick()
        composeRule.waitUntilPumping("quick add creation") { created.get() }

        val rule = runBlocking { repo.rules().single() }
        assertEquals("Gym", rule.title)
        assertEquals("FREQ=WEEKLY;BYDAY=MO,WE,FR", rule.rrule)
        assertEquals(CalendarKind.ISLAMIC_UMALQURA, rule.calendar)
        assertEquals("2026-09-30", rule.dtstartDate)
        assertEquals("2026-09-30", rule.createdDate.toString())
    }

    @Test
    fun unrecognisedPhraseShowsErrorAndCreatesNothing() {
        val repo = newRepo()
        composeRule.setContent {
            TakalifTheme(dynamicColor = false) {
                QuickAddField(
                    repo = repo,
                    today = "2026-09-30",
                    defaultCalendar = CalendarKind.GREGORIAN,
                    onCreated = {},
                )
            }
        }
        composeRule.onNodeWithTag("quick-add-input").performTextInput("Buy milk")
        composeRule.onNodeWithTag("quick-add-submit").performClick()
        composeRule.waitUntilPumping("quick add error") {
            composeRule.onAllNodesWithText("Could not understand", substring = true)
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        assertTrue(runBlocking { repo.rules().isEmpty() })
    }
}
