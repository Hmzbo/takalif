package app.takalif

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.ViewModelProvider
import app.takalif.data.TakalifDatabase
import app.takalif.data.TakalifRepository
import app.takalif.ui.AppLanguage
import app.takalif.ui.TakalifApp
import app.takalif.ui.TakalifTheme
import app.takalif.ui.TakalifViewModel
import app.takalif.ui.WeekStart
import app.takalif.ui.isDynamicColorEnabled
import app.takalif.ui.isRtlLocale
import app.takalif.ui.loadAppLanguage
import app.takalif.ui.loadWeekStart
import app.takalif.ui.localizedContext
import app.takalif.ui.saveAppLanguage
import app.takalif.ui.saveWeekStart
import app.takalif.ui.setDynamicColorEnabled

class MainActivity : ComponentActivity() {

    companion object {
        /** Extra carried by a reminder notification tap: open Today on this date. */
        const val EXTRA_DATE = "app.takalif.extra.DATE"
    }

    /** Date requested by a notification tap; cleared once the UI has consumed it. */
    private var pendingDate by mutableStateOf<String?>(null)
    private var dynamicColor by mutableStateOf(false)
    private var weekStartsOn by mutableStateOf(WeekStart.MONDAY)
    private var language by mutableStateOf(AppLanguage.SYSTEM)

    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(localizedContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        // Draw behind the system bars so the status bar shows the Compose
        // background colour (including dynamic colour and dark theme) instead
        // of a fixed platform theme colour. Icon contrast is set in TakalifTheme.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        dynamicColor = isDynamicColorEnabled(applicationContext)
        weekStartsOn = loadWeekStart(applicationContext)
        language = loadAppLanguage(applicationContext)
        val rtl = isRtlLocale(resources.configuration.locales[0])
        window.decorView.layoutDirection =
            if (rtl) View.LAYOUT_DIRECTION_RTL else View.LAYOUT_DIRECTION_LTR
        pendingDate = intent?.getStringExtra(EXTRA_DATE)
        val db = TakalifDatabase.get(applicationContext)
        val repo = TakalifRepository(db)
        val viewModel = ViewModelProvider(this, TakalifViewModel.Factory(repo))[TakalifViewModel::class.java]
        setContent {
            val layoutDirection =
                if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr
            CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
                TakalifTheme(dynamicColor = dynamicColor) {
                    TakalifApp(
                        viewModel = viewModel,
                        initialDate = pendingDate,
                        onDateConsumed = { pendingDate = null },
                        dynamicColor = dynamicColor,
                        onDynamicColorChange = { enabled ->
                            setDynamicColorEnabled(applicationContext, enabled)
                            dynamicColor = enabled
                        },
                        weekStartsOn = weekStartsOn,
                        onWeekStartsOnChange = { start ->
                            saveWeekStart(applicationContext, start)
                            weekStartsOn = start
                        },
                        language = language,
                        onLanguageChange = { option ->
                            saveAppLanguage(applicationContext, option)
                            language = option
                            recreate()
                        },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingDate = intent.getStringExtra(EXTRA_DATE)
    }
}
