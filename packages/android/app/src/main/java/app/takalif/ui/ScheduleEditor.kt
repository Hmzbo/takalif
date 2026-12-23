package app.takalif.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.takalif.core.CalendarKind
import app.takalif.core.MonthMode
import app.takalif.core.PresetKind
import app.takalif.core.ScheduleSpec
import app.takalif.core.WEEKDAYS_LIST
import app.takalif.core.buildRRule
import app.takalif.core.calendarMonthName
import app.takalif.core.parseScheduleSpec
import app.takalif.core.validateRRule

/**
 * Friendly recurrence builder: plain-language presets, tap-to-pick weekdays
 * and month days, an optional month filter ("every month except December")
 * and an opt-in raw RRULE editor for advanced rules.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScheduleEditor(
    spec: ScheduleSpec,
    onSpecChange: (ScheduleSpec) -> Unit,
    calendar: CalendarKind,
    dtstart: String,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (spec.kind == PresetKind.CUSTOM) {
            AdvancedScheduleEditor(spec, onSpecChange, dtstart)
            return@Column
        }

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            PresetKind.entries.filter { it != PresetKind.CUSTOM }.forEach { kind ->
                FilterChip(
                    selected = spec.kind == kind,
                    onClick = {
                        if (spec.kind != kind) {
                            onSpecChange(spec.copy(kind = kind))
                        }
                    },
                    label = { Text(kind.label) },
                )
            }
        }

        when (spec.kind) {
            PresetKind.DAILY -> IntervalStepper(
                interval = spec.interval,
                onChange = { onSpecChange(spec.copy(interval = it)) },
                unit = "day",
            )
            PresetKind.WEEKDAYS -> Text(
                "Monday to Friday, every week.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            PresetKind.WEEKLY -> {
                Text("Repeat on", style = MaterialTheme.typography.labelLarge)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    WEEKDAYS_LIST.forEach { day ->
                        ToggleCell(
                            label = day.label,
                            selected = day in spec.days,
                            onClick = {
                                val next = if (day in spec.days) spec.days - day else spec.days + day
                                onSpecChange(spec.copy(days = next))
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                IntervalStepper(
                    interval = spec.interval,
                    onChange = { onSpecChange(spec.copy(interval = it)) },
                    unit = "week",
                )
            }
            PresetKind.MONTHLY -> {
                Text("Days of the month", style = MaterialTheme.typography.labelLarge)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    (1..31).chunked(7).forEach { rowDays ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            rowDays.forEach { day ->
                                ToggleCell(
                                    label = day.toString(),
                                    selected = day in spec.monthDays,
                                    onClick = {
                                        val next = if (day in spec.monthDays) {
                                            spec.monthDays - day
                                        } else {
                                            spec.monthDays + day
                                        }
                                        onSpecChange(spec.copy(monthDays = next))
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            repeat(7 - rowDays.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
                Text(
                    "Months without that day skip it — the 31st never moves to the 30th.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                IntervalStepper(
                    interval = spec.interval,
                    onChange = { onSpecChange(spec.copy(interval = it)) },
                    unit = "month",
                )
                MonthFilter(
                    spec = spec,
                    onSpecChange = onSpecChange,
                    calendar = calendar,
                )
            }
            PresetKind.CUSTOM -> Unit
        }

        TextButton(
            onClick = {
                onSpecChange(spec.copy(kind = PresetKind.CUSTOM, custom = buildRRule(spec)))
            },
            contentPadding = PaddingValues(horizontal = 4.dp),
        ) { Text("Advanced: edit RRULE") }
    }
}

@Composable
private fun AdvancedScheduleEditor(
    spec: ScheduleSpec,
    onSpecChange: (ScheduleSpec) -> Unit,
    dtstart: String,
) {
    OutlinedTextField(
        value = spec.custom,
        onValueChange = { onSpecChange(spec.copy(custom = it)) },
        label = { Text("RRULE") },
        placeholder = { Text("FREQ=WEEKLY;BYDAY=TU;INTERVAL=2") },
        supportingText = {
            Text(
                if (spec.custom.isBlank() || validateRRule(spec.custom, dtstart)) {
                    "Raw RFC 5545 recurrence rule."
                } else {
                    "This is not a valid or supported RRULE."
                },
            )
        },
        isError = spec.custom.isNotBlank() && !validateRRule(spec.custom, dtstart),
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
        modifier = Modifier.fillMaxWidth(),
    )
    val parsed = parseScheduleSpec(spec.custom)
    if (parsed != null) {
        TextButton(
            onClick = { onSpecChange(parsed) },
            contentPadding = PaddingValues(horizontal = 4.dp),
        ) { Text("Use simple builder") }
    } else {
        Text(
            "This schedule uses options the simple builder does not cover. Keep editing it here, or switch to a simple schedule.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MonthFilter(
    spec: ScheduleSpec,
    onSpecChange: (ScheduleSpec) -> Unit,
    calendar: CalendarKind,
) {
    Text("Months", style = MaterialTheme.typography.labelLarge)
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        MonthMode.entries.forEach { mode ->
            FilterChip(
                selected = spec.monthMode == mode,
                onClick = { onSpecChange(spec.copy(monthMode = mode)) },
                label = {
                    Text(
                        when (mode) {
                            MonthMode.ALL -> "Every month"
                            MonthMode.ONLY -> "Only these"
                            MonthMode.EXCEPT -> "Except these"
                        },
                    )
                },
            )
        }
    }
    if (spec.monthMode != MonthMode.ALL) {
        Text(
            if (spec.monthMode == MonthMode.ONLY) {
                "Pick the months to include."
            } else {
                "Pick the months to skip — for example December."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            (1..12).forEach { month ->
                FilterChip(
                    selected = month in spec.selectedMonths,
                    onClick = {
                        val next = if (month in spec.selectedMonths) {
                            spec.selectedMonths - month
                        } else {
                            spec.selectedMonths + month
                        }
                        onSpecChange(spec.copy(selectedMonths = next))
                    },
                    label = { Text(calendarMonthName(month, calendar)) },
                )
            }
        }
    }
}

@Composable
private fun IntervalStepper(
    interval: Int,
    onChange: (Int) -> Unit,
    unit: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text("Every", style = MaterialTheme.typography.bodyMedium)
        IconButton(
            onClick = { onChange(maxOf(1, interval - 1)) },
            enabled = interval > 1,
            modifier = Modifier.semantics { contentDescription = "Decrease interval" },
        ) {
            Text("−", style = MaterialTheme.typography.titleLarge)
        }
        Text(
            text = interval.toString(),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(min = 28.dp),
        )
        IconButton(
            onClick = { onChange((interval + 1).coerceAtMost(99)) },
            modifier = Modifier.semantics { contentDescription = "Increase interval" },
        ) {
            Text("+", style = MaterialTheme.typography.titleLarge)
        }
        Text(
            text = if (interval == 1) unit else "${unit}s",
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
private fun ToggleCell(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(10.dp)
    Surface(
        modifier = modifier.height(44.dp),
        shape = shape,
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        },
        border = BorderStroke(
            1.dp,
            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .toggleable(value = selected, role = Role.Checkbox, onValueChange = { onClick() }),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (selected) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
            )
        }
    }
}
