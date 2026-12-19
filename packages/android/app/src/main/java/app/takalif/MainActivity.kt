package app.takalif

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.takalif.data.TakalifDatabase
import app.takalif.data.TakalifRepository
import app.takalif.ui.TakalifApp
import app.takalif.ui.TakalifTheme

class MainActivity : ComponentActivity() {

    companion object {
        /** Extra carried by a reminder notification tap: open Today on this date. */
        const val EXTRA_DATE = "app.takalif.extra.DATE"
    }

    /** Date requested by a notification tap; cleared once the UI has consumed it. */
    private var pendingDate by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingDate = intent?.getStringExtra(EXTRA_DATE)
        val db = TakalifDatabase.get(applicationContext)
        val repo = TakalifRepository(db)
        setContent {
            TakalifTheme {
                TakalifApp(
                    repo = repo,
                    initialDate = pendingDate,
                    onDateConsumed = { pendingDate = null },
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
