package app.takalif.ui

import android.content.Context
import android.content.res.Configuration
import android.text.TextUtils
import android.view.View
import java.util.Locale

/** Device-local UI preferences (not ledger data, not included in backups). */
private const val UI_PREFS = "takalif-ui-prefs"
private const val KEY_WEEK_START = "week-start"
private const val KEY_LANGUAGE = "language"

enum class WeekStart(val label: String, val firstDay: java.time.DayOfWeek) {
    MONDAY("Monday", java.time.DayOfWeek.MONDAY),
    SUNDAY("Sunday", java.time.DayOfWeek.SUNDAY),
    SATURDAY("Saturday", java.time.DayOfWeek.SATURDAY),
}

enum class AppLanguage(val code: String, val label: String, val nativeLabel: String) {
    SYSTEM("system", "System default", "System default"),
    ENGLISH("en", "English", "English"),
    ARABIC("ar", "Arabic", "العربية"),
}

fun loadWeekStart(context: Context): WeekStart =
    runCatching {
        WeekStart.valueOf(
            context.getSharedPreferences(UI_PREFS, Context.MODE_PRIVATE)
                .getString(KEY_WEEK_START, WeekStart.MONDAY.name) ?: WeekStart.MONDAY.name,
        )
    }.getOrDefault(WeekStart.MONDAY)

fun saveWeekStart(context: Context, value: WeekStart) {
    context.getSharedPreferences(UI_PREFS, Context.MODE_PRIVATE)
        .edit()
        .putString(KEY_WEEK_START, value.name)
        .apply()
}

fun loadAppLanguage(context: Context): AppLanguage =
    runCatching {
        AppLanguage.valueOf(
            context.getSharedPreferences(UI_PREFS, Context.MODE_PRIVATE)
                .getString(KEY_LANGUAGE, AppLanguage.SYSTEM.name) ?: AppLanguage.SYSTEM.name,
        )
    }.getOrDefault(AppLanguage.SYSTEM)

fun saveAppLanguage(context: Context, language: AppLanguage) {
    context.getSharedPreferences(UI_PREFS, Context.MODE_PRIVATE)
        .edit()
        .putString(KEY_LANGUAGE, language.name)
        .apply()
}

/** True for Arabic, Hebrew, Persian, Urdu and other right-to-left locales. */
fun isRtlLocale(locale: Locale): Boolean =
    TextUtils.getLayoutDirectionFromLocale(locale) == View.LAYOUT_DIRECTION_RTL

/** Wrap a base context with the chosen app language so resources and RTL follow it. */
fun localizedContext(base: Context): Context {
    val language = loadAppLanguage(base)
    if (language == AppLanguage.SYSTEM) return base
    val locale = Locale.forLanguageTag(language.code)
    val configuration = Configuration(base.resources.configuration).apply {
        setLocale(locale)
        setLayoutDirection(locale)
    }
    return base.createConfigurationContext(configuration)
}
