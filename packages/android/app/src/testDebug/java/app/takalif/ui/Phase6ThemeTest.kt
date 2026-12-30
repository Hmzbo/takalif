package app.takalif.ui

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.takalif.core.CalendarKind
import app.takalif.data.CreateRuleInput
import app.takalif.data.TakalifDatabase
import app.takalif.data.TakalifRepository
import java.time.Instant
import java.util.concurrent.atomic.AtomicReference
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
 * Phase 6 theme configuration smoke tests: brand/dynamic themes, dark mode,
 * RTL with 200% font scale, the persisted appearance preference and the
 * >=840dp navigation rail + list-detail layout.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Phase6ThemeTest {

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
    fun dynamicColorPreferencePersists() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        setDynamicColorEnabled(context, false)
        assertFalse(isDynamicColorEnabled(context))
        setDynamicColorEnabled(context, true)
        assertTrue(isDynamicColorEnabled(context))
        setDynamicColorEnabled(context, false)
    }

    @Test
    fun appearanceSettingSwitchesBetweenBrandAndDynamic() {
        val repo = newRepo()
        val dynamic = mutableStateOf(false)
        composeRule.setContent {
            TakalifTheme(dynamicColor = false) {
                SettingsScreen(
                    repo = repo,
                    refreshToken = 0,
                    onMutated = {},
                    dynamicColor = dynamic.value,
                    onDynamicColorChange = { dynamic.value = it },
                )
            }
        }
        waitForText("General")
        val scrollable = composeRule.onNode(hasScrollAction())
        scrollable.performScrollToNode(hasText("Appearance"))
        composeRule.onNodeWithText("Dynamic colour").performClick()
        composeRule.waitUntilPumping("dynamic selected") { dynamic.value }
        composeRule.onNodeWithText("Brand palette").performClick()
        composeRule.waitUntilPumping("brand selected") { !dynamic.value }
    }

    @Test
    fun brandThemeExposesBrandColorsInLightMode() {
        val primary = AtomicReference<Color>()
        composeRule.setContent {
            TakalifTheme(dynamicColor = false) {
                primary.set(MaterialTheme.colorScheme.primary)
                Box(Modifier.fillMaxSize().testTag("theme-root"))
            }
        }
        composeRule.waitForIdle()
        assertEquals(LightColors.primary, primary.get())
        composeRule.onNodeWithTag("theme-root").assertExists()
    }

    @Test
    @Config(sdk = [34], qualifiers = "night")
    fun darkThemeUsesDarkBrandColors() {
        val primary = AtomicReference<Color>()
        composeRule.setContent {
            TakalifTheme(dynamicColor = false) {
                primary.set(MaterialTheme.colorScheme.primary)
                Text("Dark theme")
            }
        }
        waitForText("Dark theme")
        assertEquals(DarkColors.primary, primary.get())
    }

    @Test
    fun dynamicColorThemeRendersOnAndroid12() {
        composeRule.setContent {
            TakalifTheme(dynamicColor = true) {
                Text("Dynamic theme")
            }
        }
        waitForText("Dynamic theme")
    }

    @Test
    fun rtlAndLargeFontRenderToday() {
        val repo = newRepo()
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(
                androidx.compose.ui.platform.LocalLayoutDirection provides LayoutDirection.Rtl,
                LocalDensity provides Density(density.density, fontScale = 2f),
            ) {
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
        }
        waitForText("Today")
        composeRule.onNodeWithText("Today").assertExists()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w900dp-h1200dp")
    fun expandedWidthUsesNavigationRailAndSideBySideDetail() {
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
        composeRule.onNodeWithTag("stat-card-${rule.id}").performClick()
        composeRule.waitUntilPumping("side-by-side detail") {
            composeRule.onAllNodesWithTag("rule-detail-list").fetchSemanticsNodes().isNotEmpty()
        }
        // The task list and navigation rail stay visible beside the detail pane.
        composeRule.onNodeWithTag("stat-card-${rule.id}").assertExists()
        composeRule.onNodeWithTag("nav-today").assertExists()
        assertTrue(
            composeRule.onAllNodesWithContentDescription("Back").fetchSemanticsNodes().isEmpty(),
        )
    }
}
