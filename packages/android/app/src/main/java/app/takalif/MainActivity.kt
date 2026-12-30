package app.takalif

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.ViewModelProvider
import app.takalif.data.TakalifDatabase
import app.takalif.data.TakalifRepository
import app.takalif.ui.TakalifApp
import app.takalif.ui.TakalifTheme
import app.takalif.ui.TakalifViewModel
import app.takalif.ui.isDynamicColorEnabled
import app.takalif.ui.setDynamicColorEnabled

class MainActivity : ComponentActivity() {

    companion object {
        /** Extra carried by a reminder notification tap: open Today on this date. */
        const val EXTRA_DATE = "app.takalif.extra.DATE"
    }

    /** Date requested by a notification tap; cleared once the UI has consumed it. */
    private var pendingDate by mutableStateOf<String?>(null)
    private var dynamicColor by mutableStateOf(false)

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
        pendingDate = intent?.getStringExtra(EXTRA_DATE)
        val db = TakalifDatabase.get(applicationContext)
        val repo = TakalifRepository(db)
        val viewModel = ViewModelProvider(this, TakalifViewModel.Factory(repo))[TakalifViewModel::class.java]
        setContent {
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
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingDate = intent.getStringExtra(EXTRA_DATE)
    }
}
