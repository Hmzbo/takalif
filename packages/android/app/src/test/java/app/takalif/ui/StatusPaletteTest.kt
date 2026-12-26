package app.takalif.ui

import androidx.compose.ui.graphics.Color
import app.takalif.core.OccurrenceStatus
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

/** Locks the semantic status palette to accessible contrast ratios. */
class StatusPaletteTest {

    @Test
    fun lightStatusColorsMeetContrastOnBackgroundAndSelectedTint() {
        verify(
            palette = LightStatusPalette,
            background = Color(0xFFF6FAF8),
            theme = "light",
        )
    }

    @Test
    fun darkStatusColorsMeetContrastOnBackgroundAndSelectedTint() {
        verify(
            palette = DarkStatusPalette,
            background = Color(0xFF101513),
            theme = "dark",
        )
    }

    private fun verify(palette: StatusPalette, background: Color, theme: String) {
        val all = listOf(
            OccurrenceStatus.DONE to palette.done,
            OccurrenceStatus.MISSED to palette.missed,
            OccurrenceStatus.SKIPPED to palette.skipped,
            OccurrenceStatus.PENDING to palette.pending,
        )
        for ((status, color) in all) {
            val onBackground = contrast(color, background)
            assertTrue(
                "$theme ${status.name} on background: %.2f:1".format(onBackground),
                onBackground >= 4.5,
            )
            val tint = blend(color, background, 0.16f)
            val onTint = contrast(color, tint)
            assertTrue(
                "$theme ${status.name} on selected tint: %.2f:1".format(onTint),
                onTint >= 4.5,
            )
        }
    }

    private fun blend(foreground: Color, background: Color, alpha: Float): Color = Color(
        red = foreground.red * alpha + background.red * (1f - alpha),
        green = foreground.green * alpha + background.green * (1f - alpha),
        blue = foreground.blue * alpha + background.blue * (1f - alpha),
        alpha = 1f,
    )

    private fun contrast(a: Color, b: Color): Double {
        val la = luminance(a)
        val lb = luminance(b)
        return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
    }

    private fun luminance(color: Color): Double {
        fun channel(value: Float): Double {
            val c = value.toDouble()
            return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(color.red) +
            0.7152 * channel(color.green) +
            0.0722 * channel(color.blue)
    }
}
