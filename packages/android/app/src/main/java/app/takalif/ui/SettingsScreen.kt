package app.takalif.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import app.takalif.core.CalendarKind
import app.takalif.core.Settings
import app.takalif.core.SkipPeriod
import app.takalif.data.TakalifRepository
import app.takalif.notifications.ReminderNotifications
import kotlinx.coroutines.launch

/**
 * Settings: device preferences (timezone — auto-detected on first launch —
 * rollover, default calendar, window bounds), Time away (skip periods),
 * local reminder status and Backup & export.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    repo: TakalifRepository,
    refreshToken: Int,
    onMutated: () -> Unit,
    initialSettings: Settings? = null,
    initialSkipPeriods: List<SkipPeriod>? = null,
) {
    var settings by remember { mutableStateOf(initialSettings) }
    var periods by remember { mutableStateOf(initialSkipPeriods ?: emptyList()) }

    var initialized by rememberSaveable { mutableStateOf(initialSettings != null) }
    var timezone by rememberSaveable { mutableStateOf(initialSettings?.timezone ?: "") }
    var dayRollover by rememberSaveable { mutableStateOf(initialSettings?.dayRollover ?: "04:00") }
    var defaultCalendar by rememberSaveable {
        mutableStateOf(initialSettings?.defaultCalendar ?: CalendarKind.GREGORIAN)
    }
    var lookback by rememberSaveable {
        mutableStateOf(initialSettings?.lookbackDays?.toString() ?: "30")
    }
    var lookahead by rememberSaveable {
        mutableStateOf(initialSettings?.lookaheadDays?.toString() ?: "14")
    }

    var message by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }

    var skStart by rememberSaveable { mutableStateOf("") }
    var skEnd by rememberSaveable { mutableStateOf("") }
    var skReason by rememberSaveable { mutableStateOf("") }
    var skipBusy by remember { mutableStateOf(false) }
    var skipMessage by remember { mutableStateOf<String?>(null) }
    var skipError by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf<SkipPeriod?>(null) }

    val context = LocalContext.current
    var notificationsEnabled by remember { mutableStateOf(ReminderNotifications.enabled(context)) }
    var notifyMessage by remember { mutableStateOf<String?>(null) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { notificationsEnabled = ReminderNotifications.enabled(context) }

    val scope = rememberCoroutineScope()

    LaunchedEffect(refreshToken) {
        val s = repo.settings()
        settings = s
        if (!initialized) {
            timezone = s.timezone
            dayRollover = s.dayRollover
            defaultCalendar = s.defaultCalendar
            lookback = s.lookbackDays.toString()
            lookahead = s.lookaheadDays.toString()
            initialized = true
        }
        periods = repo.skipPeriods()
    }

    val loaded = settings
    if (loaded == null) {
        Column(Modifier.padding(16.dp)) {
            Text("Settings", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text(
                "Settings",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
            )
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // ---- General -------------------------------------------------
                Text("General", style = MaterialTheme.typography.titleMedium)
                TimezoneField(
                    value = timezone,
                    onValueChange = { timezone = it },
                    modifier = Modifier.fillMaxWidth(),
                )
                TimeField(
                    label = "Day rollover",
                    value = dayRollover,
                    onValueChange = { dayRollover = it },
                    supportingText = "A day labelled D stays open until this time on D+1. Without it, everything done after dinner counts as missed.",
                    clearable = false,
                    modifier = Modifier.fillMaxWidth(),
                )

                Text("Default calendar", style = MaterialTheme.typography.bodyMedium)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    CALENDAR_KINDS.forEach { kind ->
                        FilterChip(
                            selected = defaultCalendar == kind,
                            onClick = { defaultCalendar = kind },
                            label = { Text(calendarLabel(kind)) },
                        )
                    }
                }
        Text(
            "Display preference and the default for new tasks. Tasks may each use any calendar.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = lookback,
                onValueChange = { lookback = it.filter(Char::isDigit) },
                label = { Text("History kept (days)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = lookahead,
                onValueChange = { lookahead = it.filter(Char::isDigit) },
                label = { Text("Planned ahead (days)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f),
            )
        }

        message?.let { text ->
            Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
        }
        error?.let { text ->
            Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        }
        Button(
            onClick = {
                saving = true
                message = null
                error = null
                scope.launch {
                    try {
                        repo.updateSettings(
                            loaded.copy(
                                timezone = timezone.trim(),
                                dayRollover = dayRollover.trim(),
                                defaultCalendar = defaultCalendar,
                                lookbackDays = lookback.toIntOrNull() ?: loaded.lookbackDays,
                                lookaheadDays = lookahead.toIntOrNull() ?: loaded.lookaheadDays,
                            ),
                        )
                        message = "Saved."
                        onMutated()
                    } catch (e: Exception) {
                        error = e.message ?: "Could not save settings"
                    } finally {
                        saving = false
                    }
                }
            },
            enabled = !saving,
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (saving) "Saving…" else "Save settings") }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // ---- Reminders -----------------------------------------------------
        Text("Reminders", style = MaterialTheme.typography.titleMedium)
        Text(
            "Reminders are local to this device — no server, no account. When a task has a " +
                "reminder time, Android notifies you on days it is due.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            if (notificationsEnabled) {
                "Notifications are enabled."
            } else {
                "Notifications are off — reminders cannot be shown until you allow them."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = if (notificationsEnabled) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.error
            },
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!notificationsEnabled) {
                Button(onClick = {
                    val needsRuntime = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.POST_NOTIFICATIONS,
                        ) != PackageManager.PERMISSION_GRANTED
                    if (needsRuntime) {
                        permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        val intent = Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)
                        runCatching { context.startActivity(intent) }
                    }
                }) { Text("Enable notifications") }
            }
            OutlinedButton(onClick = {
                val shown = ReminderNotifications.showTest(context)
                notificationsEnabled = ReminderNotifications.enabled(context)
                notifyMessage = if (shown) {
                    "Test notification sent."
                } else {
                    "Allow notifications first."
                }
            }) { Text("Send test") }
        }
        notifyMessage?.let { text ->
            Text(
                text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // ---- Time away -----------------------------------------------------
        Text("Time away", style = MaterialTheme.typography.titleMedium)
        Text(
            "Mark a date range as away — a holiday, illness, anything that should not count " +
                "against adherence. Days in the range leave the denominator; completing one " +
                "anyway still counts as a success.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        periods.forEach { period ->
            Card(Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "${formatDateMedium(period.startDate)} → ${formatDateMedium(period.endDate)}",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        if (!period.reason.isNullOrBlank()) {
                            Text(
                                period.reason,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    TextButton(
                        onClick = { confirmDelete = period },
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp),
                    ) { Text("Remove", color = MaterialTheme.colorScheme.error) }
                }
            }
        }

        DateField(
            label = "From",
            value = skStart,
            onValueChange = { skStart = it },
            supportingText = "Leave To empty to mark a single day.",
        )
        DateField(label = "To", value = skEnd, onValueChange = { skEnd = it })
        OutlinedTextField(
            value = skReason,
            onValueChange = { skReason = it },
            label = { Text("Reason (optional)") },
            placeholder = { Text("Summer holiday") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        skipMessage?.let { text ->
            Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
        }
        skipError?.let { text ->
            Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        }
        OutlinedButton(
            onClick = {
                if (skStart.isBlank()) {
                    skipError = "Pick a start date."
                    return@OutlinedButton
                }
                skipBusy = true
                skipError = null
                skipMessage = null
                scope.launch {
                    try {
                        repo.createSkipPeriod(
                            startDate = skStart.trim(),
                            endDate = skEnd.ifBlank { skStart }.trim(),
                            reason = skReason.trim().takeIf { it.isNotEmpty() },
                        )
                        skStart = ""
                        skEnd = ""
                        skReason = ""
                        skipMessage = "Added. Days in this range leave your adherence figures."
                        periods = repo.skipPeriods()
                        onMutated()
                    } catch (e: Exception) {
                        skipError = e.message ?: "Could not add the range"
                    } finally {
                        skipBusy = false
                    }
                }
            },
            enabled = !skipBusy,
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (skipBusy) "Adding…" else "Add time away") }

            }
        }

        item {
            BackupSection(repo = repo, onMutated = onMutated)
        }

        item {
            Spacer(Modifier.height(24.dp))
        }
    }

    confirmDelete?.let { period ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Remove time away?") },
            text = { Text("${formatDateMedium(period.startDate)} → ${formatDateMedium(period.endDate)} will count toward adherence again.") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        runCatching { repo.deleteSkipPeriod(period.id) }
                            .onFailure { skipError = it.message }
                        confirmDelete = null
                        periods = repo.skipPeriods()
                        onMutated()
                    }
                }) { Text("Remove") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = null }) { Text("Keep") }
            },
        )
    }
}
