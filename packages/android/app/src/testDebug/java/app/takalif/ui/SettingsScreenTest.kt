package app.takalif.ui

import android.content.Context
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.takalif.data.TakalifDatabase
import app.takalif.data.TakalifRepository
import kotlinx.coroutines.Dispatchers
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant

/**
 * Compose smoke test for Settings: the Reminders and Backup & export sections
 * render, and Send test explains that notifications must be allowed first
 * when the permission is missing (the Robolectric default).
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SettingsScreenTest {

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
    fun showsReminderAndBackupSections() {
        val repo = newRepo()
        composeRule.setContent {
            TakalifTheme(dynamicColor = false) {
                SettingsScreen(repo = repo, refreshToken = 0, onMutated = {})
            }
        }
        waitForText("General")
        val scrollable = composeRule.onNode(hasScrollAction())

        scrollable.performScrollToNode(hasText("Send test"))
        composeRule.onNodeWithText("Send test").performClick()
        waitForText("Allow notifications first.")
        composeRule.onNodeWithText("Allow notifications first.").assertExists()

        scrollable.performScrollToNode(hasText("Backup & export"))
        composeRule.onNodeWithText(
            "No backup yet — export one to keep your ledger safe.",
        ).assertExists()
        composeRule.onNodeWithText("Export backup (JSON)").assertExists()
        composeRule.onNodeWithText("Export ledger (CSV)").assertExists()
        composeRule.onNodeWithText("Export schedules (VTODO)").assertExists()
        composeRule.onNodeWithText("Restore from backup…").assertExists()

        scrollable.performScrollToNode(hasText("About"))
        composeRule.onNodeWithText("Licences").assertExists()
        composeRule.onNodeWithText("Reset preferences").assertExists()
    }
}
