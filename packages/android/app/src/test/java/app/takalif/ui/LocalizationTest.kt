package app.takalif.ui

import android.content.Context
import android.view.View
import androidx.test.core.app.ApplicationProvider
import app.takalif.R
import app.takalif.notifications.ReminderNotifications
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Device-local UI preferences: app language, RTL layout and week start. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LocalizationTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @After
    fun resetPreferences() {
        saveAppLanguage(context, AppLanguage.SYSTEM)
        saveWeekStart(context, WeekStart.MONDAY)
    }

    @Test
    fun arabicPreferenceSwitchesResourcesAndRtlLayout() {
        saveAppLanguage(context, AppLanguage.ARABIC)
        val localized = localizedContext(context)
        assertEquals("ar", localized.resources.configuration.locales[0].language)
        assertEquals(View.LAYOUT_DIRECTION_RTL, localized.resources.configuration.layoutDirection)
        assertEquals("اليوم", localized.getString(R.string.tab_today))
        assertEquals("الإعدادات", localized.getString(R.string.tab_settings))
        assertNotEquals("Settings", localized.getString(R.string.tab_settings))
        assertTrue(ReminderNotifications.body(localized, "09:00").contains("09:00"))
        assertTrue(ReminderNotifications.body(localized, "09:00").contains("مستحق"))
    }

    @Test
    @Config(qualifiers = "ar-rSA")
    fun systemDefaultFollowsAnArabicDeviceLocale() {
        saveAppLanguage(context, AppLanguage.SYSTEM)
        val localized = localizedContext(context)
        assertEquals("ar", localized.resources.configuration.locales[0].language)
        assertEquals(View.LAYOUT_DIRECTION_RTL, localized.resources.configuration.layoutDirection)
        assertEquals("اليوم", localized.getString(R.string.tab_today))
        assertEquals("الإعدادات", localized.getString(R.string.tab_settings))
    }

    @Test
    @Config(qualifiers = "en-rUS")
    fun systemDefaultStaysEnglishOnAnEnglishDevice() {
        saveAppLanguage(context, AppLanguage.SYSTEM)
        val localized = localizedContext(context)
        assertEquals("en", localized.resources.configuration.locales[0].language)
        assertEquals(View.LAYOUT_DIRECTION_LTR, localized.resources.configuration.layoutDirection)
        assertEquals("Today", localized.getString(R.string.tab_today))
    }

    @Test
    fun englishPreferenceKeepsLtrLayout() {
        saveAppLanguage(context, AppLanguage.ENGLISH)
        val localized = localizedContext(context)
        assertEquals("en", localized.resources.configuration.locales[0].language)
        assertEquals(View.LAYOUT_DIRECTION_LTR, localized.resources.configuration.layoutDirection)
        assertEquals("Today", localized.getString(R.string.tab_today))
    }

    @Test
    fun isRtlLocaleFollowsTextDirection() {
        assertTrue(isRtlLocale(java.util.Locale.forLanguageTag("ar")))
        assertTrue(isRtlLocale(java.util.Locale.forLanguageTag("ar-SA")))
        assertTrue(!isRtlLocale(java.util.Locale.forLanguageTag("en")))
    }

    @Test
    fun weekStartPreferenceRoundTripsAndFallsBackSafely() {
        assertEquals(WeekStart.MONDAY, loadWeekStart(context))
        saveWeekStart(context, WeekStart.SATURDAY)
        assertEquals(WeekStart.SATURDAY, loadWeekStart(context))
        context.getSharedPreferences("takalif-ui-prefs", Context.MODE_PRIVATE)
            .edit()
            .putString("week-start", "not-a-day")
            .commit()
        assertEquals(WeekStart.MONDAY, loadWeekStart(context))
    }
}
