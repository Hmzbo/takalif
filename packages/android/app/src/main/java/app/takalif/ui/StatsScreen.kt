package app.takalif.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.takalif.core.Dates
import app.takalif.core.PeriodReport
import app.takalif.core.RuleBreakdown
import app.takalif.data.TakalifRepository

enum class StatsRange(val label: String, val spanDays: Int) {
    WEEK("Week", 6),
    MONTH("Month", 29),
    QUARTER("Quarter", 89),
    YEAR("Year", 364),
}

/**
 * Statistics: overall adherence (ring + stacked bar with direct labels), a
 * range-aware trend (daily/weekly/monthly), and a per-rule breakdown that can
 * switch between cards and a compact table. Tapping a task opens its detail.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun StatsScreen(
    repo: TakalifRepository,
    refreshToken: Int,
    onOpenRule: (String) -> Unit = {},
) {
    var today by remember { mutableStateOf<String?>(null) }
    var range by rememberSaveable { mutableStateOf(StatsRange.MONTH) }
    var showTable by rememberSaveable { mutableStateOf(false) }
    var report by remember { mutableStateOf<PeriodReport?>(null) }

    LaunchedEffect(refreshToken) {
        today = repo.today()
    }
    LaunchedEffect(refreshToken, today, range) {
        val t = today ?: return@LaunchedEffect
        report = repo.buildPeriodReport(Dates.addDays(t, -range.spanDays), t)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            "Adherence",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
        )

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

        val data = report
        if (data == null) {
            Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return@Column
        }

        AdherenceSummaryCard(data.overall)

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Trend",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            Text(
                data.trendUnit.label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val hasTrend = data.trend.any { it.adherence != null }
        Card(Modifier.fillMaxWidth()) {
            if (!hasTrend) {
                Text(
                    "No elapsed occurrences in this range.",
                    modifier = Modifier.padding(16.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                TrendList(
                    trend = data.trend,
                    unit = data.trendUnit,
                    rangeTo = data.to,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Tasks",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f),
            )
            if (data.perRule.isNotEmpty()) {
                TextButton(onClick = { showTable = !showTable }) {
                    Text(if (showTable) "View as cards" else "View as table")
                }
            }
        }
        if (data.perRule.isEmpty()) {
            Text(
                "Nothing elapsed in this range yet.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else if (showTable) {
            RuleStatsTable(data.perRule, onOpenRule)
        } else {
            data.perRule.forEach { rule ->
                RuleStatsCard(rule, onClick = { onOpenRule(rule.ruleId) })
            }
        }
    }
}

@Composable
private fun RuleStatsCard(
    rule: RuleBreakdown,
    onClick: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("stat-card-${rule.ruleId}")
            .clickable(onClickLabel = "Open details", onClick = onClick),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    rule.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    formatAdherence(rule.summary.adherence),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                formatCounts(rule.summary.counts),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            AdherenceStackedBar(rule.summary.counts, barHeight = 8.dp)
            rule.streak?.let { streak ->
                Text(
                    "${streak.current}-day streak · best ${streak.best}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun RuleStatsTable(
    rules: List<RuleBreakdown>,
    onOpenRule: (String) -> Unit,
) {
    val dividerColor = MaterialTheme.colorScheme.outlineVariant
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                TableCell("Task", Modifier.weight(2.4f), header = true)
                TableCell("Rate", Modifier.weight(1f), header = true, alignEnd = true)
                TableCell("Done", Modifier.weight(0.9f), header = true, alignEnd = true)
                TableCell("Missed", Modifier.weight(1f), header = true, alignEnd = true)
                TableCell("Skipped", Modifier.weight(1f), header = true, alignEnd = true)
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(dividerColor))
            rules.forEachIndexed { index, rule ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClickLabel = "Open details") { onOpenRule(rule.ruleId) }
                        .padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        rule.title,
                        modifier = Modifier.weight(2.4f).padding(end = 4.dp),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        maxLines = 2,
                    )
                    TableCell(
                        formatAdherence(rule.summary.adherence),
                        Modifier.weight(1f),
                        alignEnd = true,
                        bold = true,
                    )
                    TableCell(rule.summary.counts.done.toString(), Modifier.weight(0.9f), alignEnd = true)
                    TableCell(rule.summary.counts.missed.toString(), Modifier.weight(1f), alignEnd = true)
                    TableCell(rule.summary.counts.skipped.toString(), Modifier.weight(1f), alignEnd = true)
                }
                if (index != rules.lastIndex) {
                    Box(Modifier.fillMaxWidth().height(1.dp).background(dividerColor))
                }
            }
        }
    }
}

@Composable
private fun TableCell(
    text: String,
    modifier: Modifier = Modifier,
    header: Boolean = false,
    alignEnd: Boolean = false,
    bold: Boolean = false,
) {
    Text(
        text,
        modifier = modifier,
        style = if (header) MaterialTheme.typography.labelSmall else MaterialTheme.typography.bodySmall,
        fontWeight = if (header || bold) FontWeight.SemiBold else FontWeight.Normal,
        color = if (header) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
        textAlign = if (alignEnd) TextAlign.End else TextAlign.Start,
        maxLines = if (header) 1 else 2,
    )
}
