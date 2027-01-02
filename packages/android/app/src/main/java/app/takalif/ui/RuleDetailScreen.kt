package app.takalif.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.takalif.R
import app.takalif.core.CalendarKind
import app.takalif.core.Dates
import app.takalif.core.Occurrence
import app.takalif.core.OccurrenceStatus
import app.takalif.core.describeRRule
import app.takalif.data.RuleReport
import app.takalif.data.TakalifRepository

/**
 * Per-task detail: the same adherence ring and stacked bar as Stats, an
 * opt-in streak, and a status heatmap (or the same rows as a table) over a
 * selectable trailing range.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RuleDetailScreen(
    repo: TakalifRepository,
    ruleId: String,
    refreshToken: Int,
    onBack: () -> Unit,
    showBackButton: Boolean = true,
    weekStartsOn: WeekStart = WeekStart.MONDAY,
) {
    var today by remember { mutableStateOf<String?>(null) }
    var range by rememberSaveable { mutableStateOf(StatsRange.MONTH) }
    var showTable by rememberSaveable { mutableStateOf(false) }
    var report by remember { mutableStateOf<RuleReport?>(null) }
    var loaded by remember { mutableStateOf(false) }

    LaunchedEffect(refreshToken) {
        today = repo.today()
    }
    LaunchedEffect(refreshToken, today, range) {
        val t = today ?: return@LaunchedEffect
        report = repo.buildRuleReport(
            ruleId = ruleId,
            from = Dates.addDays(t, -range.spanDays),
            to = t,
        )
        loaded = true
    }

    BackHandler { onBack() }

    val data = report
    val locale = appLocale()
    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("rule-detail-list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "header") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (showBackButton) {
                        IconButton(onClick = onBack) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.action_back),
                            )
                        }
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            data?.rule?.title ?: stringResource(R.string.today_task_fallback),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        data?.let { loadedReport ->
                            Text(
                                describeRRule(
                                    loadedReport.rule.rrule,
                                    loadedReport.rule.calendar,
                                    locale,
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                data?.let { loadedReport ->
                    val rule = loadedReport.rule
                    val meta = listOfNotNull(
                        rule.category?.takeIf { it.isNotBlank() },
                        when {
                            !rule.active -> stringResource(R.string.rule_archived)
                            rule.paused -> stringResource(R.string.rule_paused)
                            else -> null
                        },
                        if (rule.calendar != CalendarKind.GREGORIAN) localizedCalendarLabel(rule.calendar) else null,
                        rule.dueTime?.let { stringResource(R.string.due_at, it) },
                        rule.reminderTime?.let { stringResource(R.string.reminds_at, it) },
                    )
                    if (meta.isNotEmpty()) {
                        Text(
                            meta.joinToString(" · "),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        "${formatDateMedium(loadedReport.from, locale)} – ${formatDateMedium(loadedReport.to, locale)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        item(key = "range") {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                StatsRange.entries.forEach { r ->
                    FilterChip(
                        selected = range == r,
                        onClick = { range = r },
                        label = { Text(statsRangeLabel(r)) },
                    )
                }
            }
        }

        if (data == null) {
            item(key = "loading") {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (loaded) {
                        Text(
                            stringResource(R.string.rule_not_found),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        CircularProgressIndicator()
                    }
                }
            }
        } else {
            item(key = "summary") {
                AdherenceSummaryCard(data.summary)
            }

            val streak = data.streak
            if (streak != null) {
                item(key = "streak") {
                    Card(Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                stringResource(R.string.rule_streak),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                stringResource(R.string.rule_current_best, streak.current, streak.best),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            streak.longestRunStart?.let { start ->
                                Text(
                                    stringResource(
                                        R.string.rule_best_run_started,
                                        formatDateMedium(start, locale),
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            item(key = "history-header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(
                            if (showTable) R.string.rule_occurrences else R.string.rule_heatmap,
                        ),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { showTable = !showTable }) {
                        Text(
                            stringResource(
                                if (showTable) R.string.rule_view_heatmap else R.string.rule_view_table,
                            ),
                        )
                    }
                }
            }

            if (showTable) {
                val rows = data.occurrences.sortedByDescending { it.scheduledDate }
                if (rows.isEmpty()) {
                    item(key = "no-occurrences") {
                        Text(
                            stringResource(R.string.rule_no_occurrences),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    items(rows, key = { "${it.id}-${it.scheduledDate}" }) { occ ->
                        OccurrenceTableRow(occ)
                    }
                }
            } else {
                item(key = "heatmap") {
                    Card(Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            OccurrenceHeatmap(data, weekStartsOn)
                        }
                    }
                }
            }

            item(key = "bottom-spacer") {
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun OccurrenceTableRow(occ: Occurrence) {
    val locale = appLocale()
    Card(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            StatusGlyph(
                status = occ.status,
                size = 15.dp,
                contentDescription = localizedStatusLabel(occ.status),
            )
            Column(Modifier.weight(1f)) {
                Text(
                    formatDayLabel(occ.scheduledDate, locale),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                )
                val details = listOfNotNull(
                    localizedStatusLabel(occ.status),
                    occ.dueTime?.let { stringResource(R.string.due_at, it) },
                    occ.note?.takeIf { it.isNotBlank() },
                )
                Text(
                    details.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private val HEATMAP_CELL = 14.dp
private val HEATMAP_GAP = 3.dp
private val HEATMAP_PITCH = HEATMAP_CELL + HEATMAP_GAP

/**
 * Week-column heatmap: seven rows (Monday..Sunday), columns are weeks, cells
 * are coloured by the occurrence status or neutral when nothing was expected.
 * Horizontal scrolling is safe here because this is a full-screen detail view,
 * not a pager page.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OccurrenceHeatmap(
    report: RuleReport,
    weekStartsOn: WeekStart = WeekStart.MONDAY,
) {
    val locale = appLocale()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val doneColor = statusColor(OccurrenceStatus.DONE)
    val missedColor = statusColor(OccurrenceStatus.MISSED)
    val skippedColor = statusColor(OccurrenceStatus.SKIPPED)
    val pendingColor = statusColor(OccurrenceStatus.PENDING)
    val neutralColor = MaterialTheme.colorScheme.outlineVariant
    val byDate = remember(report.occurrences) {
        report.occurrences.associateBy { it.scheduledDate }
    }
    val start = remember(report.from, weekStartsOn) {
        weekStart(report.from, weekStartsOn.firstDay)
    }
    val lastMonday = remember(report.to, weekStartsOn) {
        weekStart(report.to, weekStartsOn.firstDay)
    }
    val weeks = remember(start, lastMonday) {
        ((Dates.daysBetween(start, lastMonday) / 7) + 1).coerceAtLeast(1)
    }
    val counts = report.summary.counts
    val summary = stringResource(
        R.string.rule_heatmap_summary,
        formatDateMedium(report.from, locale),
        formatDateMedium(report.to, locale),
        counts.done,
        counts.missed,
        counts.skipped,
        counts.pending,
    )
    val gridWidth = HEATMAP_PITCH * weeks - HEATMAP_GAP
    val gridHeight = HEATMAP_PITCH * 7 - HEATMAP_GAP

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
        ) {
            Canvas(
                modifier = Modifier
                    .width(gridWidth)
                    .height(gridHeight)
                    .testTag("rule-heatmap")
                    .semantics { contentDescription = summary },
            ) {
                val cellPx = HEATMAP_CELL.toPx()
                val gapPx = HEATMAP_GAP.toPx()
                val pitchPx = cellPx + gapPx
                val radius = CornerRadius(3.dp.toPx())
                val cellSize = Size(cellPx, cellPx)
                for (week in 0 until weeks) {
                    val column = if (rtl) weeks - 1 - week else week
                    for (dow in 0..6) {
                        val day = Dates.addDays(start, week * 7 + dow)
                        if (day < report.from || day > report.to) continue
                        val topLeft = Offset(column * pitchPx, dow * pitchPx)
                        val occ = byDate[day]
                        if (occ == null) {
                            drawRoundRect(
                                color = neutralColor.copy(alpha = 0.35f),
                                topLeft = topLeft,
                                size = cellSize,
                                cornerRadius = radius,
                            )
                        } else {
                            val color = when (occ.status) {
                                OccurrenceStatus.DONE -> doneColor
                                OccurrenceStatus.MISSED -> missedColor
                                OccurrenceStatus.SKIPPED -> skippedColor
                                OccurrenceStatus.PENDING -> pendingColor
                            }
                            if (occ.status == OccurrenceStatus.PENDING) {
                                drawRoundRect(
                                    color = color.copy(alpha = 0.3f),
                                    topLeft = topLeft,
                                    size = cellSize,
                                    cornerRadius = radius,
                                )
                                val inset = 1.5.dp.toPx()
                                drawRoundRect(
                                    color = color,
                                    topLeft = Offset(topLeft.x + inset, topLeft.y + inset),
                                    size = Size(cellPx - inset * 2, cellPx - inset * 2),
                                    cornerRadius = radius,
                                    style = Stroke(width = 1.2.dp.toPx()),
                                )
                            } else {
                                drawRoundRect(
                                    color = color,
                                    topLeft = topLeft,
                                    size = cellSize,
                                    cornerRadius = radius,
                                )
                            }
                        }
                    }
                }
            }
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            listOf(
                OccurrenceStatus.DONE,
                OccurrenceStatus.MISSED,
                OccurrenceStatus.SKIPPED,
                OccurrenceStatus.PENDING,
            ).forEach { status ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    StatusGlyph(status = status, size = 11.dp)
                    Text(
                        localizedStatusLabel(status),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(
                    Modifier
                        .width(11.dp)
                        .height(11.dp)
                        .padding(0.dp),
                ) {
                    Canvas(Modifier.fillMaxSize()) {
                        drawRoundRect(
                            color = neutralColor.copy(alpha = 0.5f),
                            cornerRadius = CornerRadius(2.dp.toPx()),
                        )
                    }
                }
                Text(
                    stringResource(R.string.rule_none),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Text(
            stringResource(R.string.rule_weeks_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
