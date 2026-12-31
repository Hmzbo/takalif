package app.takalif.ui

import android.os.Build
import android.text.format.DateFormat
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.takalif.R
import app.takalif.core.CalendarKind
import app.takalif.core.Dates
import app.takalif.core.OccurrenceStatus
import app.takalif.core.Timezones
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Locale of the current Compose configuration (follows the in-app language). */
@Composable
fun appLocale(): Locale = LocalConfiguration.current.locales[0]

/** Consistent brand-styled top header used by the main screens. */
@Composable
fun ScreenHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
            )
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        actions()
    }
}

fun statusLabel(status: OccurrenceStatus): String = when (status) {
    OccurrenceStatus.PENDING -> "Pending"
    OccurrenceStatus.DONE -> "Done"
    OccurrenceStatus.MISSED -> "Missed"
    OccurrenceStatus.SKIPPED -> "Skipped"
}

fun statusRes(status: OccurrenceStatus): Int = when (status) {
    OccurrenceStatus.PENDING -> R.string.status_pending
    OccurrenceStatus.DONE -> R.string.status_done
    OccurrenceStatus.MISSED -> R.string.status_missed
    OccurrenceStatus.SKIPPED -> R.string.status_skipped
}

/** Localized status label for Compose UI; the pure [statusLabel] stays for non-UI code. */
@Composable
fun localizedStatusLabel(status: OccurrenceStatus): String = stringResource(statusRes(status))

fun calendarRes(kind: CalendarKind): Int = when (kind) {
    CalendarKind.GREGORIAN -> R.string.calendar_gregorian
    CalendarKind.ISLAMIC_UMALQURA -> R.string.calendar_hijri_umalqura
    CalendarKind.ISLAMIC_CIVIL -> R.string.calendar_hijri_civil
    CalendarKind.ISLAMIC_TBLA -> R.string.calendar_hijri_tbla
}

/** Localized calendar label for Compose UI. */
@Composable
fun localizedCalendarLabel(kind: CalendarKind): String = stringResource(calendarRes(kind))

/** Short confirmation haptic after a successful ledger action. */
fun View.performConfirmHaptic() {
    val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        HapticFeedbackConstants.CONFIRM
    } else {
        HapticFeedbackConstants.VIRTUAL_KEY
    }
    performHapticFeedback(constant)
}

/** Subtle tick when a top-level tab change settles. */
fun View.performTickHaptic() {
    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
}

/**
 * Shape cue for a status, drawn with the status colour: check for done, cross
 * for missed, dash for skipped, hollow ring for pending. Never colour alone.
 */
@Composable
fun StatusGlyph(
    status: OccurrenceStatus,
    modifier: Modifier = Modifier,
    size: Dp = 14.dp,
    contentDescription: String? = null,
    tint: Color? = null,
) {
    val color = tint ?: statusColor(status)
    val semanticsModifier = if (contentDescription != null) {
        Modifier.semantics { this.contentDescription = contentDescription }
    } else {
        Modifier
    }
    Canvas(modifier = modifier.size(size).then(semanticsModifier)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = (minOf(w, h) * 0.16f).coerceAtLeast(1.5f)
        val cap = StrokeCap.Round
        when (status) {
            OccurrenceStatus.DONE -> {
                val path = Path().apply {
                    moveTo(w * 0.18f, h * 0.52f)
                    lineTo(w * 0.42f, h * 0.76f)
                    lineTo(w * 0.84f, h * 0.26f)
                }
                drawPath(path, color = color, style = Stroke(width = stroke, cap = cap))
            }
            OccurrenceStatus.MISSED -> {
                drawLine(color, start = androidx.compose.ui.geometry.Offset(w * 0.22f, h * 0.22f), end = androidx.compose.ui.geometry.Offset(w * 0.78f, h * 0.78f), strokeWidth = stroke, cap = cap)
                drawLine(color, start = androidx.compose.ui.geometry.Offset(w * 0.78f, h * 0.22f), end = androidx.compose.ui.geometry.Offset(w * 0.22f, h * 0.78f), strokeWidth = stroke, cap = cap)
            }
            OccurrenceStatus.SKIPPED -> {
                drawLine(color, start = androidx.compose.ui.geometry.Offset(w * 0.2f, h * 0.5f), end = androidx.compose.ui.geometry.Offset(w * 0.8f, h * 0.5f), strokeWidth = stroke, cap = cap)
            }
            OccurrenceStatus.PENDING -> {
                drawCircle(color = color, radius = w * 0.32f, style = Stroke(width = stroke))
            }
        }
    }
}

