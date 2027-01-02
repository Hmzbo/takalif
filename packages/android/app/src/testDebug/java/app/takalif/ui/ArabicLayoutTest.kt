package app.takalif.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Compose layout direction must mirror under an Arabic configuration. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "ar-rSA")
class ArabicLayoutTest {

    @get:Rule
    val composeRule = createComposeRule(Dispatchers.Main)

    @Test
    fun arabicThemeProvidesRtlLayoutDirectionAndMirrorsRows() {
        var direction: LayoutDirection? = null
        composeRule.setContent {
            TakalifTheme(dynamicColor = false) {
                direction = LocalLayoutDirection.current
                Row(Modifier.fillMaxWidth()) {
                    Text("الأول", modifier = Modifier.testTag("first"))
                    Text("الثاني", modifier = Modifier.testTag("second"))
                }
            }
        }
        composeRule.waitForIdle()
        assertEquals(LayoutDirection.Rtl, direction)
        val first = composeRule.onNodeWithTag("first").fetchSemanticsNode().boundsInRoot
        val second = composeRule.onNodeWithTag("second").fetchSemanticsNode().boundsInRoot
        assertTrue(
            "first row item should sit to the right of the second in RTL",
            first.left > second.left,
        )
    }

    @Test
    @Config(qualifiers = "en-rUS")
    fun englishThemeProvidesLtrLayoutDirection() {
        var direction: LayoutDirection? = null
        composeRule.setContent {
            TakalifTheme(dynamicColor = false) {
                direction = LocalLayoutDirection.current
                Row(Modifier.fillMaxWidth()) {
                    Text("First", modifier = Modifier.testTag("first"))
                    Text("Second", modifier = Modifier.testTag("second"))
                }
            }
        }
        composeRule.waitForIdle()
        assertEquals(LayoutDirection.Ltr, direction)
        val first = composeRule.onNodeWithTag("first").fetchSemanticsNode().boundsInRoot
        val second = composeRule.onNodeWithTag("second").fetchSemanticsNode().boundsInRoot
        assertTrue(first.left < second.left)
    }
}
