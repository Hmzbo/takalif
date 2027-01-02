package app.takalif.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.takalif.R
import app.takalif.core.CalendarKind
import app.takalif.core.Settings
import app.takalif.core.SkipPeriod
import app.takalif.core.Timezones
import app.takalif.data.TakalifRepository
import app.takalif.notifications.ReminderNotifications
import app.takalif.notifications.ReminderScheduler
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Settings: device preferences (auto-saved with validation), Time away,
 * local reminders, backup hierarchy and an About/privacy/reset section.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    repo: TakalifRepository,
    refreshToken: Int,
    onMutated: () -> Unit,
    initialSettings: Settings? = null,
    initialSkipPeriods: List<SkipPeriod>? = null,
    onLeave: () -> Unit = {},
    dynamicColor: Boolean = false,
    onDynamicColorChange: (Boolean) -> Unit = {},
    weekStartsOn: WeekStart = WeekStart.MONDAY,
    onWeekStartsOnChange: (WeekStart) -> Unit = {},
    language: AppLanguage = AppLanguage.SYSTEM,
    onLanguageChange: (AppLanguage) -> Unit = {},
) {
    var saved by remember { mutableStateOf(initialSettings) }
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

    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var autoSaveMessage by remember { mutableStateOf<String?>(null) }
    var showDiscardDialog by remember { mutableStateOf(false) }
    var showLicences by remember { mutableStateOf(false) }
    var confirmReset by remember { mutableStateOf(false) }
    var resetMessage by remember { mutableStateOf<String?>(null) }

    var skStart by rememberSaveable { mutableStateOf("") }
    var skEnd by rememberSaveable { mutableStateOf("") }
    var skReason by rememberSaveable { mutableStateOf("") }
    var skipBusy by remember { mutableStateOf(false) }
    var skipMessage by remember { mutableStateOf<String?>(null) }
    var skipError by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf<SkipPeriod?>(null) }

    val context = LocalContext.current
    val locale = appLocale()
    var notificationsEnabled by remember { mutableStateOf(ReminderNotifications.enabled(context)) }
    var exactAlarmsAllowed by remember {
        mutableStateOf(ReminderScheduler.canScheduleExactAlarms(context))
    }
    var notifyMessage by remember { mutableStateOf<String?>(null) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) {
        notificationsEnabled = ReminderNotifications.enabled(context)
        exactAlarmsAllowed = ReminderScheduler.canScheduleExactAlarms(context)
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notificationsEnabled = ReminderNotifications.enabled(context)
                exactAlarmsAllowed = ReminderScheduler.canScheduleExactAlarms(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun syncDrafts(s: Settings) {
        timezone = s.timezone
        dayRollover = s.dayRollover
        defaultCalendar = s.defaultCalendar
        lookback = s.lookbackDays.toString()
        lookahead = s.lookaheadDays.toString()
    }

    val scope = rememberCoroutineScope()

    LaunchedEffect(refreshToken) {
        val s = repo.settings()
        if (!initialized) {
            syncDrafts(s)
            initialized = true
        } else {
            val loaded = saved
            val pristine = loaded == null || (
                timezone.trim() == loaded.timezone &&
                    dayRollover.trim() == loaded.dayRollover &&
                    defaultCalendar == loaded.defaultCalendar &&
                    lookback == loaded.lookbackDays.toString() &&
                    lookahead == loaded.lookaheadDays.toString()
                )
            if (pristine) syncDrafts(s)
        }
        saved = s
        periods = repo.skipPeriods()
    }

    val loaded = saved
    if (loaded == null) {
        Column(Modifier.padding(16.dp)) {
            Text(
                stringResource(R.string.screen_settings_title),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
            )
        }
        return
    }

    val draft = loaded.copy(
        timezone = timezone.trim(),
        dayRollover = dayRollover.trim(),
        defaultCalendar = defaultCalendar,
        lookbackDays = lookback.toIntOrNull() ?: loaded.lookbackDays,
        lookaheadDays = lookahead.toIntOrNull() ?: loaded.lookaheadDays,
    )
    val dirty = timezone.trim() != loaded.timezone ||
        dayRollover.trim() != loaded.dayRollover ||
        defaultCalendar != loaded.defaultCalendar ||
        lookback != loaded.lookbackDays.toString() ||
        lookahead != loaded.lookaheadDays.toString()
    val draftProblem = when {
        timezone.isBlank() -> context.getString(R.string.settings_timezone_required)
        runCatching { ZoneId.of(timezone.trim()) }.isFailure ->
            context.getString(R.string.settings_timezone_unknown)
        !Timezones.isValidTime(dayRollover.trim()) ->
            context.getString(R.string.settings_rollover_invalid)
        lookback.toIntOrNull() == null -> context.getString(R.string.settings_history_number)
        lookahead.toIntOrNull() == null -> context.getString(R.string.settings_lookahead_number)
        else -> null
    }

    LaunchedEffect(draft, dirty, draftProblem, initialized) {
        if (!initialized || !dirty || draftProblem != null) return@LaunchedEffect
        delay(350)
        saving = true
        error = null
        autoSaveMessage = context.getString(R.string.settings_saving)
        try {
            val updated = repo.updateSettings(draft)
            autoSaveMessage = context.getString(R.string.settings_saved)
            saved = updated
            // Reflect clamping/normalisation without overwriting a newer edit.
            if (timezone.trim() == updated.timezone) timezone = updated.timezone
            if (dayRollover.trim() == updated.dayRollover) dayRollover = updated.dayRollover
            if (defaultCalendar == updated.defaultCalendar) defaultCalendar = updated.defaultCalendar
            if (lookback.toIntOrNull() == draft.lookbackDays) lookback = updated.lookbackDays.toString()
            if (lookahead.toIntOrNull() == draft.lookaheadDays) lookahead = updated.lookaheadDays.toString()
            onMutated()
        } catch (e: Exception) {
            error = e.message ?: context.getString(R.string.settings_could_not_save)
            autoSaveMessage = null
        } finally {
            saving = false
        }
    }

    BackHandler(enabled = dirty) {
        showDiscardDialog = true
    }

    // Permission/exact-alarm changes may unblock catch-up reminders or allow
    // exact scheduling; refresh once the user returns from system settings.
    var lastReminderPermissionKey by remember {
        mutableStateOf(notificationsEnabled to exactAlarmsAllowed)
    }
    LaunchedEffect(notificationsEnabled, exactAlarmsAllowed) {
        val key = notificationsEnabled to exactAlarmsAllowed
        if (key != lastReminderPermissionKey) {
            lastReminderPermissionKey = key
            if (notificationsEnabled) {
                runCatching {
                    withContext(Dispatchers.IO) {
                        ReminderScheduler.refresh(context, repo)
                    }
                }
            }
        }
    }

    val versionName = remember(context) {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull() ?: "1.0"
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "header") {
            ScreenHeader(title = stringResource(R.string.screen_settings_title))
        }

        item(key = "general") {
            SettingsSection(stringResource(R.string.settings_general)) {
                TimezoneField(
                    value = timezone,
                    onValueChange = { timezone = it },
                    modifier = Modifier.fillMaxWidth(),
                )
                TimeField(
                    label = stringResource(R.string.settings_day_rollover),
                    value = dayRollover,
                    onValueChange = { dayRollover = it },
                    supportingText = stringResource(R.string.settings_day_rollover_help),
                    clearable = false,
                    modifier = Modifier.fillMaxWidth(),
                )

                Text(
                    stringResource(R.string.settings_default_calendar),
                    style = MaterialTheme.typography.bodyMedium,
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    CALENDAR_KINDS.forEach { kind ->
                        FilterChip(
                            selected = defaultCalendar == kind,
                            onClick = { defaultCalendar = kind },
                            label = { Text(localizedCalendarLabel(kind)) },
                        )
                    }
                }
                Text(
                    stringResource(R.string.settings_default_calendar_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = lookback,
                        onValueChange = { lookback = it.filter(Char::isDigit) },
                        label = { Text(stringResource(R.string.settings_history_days)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = lookahead,
                        onValueChange = { lookahead = it.filter(Char::isDigit) },
                        label = { Text(stringResource(R.string.settings_planned_ahead)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f),
                    )
                }

                when {
                    draftProblem != null && dirty -> Text(
                        draftProblem,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                    error != null -> Text(
                        error!!,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                    autoSaveMessage != null -> Text(
                        autoSaveMessage!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    else -> Text(
                        stringResource(R.string.settings_auto_save),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        item(key = "appearance") {
            SettingsSection(stringResource(R.string.settings_appearance)) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    FilterChip(
                        selected = !dynamicColor,
                        onClick = { onDynamicColorChange(false) },
                        label = { Text(stringResource(R.string.settings_brand_palette)) },
                    )
                    FilterChip(
                        selected = dynamicColor,
                        onClick = { onDynamicColorChange(true) },
                        enabled = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S,
                        label = { Text(stringResource(R.string.settings_dynamic_colour)) },
                    )
                }
                Text(
                    stringResource(
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            R.string.settings_brand_help_new
                        } else {
                            R.string.settings_brand_help_old
                        },
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Text(
                    stringResource(R.string.settings_week_starts),
                    style = MaterialTheme.typography.bodyMedium,
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    WeekStart.entries.forEach { start ->
                        FilterChip(
                            selected = weekStartsOn == start,
                            onClick = { onWeekStartsOnChange(start) },
                            label = {
                                Text(
                                    stringResource(
                                        when (start) {
                                            WeekStart.MONDAY -> R.string.settings_week_monday
                                            WeekStart.SUNDAY -> R.string.settings_week_sunday
                                            WeekStart.SATURDAY -> R.string.settings_week_saturday
                                        },
                                    ),
                                )
                            },
                        )
                    }
                }

                Text(
                    stringResource(R.string.settings_language),
                    style = MaterialTheme.typography.bodyMedium,
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    AppLanguage.entries.forEach { option ->
                        FilterChip(
                            selected = language == option,
                            onClick = { onLanguageChange(option) },
                            label = {
                                Text(
                                    stringResource(
                                        when (option) {
                                            AppLanguage.SYSTEM -> R.string.settings_language_system
                                            AppLanguage.ENGLISH -> R.string.settings_language_english
                                            AppLanguage.ARABIC -> R.string.settings_language_arabic
                                        },
                                    ),
                                )
                            },
                        )
                    }
                }
                Text(
                    stringResource(R.string.settings_language_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item(key = "reminders") {
            SettingsSection(stringResource(R.string.settings_reminders)) {
                Text(
                    stringResource(R.string.settings_reminders_intro),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    stringResource(
                        if (notificationsEnabled) {
                            R.string.settings_notifications_enabled
                        } else {
                            R.string.settings_notifications_off
                        },
                    ),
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
                        }) { Text(stringResource(R.string.settings_enable_notifications)) }
                    }
                    OutlinedButton(onClick = {
                        val shown = ReminderNotifications.showTest(context)
                        notificationsEnabled = ReminderNotifications.enabled(context)
                        notifyMessage = if (shown) {
                            context.getString(R.string.settings_test_sent)
                        } else {
                            context.getString(R.string.settings_allow_notifications_first)
                        }
                    }) { Text(stringResource(R.string.settings_send_test)) }
                }
                notifyMessage?.let { text ->
                    Text(
                        text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (notificationsEnabled) {
                    Text(
                        stringResource(
                            if (exactAlarmsAllowed) {
                                R.string.settings_exact_ok
                            } else {
                                R.string.settings_exact_off
                            },
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (exactAlarmsAllowed) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.error
                        },
                    )
                    if (!exactAlarmsAllowed) {
                        OutlinedButton(onClick = {
                            runCatching {
                                context.startActivity(ReminderScheduler.exactAlarmSettingsIntent(context))
                            }
                        }) { Text(stringResource(R.string.settings_allow_exact)) }
                    }
                }
            }
        }

        item(key = "time-away") {
            SettingsSection(stringResource(R.string.settings_time_away)) {
                Text(
                    stringResource(R.string.settings_time_away_intro),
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
                                    "${formatDateMedium(period.startDate, locale)} – ${formatDateMedium(period.endDate, locale)}",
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
                                contentPadding = PaddingValues(horizontal = 8.dp),
                            ) { Text(stringResource(R.string.action_remove), color = MaterialTheme.colorScheme.error) }
                        }
                    }
                }

                DateRangeField(
                    label = stringResource(R.string.settings_time_away_dates),
                    start = skStart,
                    end = skEnd,
                    onRangeChange = { start, end ->
                        skStart = start
                        skEnd = end
                    },
                    supportingText = stringResource(R.string.settings_time_away_dates_help),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = skReason,
                    onValueChange = { skReason = it },
                    label = { Text(stringResource(R.string.settings_reason_optional)) },
                    placeholder = { Text(stringResource(R.string.settings_summer_holiday)) },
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
                            skipError = context.getString(R.string.settings_pick_start_date)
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
                                skipMessage = context.getString(R.string.settings_added_time_away)
                                periods = repo.skipPeriods()
                                onMutated()
                            } catch (e: Exception) {
                                skipError = e.message ?: context.getString(R.string.settings_could_not_add_range)
                            } finally {
                                skipBusy = false
                            }
                        }
                    },
                    enabled = !skipBusy,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        stringResource(
                            if (skipBusy) R.string.settings_adding else R.string.settings_add_time_away,
                        ),
                    )
                }
            }
        }

        item(key = "backup") {
            Card(Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    BackupSection(repo = repo, onMutated = onMutated)
                }
            }
        }

        item(key = "about") {
            SettingsSection(stringResource(R.string.settings_about)) {
                Text(
                    stringResource(R.string.settings_version, versionName),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    stringResource(R.string.settings_about_offline),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    stringResource(R.string.settings_about_privacy),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                resetMessage?.let { text ->
                    Text(
                        text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { showLicences = true }) {
                        Text(stringResource(R.string.settings_licences))
                    }
                    TextButton(onClick = { confirmReset = true }) {
                        Text(
                            stringResource(R.string.settings_reset_preferences),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }

        item(key = "spacer") {
            Spacer(Modifier.height(24.dp))
        }
    }

    if (showDiscardDialog) {
        AlertDialog(
            onDismissRequest = { showDiscardDialog = false },
            title = { Text(stringResource(R.string.settings_discard_title)) },
            text = { Text(stringResource(R.string.settings_discard_body)) },
            confirmButton = {
                TextButton(onClick = {
                    showDiscardDialog = false
                    syncDrafts(loaded)
                    error = null
                    autoSaveMessage = null
                    onLeave()
                }) { Text(stringResource(R.string.action_discard)) }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardDialog = false }) {
                    Text(stringResource(R.string.settings_keep_editing))
                }
            },
        )
    }
    if (showLicences) {
        AlertDialog(
            onDismissRequest = { showLicences = false },
            title = { Text(stringResource(R.string.settings_licences)) },
            text = { Text(stringResource(R.string.settings_licences_body)) },
            confirmButton = {
                TextButton(onClick = { showLicences = false }) {
                    Text(stringResource(R.string.action_ok))
                }
            },
        )
    }
    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text(stringResource(R.string.settings_reset_title)) },
            text = { Text(stringResource(R.string.settings_reset_body)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmReset = false
                    scope.launch {
                        try {
                            val updated = repo.updateSettings(Settings(timezone = loaded.timezone))
                            saved = updated
                            syncDrafts(updated)
                            autoSaveMessage = null
                            error = null
                            resetMessage = context.getString(R.string.settings_reset_done)
                            onMutated()
                        } catch (e: Exception) {
                            error = e.message ?: context.getString(R.string.settings_could_not_reset)
                        }
                    }
                }) { Text(stringResource(R.string.action_reset)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmReset = false }) {
                    Text(stringResource(R.string.action_keep))
                }
            },
        )
    }
    confirmDelete?.let { period ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text(stringResource(R.string.settings_remove_time_away_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.settings_remove_time_away_body,
                        formatDateMedium(period.startDate, locale),
                        formatDateMedium(period.endDate, locale),
                    ),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        runCatching { repo.deleteSkipPeriod(period.id) }
                            .onFailure { skipError = it.message }
                        confirmDelete = null
                        periods = repo.skipPeriods()
                        onMutated()
                    }
                }) { Text(stringResource(R.string.action_remove)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = null }) {
                    Text(stringResource(R.string.action_keep))
                }
            },
        )
    }
}

@Composable
private fun SettingsSection(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            content()
        }
    }
}
