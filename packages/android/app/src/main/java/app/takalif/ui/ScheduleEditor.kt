package app.takalif.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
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
import app.takalif.core.Dates
import app.takalif.core.EndMode
import app.takalif.core.MonthMode
import app.takalif.core.MonthlyDayMode
import app.takalif.core.NTH_ORDINALS
import app.takalif.core.PresetKind
import app.takalif.core.ScheduleSpec
import app.takalif.core.WEEKDAYS_LIST
import app.takalif.core.WeekdayKey
import app.takalif.core.buildRRule
import app.takalif.core.calendarMonthName
import app.takalif.core.parseScheduleSpec
import app.takalif.core.validateRRule
import java.time.DayOfWeek

/**
 * Friendly recurrence builder: plain-language presets, tap-to-pick weekdays
 * and month days, monthly nth-weekday / last-day anchors, an optional month
 * filter ("every month except December"), ends controls and an opt-in raw
 * RRULE editor for truly advanced rules.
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
                            modifier = Modifier.weight(1f).height(48.dp),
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
                Text("Repeat by", style = MaterialTheme.typography.labelLarge)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    MonthlyDayMode.entries.forEach { mode ->
                        FilterChip(
                            selected = spec.monthlyDayMode == mode,
                            onClick = {
                                if (spec.monthlyDayMode != mode) {
                                    onSpecChange(spec.withMonthlyDayMode(mode, dtstart))
                                }
                            },
                            label = { Text(mode.label) },
                        )
                    }
                }
                when (spec.monthlyDayMode) {
                    MonthlyDayMode.DAYS -> {
                        Text("Days of the month", style = MaterialTheme.typography.labelLarge)
                        MonthDayGrid(spec = spec, onSpecChange = onSpecChange)
                        Text(
                            "Months without that day skip it — the 31st never moves to the 30th.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    MonthlyDayMode.NTH_WEEKDAY -> {
                        Text("Which one", style = MaterialTheme.typography.labelLarge)
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            NTH_ORDINALS.forEach { ordinal ->
                                FilterChip(
                                    selected = spec.nthOrdinal == ordinal,
                                    onClick = { onSpecChange(spec.copy(nthOrdinal = ordinal)) },
                                    label = { Text(ordinalLabel(ordinal)) },
                                )
                            }
                        }
                        Text("Weekday", style = MaterialTheme.typography.labelLarge)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            WEEKDAYS_LIST.forEach { day ->
                                ToggleCell(
                                    label = day.label,
                                    selected = spec.nthWeekday == day,
                                    onClick = { onSpecChange(spec.copy(nthWeekday = day)) },
                                    modifier = Modifier.weight(1f).height(48.dp),
                                )
                            }
                        }
                        Text(
                            "For example, the second Tuesday of every selected month.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    MonthlyDayMode.LAST_DAY -> Text(
                        "The last calendar day of every selected month.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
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

        EndPicker(
            spec = spec,
            onSpecChange = onSpecChange,
            dtstart = dtstart,
        )

        TextButton(
            onClick = {
                onSpecChange(spec.copy(kind = PresetKind.CUSTOM, custom = buildRRule(spec)))
            },
            contentPadding = PaddingValues(horizontal = 4.dp),
        ) { Text("Advanced: edit RRULE") }
    }
}

private fun ScheduleSpec.withMonthlyDayMode(mode: MonthlyDayMode, dtstart: String): ScheduleSpec =
    copy(
        monthlyDayMode = mode,
        nthWeekday = if (mode == MonthlyDayMode.NTH_WEEKDAY) {
            nthWeekday ?: weekdayOf(dtstart)
        } else {
            nthWeekday
        },
        nthOrdinal = nthOrdinal.takeIf { it in NTH_ORDINALS } ?: 1,
    )

private fun weekdayOf(date: String): WeekdayKey = runCatching {
    when (Dates.parseDate(date).dayOfWeek) {
        DayOfWeek.MONDAY -> WeekdayKey.MO
        DayOfWeek.TUESDAY -> WeekdayKey.TU
        DayOfWeek.WEDNESDAY -> WeekdayKey.WE
        DayOfWeek.THURSDAY -> WeekdayKey.TH
        DayOfWeek.FRIDAY -> WeekdayKey.FR
        DayOfWeek.SATURDAY -> WeekdayKey.SA
        DayOfWeek.SUNDAY -> WeekdayKey.SU
    }
}.getOrDefault(WeekdayKey.MO)

private fun ordinalLabel(ordinal: Int): String = when (ordinal) {
    1 -> "First"
    2 -> "Second"
    3 -> "Third"
    4 -> "Fourth"
    -1 -> "Last"
    else -> ordinal.toString()
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MonthDayGrid(
    spec: ScheduleSpec,
    onSpecChange: (ScheduleSpec) -> Unit,
) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        (1..31).forEach { day ->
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
                modifier = Modifier.size(48.dp),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EndPicker(
    spec: ScheduleSpec,
    onSpecChange: (ScheduleSpec) -> Unit,
    dtstart: String,
) {
    Text("Ends", style = MaterialTheme.typography.labelLarge)
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        EndMode.entries.forEach { mode ->
            FilterChip(
                selected = spec.endMode == mode,
                onClick = {
                    if (spec.endMode != mode) {
                        onSpecChange(
                            spec.copy(
                                endMode = mode,
                                endDate = if (
                                    mode == EndMode.ON_DATE && !Dates.isValidDate(spec.endDate)
                                ) {
                                    defaultEndDate(dtstart)
                                } else {
                                    spec.endDate
                                },
                                endCount = if (mode == EndMode.AFTER_COUNT && spec.endCount < 1) {
                                    10
                                } else {
                                    spec.endCount
                                },
                            ),
                        )
                    }
                },
                label = { Text(mode.label) },
            )
        }
    }
    when (spec.endMode) {
        EndMode.NEVER -> Text(
            "Repeats until you pause or archive it.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        EndMode.ON_DATE -> DateField(
            label = "End date",
            value = spec.endDate,
            onValueChange = { onSpecChange(spec.copy(endDate = it)) },
        )
        EndMode.AFTER_COUNT -> CountStepper(
            count = spec.endCount,
            onChange = { onSpecChange(spec.copy(endCount = it)) },
        )
    }
}

private fun defaultEndDate(dtstart: String): String = runCatching {
    Dates.formatDate(Dates.parseDate(dtstart).plusYears(1))
}.getOrDefault("")

@Composable
private fun CountStepper(
    count: Int,
    onChange: (Int) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text("Stop after", style = MaterialTheme.typography.bodyMedium)
        IconButton(
            onClick = { onChange(maxOf(1, count - 1)) },
            enabled = count > 1,
            modifier = Modifier.semantics { contentDescription = "Decrease occurrence count" },
        ) {
            Text("−", style = MaterialTheme.typography.titleLarge)
        }
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(min = 32.dp),
        )
        IconButton(
            onClick = { onChange((count + 1).coerceAtMost(999)) },
            modifier = Modifier.semantics { contentDescription = "Increase occurrence count" },
        ) {
            Text("+", style = MaterialTheme.typography.titleLarge)
        }
        Text(
            text = if (count == 1) "time" else "times",
            style = MaterialTheme.typography.bodyMedium,
        )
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
        modifier = modifier.heightIn(min = 48.dp),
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