/**
 * Selectable status chip (Done / Missed / Skipped). Disabled chips stay
 * visible; the selected state is exposed to accessibility services.
 */
@Composable
fun StatusChip(
    status: OccurrenceStatus,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    label: String = statusLabel(status),
) {
    val color = statusColor(status)
    val container = if (selected) color.copy(alpha = 0.16f) else Color.Transparent
    val contentColor = when {
        selected -> color
        !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        shape = RoundedCornerShape(50),
        color = container,
        border = BorderStroke(1.dp, if (selected) color else MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = modifier
                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                .selectable(
                    selected = selected,
                    enabled = enabled,
                    role = Role.RadioButton,
                    onClick = onClick,
                )
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            StatusGlyph(status = status, size = 14.dp)
            Text(label, style = MaterialTheme.typography.labelLarge, color = contentColor)
        }
    }
}

/**
 * A read-only, tappable field that opens a picker. Replaces free-text entry
 * for dates, times and timezones while keeping the outlined Material field look.
 */
@Composable
fun PickerField(
    label: String,
    value: String,
    placeholder: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    supportingText: String? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
) {
    Column(modifier) {
        Surface(
            onClick = onClick,
            shape = RoundedCornerShape(4.dp),
            color = Color.Transparent,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = value.ifBlank { placeholder },
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (value.isBlank()) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    )
                }
                trailingIcon?.invoke() ?: Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (supportingText != null) {
            Text(
                text = supportingText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 16.dp, top = 4.dp),
            )
        }
    }
}

