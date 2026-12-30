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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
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
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            data?.rule?.title ?: "Task",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        data?.let { loadedReport ->
                            Text(
                                describeRRule(loadedReport.rule.rrule, loadedReport.rule.calendar),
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
                        if (!rule.active) "Archived" else if (rule.paused) "Paused" else null,
                        if (rule.calendar != CalendarKind.GREGORIAN) calendarLabel(rule.calendar) else null,
                        rule.dueTime?.let { "due $it" },
                        rule.reminderTime?.let { "reminds $it" },
                    )
                    if (meta.isNotEmpty()) {
                        Text(
                            meta.joinToString(" · "),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        "${formatDateMedium(loadedReport.from)} – ${formatDateMedium(loadedReport.to)}",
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
                        label = { Text(r.label) },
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
                            "Task not found.",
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
                                "Streak",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                "Current ${streak.current} · Best ${streak.best}",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            streak.longestRunStart?.let { start ->
                                Text(
                                    "Best run started ${formatDateMedium(start)}",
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
                        if (showTable) "Occurrences" else "Heatmap",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { showTable = !showTable }) {
                        Text(if (showTable) "View heatmap" else "View as table")
                    }
                }
            }

            if (showTable) {
                val rows = data.occurrences.sortedByDescending { it.scheduledDate }
                if (rows.isEmpty()) {
                    item(key = "no-occurrences") {
                        Text(
                            "No occurrences in this range.",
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
                            OccurrenceHeatmap(data)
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
    Card(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            StatusGlyph(
                status = occ.status,
                size = 15.dp,
                contentDescription = statusLabel(occ.status),
            )
            Column(Modifier.weight(1f)) {
                Text(
                    formatDayLabel(occ.scheduledDate),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                )
                val details = listOfNotNull(
                    statusLabel(occ.status),
                    occ.dueTime?.let { "due $it" },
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
private fun OccurrenceHeatmap(report: RuleReport) {
    val doneColor = statusColor(OccurrenceStatus.DONE)
    val missedColor = statusColor(OccurrenceStatus.MISSED)
    val skippedColor = statusColor(OccurrenceStatus.SKIPPED)
    val pendingColor = statusColor(OccurrenceStatus.PENDING)
    val neutralColor = MaterialTheme.colorScheme.outlineVariant
    val byDate = remember(report.occurrences) {
        report.occurrences.associateBy { it.scheduledDate }
    }
    val start = remember(report.from) { weekStart(report.from) }
    val lastMonday = remember(report.to) { weekStart(report.to) }
    val weeks = remember(start, lastMonday) {
        ((Dates.daysBetween(start, lastMonday) / 7) + 1).coerceAtLeast(1)
    }
    val counts = report.summary.counts
    val summary = "Heatmap from ${formatDateMedium(report.from)} to ${formatDateMedium(report.to)}: " +
        "${counts.done} done, ${counts.missed} missed, ${counts.skipped} skipped, ${counts.pending} pending."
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
                    for (dow in 0..6) {
                        val day = Dates.addDays(start, week * 7 + dow)
                        if (day < report.from || day > report.to) continue
                        val topLeft = Offset(week * pitchPx, dow * pitchPx)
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
                        statusLabel(status),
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
                    "None",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Text(
            "Weeks run Monday to Sunday; cells cover this range only.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
