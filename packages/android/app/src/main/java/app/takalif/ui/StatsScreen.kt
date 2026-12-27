package app.takalif.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.takalif.core.Dates
import app.takalif.core.PeriodReport
import app.takalif.core.TrendPoint
import app.takalif.data.TakalifRepository
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

enum class StatsRange(val label: String, val spanDays: Int) {
    WEEK("Week", 6),
    MONTH("Month", 29),
    QUARTER("Quarter", 89),
    YEAR("Year", 364),
}

private fun bucketLabel(bucket: String): String =
    runCatching {
        Dates.parseDate(bucket).month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)
    }.getOrDefault(bucket.take(7))

/**
 * Statistics: overall adherence, its monthly trend and per-rule breakdowns
 * over a trailing window (week / month / quarter / year). Adherence is the
 * headline; failures are shown but secondary; skipped is always visible.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun StatsScreen(
    repo: TakalifRepository,
    refreshToken: Int,
) {
    var today by remember { mutableStateOf<String?>(null) }
    var range by rememberSaveable { mutableStateOf(StatsRange.MONTH) }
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

        val overall = data.overall
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    formatAdherence(overall.adherence),
                    style = MaterialTheme.typography.displayMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    "${formatCounts(overall.counts)} · ${overall.counts.missed} missed",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (overall.behind.last7 > 0 || overall.behind.last30 > 0) {
                    val parts = buildList {
                        if (overall.behind.last7 > 0) add("${overall.behind.last7} missed in the last 7 days")
                        if (overall.behind.last30 > 0) add("${overall.behind.last30} missed in the last 30 days")
                    }
                    Text(
                        parts.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (overall.late > 0 && overall.lateRate != null) {
                    Text(
                        "${overall.late} completed after the due time " +
                            "(${(overall.lateRate * 100).roundToInt()}% of completions)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        Text("Trend", style = MaterialTheme.typography.titleMedium)
        val hasTrend = data.trend.any { it.adherence != null }
        Card(Modifier.fillMaxWidth()) {
            if (!hasTrend) {
                Text(
                    "No elapsed months in this range.",
                    modifier = Modifier.padding(16.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    data.trend.forEach { point -> TrendRow(point) }
                }
            }
        }

        Text("Tasks", style = MaterialTheme.typography.titleMedium)
        if (data.perRule.isEmpty()) {
            Text(
                "Nothing elapsed in this range yet.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        data.perRule.forEach { rule ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
                    }
                    Text(
                        formatCounts(rule.summary.counts),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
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
    }
}

@Composable
private fun TrendRow(point: TrendPoint) {
    val label = bucketLabel(point.bucket)
    val description = if (point.adherence == null) {
        "$label: no elapsed data"
    } else {
        "$label: ${formatAdherence(point.adherence)} adherence"
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clearAndSetSemantics { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            label,
            modifier = Modifier.width(34.dp),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            val a = point.adherence
            if (a != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(a.toFloat().coerceIn(0f, 1f))
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(MaterialTheme.colorScheme.primary),
                )
            }
        }
        Text(
            formatAdherence(point.adherence),
            modifier = Modifier.width(44.dp),
            textAlign = TextAlign.End,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