/** A date picker field. Tapping opens the Material 3 calendar dialog. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    supportingText: String? = null,
) {
    var showPicker by remember { mutableStateOf(false) }
    val parsed = runCatching { Dates.parseDate(value) }.getOrNull()
    val locale = appLocale()
    val display = parsed?.let { formatDateMedium(it.toString(), locale) } ?: value
    val placeholderText = placeholder ?: stringResource(R.string.components_choose_date)

    PickerField(
        label = label,
        value = display,
        placeholder = placeholderText,
        onClick = { showPicker = true },
        modifier = modifier,
        supportingText = supportingText,
        trailingIcon = {
            Icon(
                Icons.Default.DateRange,
                contentDescription = stringResource(R.string.components_pick, label),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
    )
    if (showPicker) {
        val state = rememberDatePickerState(
            initialSelectedDateMillis = parsed
                ?.atStartOfDay(ZoneOffset.UTC)
                ?.toInstant()
                ?.toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { showPicker = false },
            confirmButton = {
                TextButton(
                    enabled = state.selectedDateMillis != null,
                    onClick = {
                        state.selectedDateMillis?.let { millis ->
                            val picked = Instant.ofEpochMilli(millis)
                                .atZone(ZoneOffset.UTC)
                                .toLocalDate()
                                .toString()
                            onValueChange(picked)
                        }
                        showPicker = false
                    },
                ) { Text(stringResource(R.string.action_ok)) }
            },
            dismissButton = {
                TextButton(onClick = { showPicker = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        ) {
            DatePicker(state = state)
        }
    }
}

/** A date-range picker field (inclusive start/end). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateRangeField(
    label: String,
    start: String,
    end: String,
    onRangeChange: (String, String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    supportingText: String? = null,
) {
    var showPicker by remember { mutableStateOf(false) }
    val startParsed = runCatching { Dates.parseDate(start) }.getOrNull()
    val endParsed = runCatching { Dates.parseDate(end) }.getOrNull()
    val locale = appLocale()
    val display = when {
        startParsed == null -> start
        endParsed == null || end == start -> formatDateMedium(start, locale)
        else -> "${formatDateMedium(start, locale)} – ${formatDateMedium(end, locale)}"
    }
    PickerField(
        label = label,
        value = display,
        placeholder = placeholder ?: stringResource(R.string.components_choose_dates),
        onClick = { showPicker = true },
        modifier = modifier,
        supportingText = supportingText,
        trailingIcon = {
            Icon(
                Icons.Default.DateRange,
                contentDescription = stringResource(R.string.components_pick, label),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
    )
    if (showPicker) {
        val state = rememberDateRangePickerState(
            initialSelectedStartDateMillis = startParsed
                ?.atStartOfDay(ZoneOffset.UTC)
                ?.toInstant()
                ?.toEpochMilli(),
            initialSelectedEndDateMillis = endParsed
                ?.atStartOfDay(ZoneOffset.UTC)
                ?.toInstant()
                ?.toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { showPicker = false },
            confirmButton = {
                TextButton(
                    enabled = state.selectedStartDateMillis != null,
                    onClick = {
                        val pickedStart = state.selectedStartDateMillis?.let { millis ->
                            Instant.ofEpochMilli(millis)
                                .atZone(ZoneOffset.UTC)
                                .toLocalDate()
                                .toString()
                        }
                        if (pickedStart != null) {
                            val pickedEnd = state.selectedEndDateMillis?.let { millis ->
                                Instant.ofEpochMilli(millis)
                                    .atZone(ZoneOffset.UTC)
                                    .toLocalDate()
                                    .toString()
                            }
                            onRangeChange(pickedStart, pickedEnd ?: pickedStart)
                        }
                        showPicker = false
                    },
                ) { Text(stringResource(R.string.action_ok)) }
            },
            dismissButton = {
                Row {
                    if (start.isNotBlank()) {
                        TextButton(onClick = {
                            onRangeChange("", "")
                            showPicker = false
                        }) { Text(stringResource(R.string.action_clear)) }
                    }
                    TextButton(onClick = { showPicker = false }) {
                        Text(stringResource(R.string.action_cancel))
                    }
                }
            },
        ) {
            DateRangePicker(
                state = state,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** A time picker field. Tapping opens a Material 3 clock dial dialog. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimeField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    supportingText: String? = null,
    clearable: Boolean = true,
) {
    val context = LocalContext.current
    val is24Hour = remember(context) { DateFormat.is24HourFormat(context) }
    var showPicker by remember { mutableStateOf(false) }

    PickerField(
        label = label,
        value = if (value.isBlank()) "" else formatTimeLabel(value, is24Hour),
        placeholder = stringResource(R.string.components_not_set),
        onClick = { showPicker = true },
        modifier = modifier,
        supportingText = supportingText,
        trailingIcon = {
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = stringResource(R.string.components_pick, label),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
    )
    if (showPicker) {
        val initial = runCatching { Timezones.parseTime(value) }.getOrNull() ?: (9 to 0)
        val state = rememberTimePickerState(
            initialHour = initial.first,
            initialMinute = initial.second,
            is24Hour = is24Hour,
        )
        AlertDialog(
            onDismissRequest = { showPicker = false },
            title = { Text(label) },
            text = {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    TimePicker(state = state)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onValueChange(String.format(Locale.US, "%02d:%02d", state.hour, state.minute))
                    showPicker = false
                }) { Text(stringResource(R.string.action_ok)) }
            },
            dismissButton = {
                Row {
                    if (clearable && value.isNotBlank()) {
                        TextButton(onClick = {
                            onValueChange("")
                            showPicker = false
                        }) { Text(stringResource(R.string.action_clear)) }
                    }
                    TextButton(onClick = { showPicker = false }) {
                        Text(stringResource(R.string.action_cancel))
                    }
                }
            },
        )
    }
}

/** City part of an IANA zone id: `Europe/Warsaw` -> `Warsaw`. */
fun timezoneCity(id: String): String = id.substringAfterLast('/').replace('_', ' ')

