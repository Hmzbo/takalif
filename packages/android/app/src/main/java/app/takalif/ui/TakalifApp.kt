package app.takalif.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import app.takalif.data.TakalifRepository
import app.takalif.notifications.ReminderScheduler
import java.time.ZoneId

enum class Tab(val label: String, val icon: ImageVector) {
    TODAY("Today", Icons.Default.Check),
    CALENDAR("Calendar", Icons.Default.DateRange),
    TASKS("Tasks", Icons.Default.List),
    STATS("Stats", Icons.Default.Star),
    SETTINGS("Settings", Icons.Default.Settings),
}

/**
 * The whole app: five bottom tabs over the on-device repository. No server,
 * no connection gate. On first launch the device's timezone is stored as the
 * default setting before any screen loads.
 *
 * Local reminder alarms are refreshed on start and after every mutation, and a
 * notification tap (`initialDate`) opens Today on that occurrence's day.
 */
@Composable
fun TakalifApp(
    repo: TakalifRepository,
    deviceTimeZone: String = ZoneId.systemDefault().id,
    initialDate: String? = null,
    onDateConsumed: () -> Unit = {},
) {
    val context = LocalContext.current.applicationContext
    var ready by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        repo.ensureFirstLaunchSettings(deviceTimeZone)
        ready = true
    }
    if (!ready) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    var tab by rememberSaveable { mutableStateOf(Tab.TODAY) }
    var refreshToken by remember { mutableIntStateOf(0) }
    // The day Today shows; null means follow today. Calendar sets it when
    // tapping a day, and Today pages from there.
    var todayDate by rememberSaveable { mutableStateOf<String?>(null) }

    // A reminder notification tap deep-links to that occurrence's day.
    LaunchedEffect(initialDate) {
        if (initialDate != null) {
            todayDate = initialDate
            tab = Tab.TODAY
            onDateConsumed()
        }
    }

    // Reschedule local reminders on start and after any mutation (rule edits,
    // archive, settings timezone/rollover changes all alter the alarm set).
    LaunchedEffect(refreshToken) {
        runCatching { ReminderScheduler.refresh(context, repo) }
    }

    val onMutated = { refreshToken += 1 }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        bottomBar = {
            NavigationBar {
                Tab.entries.forEach { item ->
                    NavigationBarItem(
                        selected = tab == item,
                        onClick = { tab = item },
                        icon = { Icon(item.icon, contentDescription = null) },
                        label = { Text(item.label) },
                    )
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when (tab) {
                Tab.TODAY -> TodayScreen(
                    repo = repo,
                    refreshToken = refreshToken,
                    date = todayDate,
                    onDateChange = { todayDate = it },
                    onMutated = onMutated,
                    onNewTask = { tab = Tab.TASKS },
                )
                Tab.CALENDAR -> CalendarScreen(
                    repo = repo,
                    refreshToken = refreshToken,
                    onSelectDate = { date ->
                        todayDate = date
                        tab = Tab.TODAY
                    },
                )
                Tab.TASKS -> TasksScreen(
                    repo = repo,
                    refreshToken = refreshToken,
                    onMutated = onMutated,
                )
                Tab.STATS -> StatsScreen(
                    repo = repo,
                    refreshToken = refreshToken,
                )
                Tab.SETTINGS -> SettingsScreen(
                    repo = repo,
                    refreshToken = refreshToken,
                    onMutated = onMutated,
                )
            }
        }
    }
}
