package app.takalif.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private val BrandGreen = Color(0xFF0E7C5B)
private val BrandGreenLight = Color(0xFF6FCF97)

private val LightColors = lightColorScheme(
    primary = BrandGreen,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFB7F2D8),
    onPrimaryContainer = Color(0xFF002114),
    secondary = Color(0xFF4B6358),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFCDE9DB),
    onSecondaryContainer = Color(0xFF072018),
    background = Color(0xFFF6FAF8),
    onBackground = Color(0xFF171D1A),
    surface = Color(0xFFF6FAF8),
    onSurface = Color(0xFF171D1A),
    surfaceVariant = Color(0xFFDBE5DF),
    onSurfaceVariant = Color(0xFF3F4944),
    outline = Color(0xFF6F7973),
    outlineVariant = Color(0xFFBFC9C3),
)

private val DarkColors = darkColorScheme(
    primary = BrandGreenLight,
    onPrimary = Color(0xFF003825),
    primaryContainer = Color(0xFF00513A),
    onPrimaryContainer = Color(0xFFB7F2D8),
    secondary = Color(0xFFB1CCC0),
    onSecondary = Color(0xFF1C352C),
    secondaryContainer = Color(0xFF334B42),
    onSecondaryContainer = Color(0xFFCDE9DB),
    background = Color(0xFF101513),
    onBackground = Color(0xFFDFE4DF),
    surface = Color(0xFF101513),
    onSurface = Color(0xFFDFE4DF),
    surfaceVariant = Color(0xFF3F4944),
    onSurfaceVariant = Color(0xFFBFC9C3),
    outline = Color(0xFF89938D),
    outlineVariant = Color(0xFF3F4944),
)

/**
 * Semantic status colours used by chips, glyphs and calendar markers.
 *
 * Every tone is chosen to meet WCAG contrast on the matching theme background
 * and on the 16% selected-chip tint (>= 4.5:1 in practice; locked by
 * StatusPaletteTest). Shapes/labels always accompany colour.
 */
data class StatusPalette(
    val done: Color,
    val missed: Color,
    val skipped: Color,
    val pending: Color,
) {
    fun colorFor(status: app.takalif.core.OccurrenceStatus): Color = when (status) {
        app.takalif.core.OccurrenceStatus.PENDING -> pending
        app.takalif.core.OccurrenceStatus.DONE -> done
        app.takalif.core.OccurrenceStatus.MISSED -> missed
        app.takalif.core.OccurrenceStatus.SKIPPED -> skipped
    }
}

internal val LightStatusPalette = StatusPalette(
    done = Color(0xFF146C52),
    missed = Color(0xFFB3261E),
    skipped = Color(0xFF7A5200),
    pending = Color(0xFF4F5E57),
)

internal val DarkStatusPalette = StatusPalette(
    done = Color(0xFF7DD3A8),
    missed = Color(0xFFFFB4AB),
    skipped = Color(0xFFF2C46D),
    pending = Color(0xFFB8C4BE),
)

/** Status colours for the active light/dark theme. */
@Composable
fun statusColor(status: app.takalif.core.OccurrenceStatus): Color {
    val palette = if (isSystemInDarkTheme()) DarkStatusPalette else LightStatusPalette
    return palette.colorFor(status)
}

@Composable
fun TakalifTheme(
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val view = LocalView.current
    val colors = remember(dark, dynamicColor, context) {
        when {
            dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
                if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            dark -> DarkColors
            else -> LightColors
        }
    }
    if (!view.isInEditMode) {
        SideEffect {
            val window = view.context.findActivity()?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                // The bars are transparent behind Compose (see MainActivity's
                // enableEdgeToEdge); only the icon colour follows the theme.
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    MaterialTheme(colorScheme = colors, content = content)
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