/** Region part of an IANA zone id, or empty for a top-level zone like `UTC`. */
fun timezoneRegion(id: String): String = id.substringBeforeLast('/', missingDelimiterValue = "")

/** Current UTC offset label for a zone id, e.g. `UTC+01:00` or `UTC`. */
fun timezoneOffsetLabel(id: String, at: Instant = Instant.now()): String {
    val offset = runCatching { ZoneId.of(id).rules.getOffset(at) }.getOrNull() ?: return ""
    return if (offset.totalSeconds == 0) "UTC" else "UTC${offset.id}"
}

/** Lazily loads and sorts the IANA zone catalog off the main thread. */
private object TimezoneCatalog {
    @Volatile
    private var cached: List<String>? = null

    suspend fun zones(): List<String> = cached ?: withContext(Dispatchers.Default) {
        cached ?: ZoneId.getAvailableZoneIds()
            .filterNot { it.startsWith("SystemV/") }
            .sorted()
            .also { cached = it }
    }
}

/** A timezone picker field backed by a searchable list of IANA zones. */
@Composable
fun TimezoneField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showPicker by remember { mutableStateOf(false) }
    var zones by remember { mutableStateOf<List<String>?>(null) }

    LaunchedEffect(showPicker) {
        if (showPicker && zones == null) {
            zones = TimezoneCatalog.zones()
        }
    }

    val timezoneLabel = stringResource(R.string.components_timezone)
    PickerField(
        label = timezoneLabel,
        value = value.replace('_', ' '),
        placeholder = stringResource(R.string.components_choose_timezone),
        onClick = { showPicker = true },
        modifier = modifier,
        supportingText = stringResource(R.string.components_timezone_help),
        trailingIcon = {
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = stringResource(R.string.components_change_timezone),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
    )
    if (showPicker) {
        var query by remember { mutableStateOf("") }
        val now = remember { Instant.now() }
        val needle = query.trim().lowercase()
        val allZones = zones
        val filtered = remember(needle, allZones) {
            val base = allZones.orEmpty()
            if (needle.isEmpty()) {
                base
            } else {
                base.filter { id ->
                    id.lowercase().contains(needle) ||
                        timezoneCity(id).lowercase().contains(needle)
                }
            }
        }
        AlertDialog(
            onDismissRequest = { showPicker = false },
            title = { Text(timezoneLabel) },
            text = {
                Column(Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text(stringResource(R.string.components_search_timezone)) },
                        singleLine = true,
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    if (allZones == null) {
                        Box(
                            Modifier.fillMaxWidth().heightIn(min = 120.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator()
                        }
                    } else if (filtered.isEmpty()) {
                        Text(
                            stringResource(R.string.components_no_timezone_match, query),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 16.dp),
                        )
                    } else {
                        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
                            items(filtered, key = { it }) { id ->
                                val region = timezoneRegion(id)
                                val offset = timezoneOffsetLabel(id, now)
                                val secondary = listOfNotNull(
                                    region.takeIf { it.isNotBlank() },
                                    offset.takeIf { it.isNotBlank() },
                                ).joinToString(" · ")
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 56.dp)
                                        .selectable(
                                            selected = id == value,
                                            role = Role.RadioButton,
                                            onClick = {
                                                onValueChange(id)
                                                showPicker = false
                                            },
                                        )
                                        .padding(horizontal = 4.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            timezoneCity(id),
                                            style = MaterialTheme.typography.bodyLarge,
                                        )
                                        if (secondary.isNotBlank()) {
                                            Text(
                                                secondary,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                    if (id == value) {
                                        Icon(
                                            Icons.Default.Check,
                                            contentDescription = stringResource(R.string.components_selected),
                                            tint = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showPicker = false }) {
                    Text(stringResource(R.string.action_close))
                }
            },
        )
    }
}
