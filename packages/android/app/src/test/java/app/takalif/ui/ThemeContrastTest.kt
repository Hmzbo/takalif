package app.takalif.ui

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

/** Locks the Quiet Ledger brand palette to WCAG AA contrast in both themes. */
class ThemeContrastTest {

    @Test
    fun lightBrandPaletteMeetsContrast() {
        verify("light", LightColors)
    }

    @Test
    fun darkBrandPaletteMeetsContrast() {
        verify("dark", DarkColors)
    }

    private fun verify(theme: String, scheme: ColorScheme) {
        val pairs = listOf(
            "primary/onPrimary" to (scheme.primary to scheme.onPrimary),
            "primaryContainer/onPrimaryContainer" to
                (scheme.primaryContainer to scheme.onPrimaryContainer),
            "secondary/onSecondary" to (scheme.secondary to scheme.onSecondary),
            "secondaryContainer/onSecondaryContainer" to
                (scheme.secondaryContainer to scheme.onSecondaryContainer),
            "tertiary/onTertiary" to (scheme.tertiary to scheme.onTertiary),
            "tertiaryContainer/onTertiaryContainer" to
                (scheme.tertiaryContainer to scheme.onTertiaryContainer),
            "background/onBackground" to (scheme.background to scheme.onBackground),
            "surface/onSurface" to (scheme.surface to scheme.onSurface),
            "surfaceContainer/onSurface" to (scheme.surfaceContainer to scheme.onSurface),
            "error/onError" to (scheme.error to scheme.onError),
            "errorContainer/onErrorContainer" to
                (scheme.errorContainer to scheme.onErrorContainer),
        )
        for ((name, colors) in pairs) {
            val ratio = contrast(colors.first, colors.second)
            assertTrue(
                "$theme $name contrast %.2f:1".format(ratio),
                ratio >= 4.5,
            )
        }
    }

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
