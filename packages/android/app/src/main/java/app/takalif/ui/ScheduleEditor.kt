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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.takalif.R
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
    val context = LocalContext.current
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
                    label = { Text(presetLabel(context, kind)) },
                )
            }
        }

        when (spec.kind) {
            PresetKind.DAILY -> IntervalStepper(
                interval = spec.interval,
                onChange = { onSpecChange(spec.copy(interval = it)) },
                unit = context.getString(R.string.sched_unit_day),
            )
            PresetKind.WEEKDAYS -> Text(
                context.getString(R.string.sched_weekdays_help),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            PresetKind.WEEKLY -> {
                Text(context.getString(R.string.sched_repeat_on), style = MaterialTheme.typography.labelLarge)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    WEEKDAYS_LIST.forEach { day ->
                        ToggleCell(
                            label = weekdayLabel(context, day),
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
                    unit = context.getString(R.string.sched_unit_week),
                )
            }
            PresetKind.MONTHLY -> {
                Text(context.getString(R.string.sched_repeat_by), style = MaterialTheme.typography.labelLarge)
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
                            label = { Text(monthlyModeLabel(context, mode)) },
                        )
                    }
                }
                when (spec.monthlyDayMode) {
                    MonthlyDayMode.DAYS -> {
                        Text(
                            context.getString(R.string.sched_days_of_month),
                            style = MaterialTheme.typography.labelLarge,
                        )
                        MonthDayGrid(spec = spec, onSpecChange = onSpecChange)
                        Text(
                            context.getString(R.string.sched_days_help),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    MonthlyDayMode.NTH_WEEKDAY -> {
                        Text(
                            context.getString(R.string.sched_which_one),
                            style = MaterialTheme.typography.labelLarge,
                        )
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            NTH_ORDINALS.forEach { ordinal ->
                                FilterChip(
                                    selected = spec.nthOrdinal == ordinal,
                                    onClick = { onSpecChange(spec.copy(nthOrdinal = ordinal)) },
                                    label = { Text(ordinalLabel(context, ordinal)) },
                                )
                            }
                        }
                        Text(
                            context.getString(R.string.sched_weekday),
                            style = MaterialTheme.typography.labelLarge,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            WEEKDAYS_LIST.forEach { day ->
                                ToggleCell(
                                    label = weekdayLabel(context, day),
                                    selected = spec.nthWeekday == day,
                                    onClick = { onSpecChange(spec.copy(nthWeekday = day)) },
                                    modifier = Modifier.weight(1f).height(48.dp),
                                )
                            }
                        }
                        Text(
                            context.getString(R.string.sched_nth_help),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    MonthlyDayMode.LAST_DAY -> Text(
                        context.getString(R.string.sched_last_help),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IntervalStepper(
                    interval = spec.interval,
                    onChange = { onSpecChange(spec.copy(interval = it)) },
                    unit = context.getString(R.string.sched_unit_month),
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
        ) { Text(context.getString(R.string.sched_advanced)) }
    }
}

private fun presetLabel(context: android.content.Context, kind: PresetKind): String = context.getString(
    when (kind) {
        PresetKind.DAILY -> R.string.sched_preset_daily
        PresetKind.WEEKDAYS -> R.string.sched_preset_weekdays
        PresetKind.WEEKLY -> R.string.sched_preset_weekly
        PresetKind.MONTHLY -> R.string.sched_preset_monthly
        PresetKind.CUSTOM -> R.string.sched_preset_custom
    },
)

private fun monthlyModeLabel(context: android.content.Context, mode: MonthlyDayMode): String =
    context.getString(
    when (mode) {
        MonthlyDayMode.DAYS -> R.string.sched_day_mode_days
        MonthlyDayMode.NTH_WEEKDAY -> R.string.sched_day_mode_nth
        MonthlyDayMode.LAST_DAY -> R.string.sched_day_mode_last
    },
)

private fun endModeLabel(context: android.content.Context, mode: EndMode): String =
    context.getString(
    when (mode) {
        EndMode.NEVER -> R.string.sched_end_never
        EndMode.ON_DATE -> R.string.sched_end_on_date
        EndMode.AFTER_COUNT -> R.string.sched_end_after
    },
)

private fun weekdayLabel(context: android.content.Context, day: WeekdayKey): String =
    context.getString(
    when (day) {
        WeekdayKey.MO -> R.string.weekday_mo
        WeekdayKey.TU -> R.string.weekday_tu
        WeekdayKey.WE -> R.string.weekday_we
        WeekdayKey.TH -> R.string.weekday_th
        WeekdayKey.FR -> R.string.weekday_fr
        WeekdayKey.SA -> R.string.weekday_sa
        WeekdayKey.SU -> R.string.weekday_su
    },
)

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

private fun ordinalLabel(context: android.content.Context, ordinal: Int): String = when (ordinal) {
    1 -> context.getString(R.string.sched_first)
    2 -> context.getString(R.string.sched_second)
    3 -> context.getString(R.string.sched_third)
    4 -> context.getString(R.string.sched_fourth)
    -1 -> context.getString(R.string.sched_last)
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
    val context = LocalContext.current
    Text(context.getString(R.string.sched_ends), style = MaterialTheme.typography.labelLarge)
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
                label = { Text(endModeLabel(context, mode)) },
            )
        }
    }
    when (spec.endMode) {
        EndMode.NEVER -> Text(
            context.getString(R.string.sched_until_you_pause),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        EndMode.ON_DATE -> DateField(
            label = context.getString(R.string.sched_end_date),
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
    val context = LocalContext.current
    val decreaseCountLabel = context.getString(R.string.sched_decrease_count)
    val increaseCountLabel = context.getString(R.string.sched_increase_count)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(context.getString(R.string.sched_stop_after), style = MaterialTheme.typography.bodyMedium)
        IconButton(
            onClick = { onChange(maxOf(1, count - 1)) },
            enabled = count > 1,
            modifier = Modifier.semantics {
                contentDescription = decreaseCountLabel
            },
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
            modifier = Modifier.semantics {
                contentDescription = increaseCountLabel
            },
        ) {
            Text("+", style = MaterialTheme.typography.titleLarge)
        }
        Text(
            text = context.getString(
                if (count == 1) R.string.sched_time else R.string.sched_times,
            ),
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
    val context = LocalContext.current
    OutlinedTextField(
        value = spec.custom,
        onValueChange = { onSpecChange(spec.copy(custom = it)) },
        label = { Text(context.getString(R.string.sched_rrule)) },
        placeholder = { Text("FREQ=WEEKLY;BYDAY=TU;INTERVAL=2") },
        supportingText = {
            Text(
                context.getString(
                    if (spec.custom.isBlank() || validateRRule(spec.custom, dtstart)) {
                        R.string.sched_rrule_help
                    } else {
                        R.string.sched_invalid
                    },
                ),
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
        ) { Text(context.getString(R.string.sched_use_simple)) }
    } else {
        Text(
            context.getString(R.string.sched_custom_note),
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
    val context = LocalContext.current
    val locale = appLocale()
    Text(context.getString(R.string.sched_months), style = MaterialTheme.typography.labelLarge)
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
                        context.getString(
                            when (mode) {
                                MonthMode.ALL -> R.string.sched_every_month
                                MonthMode.ONLY -> R.string.sched_only_these
                                MonthMode.EXCEPT -> R.string.sched_except_these
                            },
                        ),
                    )
                },
            )
        }
    }
    if (spec.monthMode != MonthMode.ALL) {
        Text(
            context.getString(
                if (spec.monthMode == MonthMode.ONLY) {
                    R.string.sched_pick_months_include
                } else {
                    R.string.sched_pick_months_skip
                },
            ),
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
                    label = { Text(calendarMonthName(month, calendar, locale)) },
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
    val context = LocalContext.current
    val decreaseLabel = context.getString(R.string.sched_decrease_interval)
    val increaseLabel = context.getString(R.string.sched_increase_interval)
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(context.getString(R.string.sched_every), style = MaterialTheme.typography.bodyMedium)
        IconButton(
            onClick = { onChange(maxOf(1, interval - 1)) },
            enabled = interval > 1,
            modifier = Modifier.semantics { contentDescription = decreaseLabel },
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
            modifier = Modifier.semantics { contentDescription = increaseLabel },
        ) {
            Text("+", style = MaterialTheme.typography.titleLarge)
        }
        Text(
            text = if (interval == 1) unit else "$unit ${interval}",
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
