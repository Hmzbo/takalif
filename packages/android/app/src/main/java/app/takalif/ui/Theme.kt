package app.takalif.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import java.util.Locale
import androidx.core.view.WindowCompat
import app.takalif.R

// "Quiet Ledger, Expressive Check": warm paper surfaces, ledger-green primary,
// ink text and an ochre accent for expressive moments.

private val BrandGreen = Color(0xFF0E6B52)
private val BrandGreenLight = Color(0xFF6FCF97)
private val Ochre = Color(0xFF7A5200)
private val OchreLight = Color(0xFFF2C46D)

internal val LightColors = lightColorScheme(
    primary = BrandGreen,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFB7F2D8),
    onPrimaryContainer = Color(0xFF002114),
    secondary = Color(0xFF4B6358),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFCDE9DB),
    onSecondaryContainer = Color(0xFF072018),
    tertiary = Ochre,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFDF9E),
    onTertiaryContainer = Color(0xFF271900),
    background = Color(0xFFF6FAF8),
    onBackground = Color(0xFF171D1A),
    surface = Color(0xFFF6FAF8),
    onSurface = Color(0xFF171D1A),
    surfaceVariant = Color(0xFFDBE5DF),
    onSurfaceVariant = Color(0xFF3F4944),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF0F5F2),
    surfaceContainer = Color(0xFFEAF0EC),
    surfaceContainerHigh = Color(0xFFE4EBE6),
    surfaceContainerHighest = Color(0xFFDEE5E0),
    outline = Color(0xFF6F7973),
    outlineVariant = Color(0xFFBFC9C3),
    error = Color(0xFFB3261E),
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
)

internal val DarkColors = darkColorScheme(
    primary = BrandGreenLight,
    onPrimary = Color(0xFF003825),
    primaryContainer = Color(0xFF00513A),
    onPrimaryContainer = Color(0xFFB7F2D8),
    secondary = Color(0xFFB1CCC0),
    onSecondary = Color(0xFF1C352C),
    secondaryContainer = Color(0xFF334B42),
    onSecondaryContainer = Color(0xFFCDE9DB),
    tertiary = OchreLight,
    onTertiary = Color(0xFF3F2E00),
    tertiaryContainer = Color(0xFF5C4200),
    onTertiaryContainer = Color(0xFFFFDF9E),
    background = Color(0xFF101513),
    onBackground = Color(0xFFDFE4DF),
    surface = Color(0xFF101513),
    onSurface = Color(0xFFDFE4DF),
    surfaceVariant = Color(0xFF3F4944),
    onSurfaceVariant = Color(0xFFBFC9C3),
    surfaceContainerLowest = Color(0xFF0B100E),
    surfaceContainerLow = Color(0xFF151B18),
    surfaceContainer = Color(0xFF1A211D),
    surfaceContainerHigh = Color(0xFF242C27),
    surfaceContainerHighest = Color(0xFF2F3833),
    outline = Color(0xFF89938D),
    outlineVariant = Color(0xFF3F4944),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
)

/** IBM Plex Sans Arabic covers Latin and Arabic with one quiet, legible voice. */
private val BrandFontFamily = FontFamily(
    Font(R.font.ibm_plex_sans_arabic_regular, FontWeight.Normal),
    Font(R.font.ibm_plex_sans_arabic_semibold, FontWeight.SemiBold),
    Font(R.font.ibm_plex_sans_arabic_bold, FontWeight.Bold),
)

private val BaseTypography = Typography()

internal val TakalifTypography = BaseTypography.copy(
    displayLarge = BaseTypography.displayLarge.copy(fontFamily = BrandFontFamily, fontWeight = FontWeight.Bold),
    displayMedium = BaseTypography.displayMedium.copy(fontFamily = BrandFontFamily, fontWeight = FontWeight.Bold),
    displaySmall = BaseTypography.displaySmall.copy(fontFamily = BrandFontFamily, fontWeight = FontWeight.Bold),
    headlineLarge = BaseTypography.headlineLarge.copy(fontFamily = BrandFontFamily, fontWeight = FontWeight.Bold),
    headlineMedium = BaseTypography.headlineMedium.copy(fontFamily = BrandFontFamily, fontWeight = FontWeight.Bold),
    headlineSmall = BaseTypography.headlineSmall.copy(fontFamily = BrandFontFamily, fontWeight = FontWeight.Bold),
    titleLarge = BaseTypography.titleLarge.copy(fontFamily = BrandFontFamily, fontWeight = FontWeight.SemiBold),
    titleMedium = BaseTypography.titleMedium.copy(fontFamily = BrandFontFamily, fontWeight = FontWeight.SemiBold),
    titleSmall = BaseTypography.titleSmall.copy(fontFamily = BrandFontFamily, fontWeight = FontWeight.SemiBold),
    bodyLarge = BaseTypography.bodyLarge.copy(fontFamily = BrandFontFamily),
    bodyMedium = BaseTypography.bodyMedium.copy(fontFamily = BrandFontFamily),
    bodySmall = BaseTypography.bodySmall.copy(fontFamily = BrandFontFamily),
    labelLarge = BaseTypography.labelLarge.copy(fontFamily = BrandFontFamily, fontWeight = FontWeight.SemiBold),
    labelMedium = BaseTypography.labelMedium.copy(fontFamily = BrandFontFamily, fontWeight = FontWeight.SemiBold),
    labelSmall = BaseTypography.labelSmall.copy(fontFamily = BrandFontFamily, fontWeight = FontWeight.SemiBold),
)

internal val TakalifShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

/** Shared spring curves for expressive moments and quieter state changes. */
object TakalifMotion {
    val ExpressiveSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.62f,
        stiffness = Spring.StiffnessMediumLow,
    )
    val GentleSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.8f,
        stiffness = Spring.StiffnessMedium,
    )
}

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

private const val THEME_PREFS = "takalif-theme"
private const val KEY_DYNAMIC_COLOR = "dynamic-color"

/** Device-local appearance preference: brand palette by default. */
fun isDynamicColorEnabled(context: Context): Boolean =
    context.getSharedPreferences(THEME_PREFS, Context.MODE_PRIVATE)
        .getBoolean(KEY_DYNAMIC_COLOR, false)

fun setDynamicColorEnabled(context: Context, enabled: Boolean) {
    context.getSharedPreferences(THEME_PREFS, Context.MODE_PRIVATE)
        .edit()
        .putBoolean(KEY_DYNAMIC_COLOR, enabled)
        .apply()
}

@Composable
fun TakalifTheme(
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val view = LocalView.current
    val configuration = LocalConfiguration.current
    // Compose does not inherit the window's RTL flag automatically when the
    // activity overrides its locale, so derive layout direction from the
    // active configuration and provide it to the whole composition.
    val layoutDirection = remember(configuration) {
        val locale = runCatching { configuration.locales[0] }.getOrNull() ?: Locale.getDefault()
        if (isRtlLocale(locale)) LayoutDirection.Rtl else LayoutDirection.Ltr
    }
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
    CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
        MaterialTheme(
            colorScheme = colors,
            shapes = TakalifShapes,
            typography = TakalifTypography,
            content = content,
        )
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
