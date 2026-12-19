package app.takalif

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import app.takalif.data.TakalifDatabase
import app.takalif.data.TakalifRepository
import app.takalif.ui.TakalifApp
import app.takalif.ui.TakalifTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val db = TakalifDatabase.get(applicationContext)
        val repo = TakalifRepository(db)
        setContent {
            TakalifTheme {
                TakalifApp(repo)
            }
        }
    }
}
