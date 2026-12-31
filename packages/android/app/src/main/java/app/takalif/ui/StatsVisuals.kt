package app.takalif.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.takalif.R
import app.takalif.core.AdherenceSummary
import app.takalif.core.OccurrenceCounts
import app.takalif.core.OccurrenceStatus
import app.takalif.core.TrendPoint
import app.takalif.core.TrendUnit
import kotlin.math.roundToInt

/** Circular adherence gauge with the percentage and label in the centre. */
@Composable
fun AdherenceRing(
    adherence: Double?,
    modifier: Modifier = Modifier,
    size: Dp = 124.dp,
    stroke: Dp = 12.dp,
) {
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val progressColor = MaterialTheme.colorScheme.primary
    val sweep by animateFloatAsState(
        targetValue = (adherence ?: 0.0).coerceIn(0.0, 1.0).toFloat(),
        animationSpec = TakalifMotion.ExpressiveSpring,
        label = "adherence-ring",
    )
    val description = if (adherence == null) {
        stringResource(R.string.stats_adherence_none)
    } else {
        stringResource(R.string.stats_adherence_desc, formatAdherence(adherence))
    }
    Box(
        modifier = modifier
            .size(size)
            .clearAndSetSemantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val strokePx = stroke.toPx()
            val inset = strokePx / 2f
            val arcSize = Size(this.size.width - strokePx, this.size.height - strokePx)
            drawArc(
                color = trackColor,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round),
            )
            if (adherence != null && sweep > 0f) {
                drawArc(
                    color = progressColor,
                    startAngle = -90f,
                    sweepAngle = 360f * sweep,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round),
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                formatAdherence(adherence),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.ExtraBold,
                color = if (adherence == null) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.primary
                },
            )
            Text(
                stringResource(R.string.stats_adherence),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Horizontal composition of elapsed outcomes: done, missed and skipped, sized
 * proportionally. Pending is not elapsed and never appears here.
 */
@Composable
fun AdherenceStackedBar(
    counts: OccurrenceCounts,
    modifier: Modifier = Modifier,
    barHeight: Dp = 14.dp,
) {
    val description = stringResource(
        R.string.stats_bar_desc,
        counts.done,
        counts.missed,
        counts.skipped,
    )
    val shape = RoundedCornerShape(50)
    Box(
        modifier = modifier
            .height(barHeight)
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clearAndSetSemantics { contentDescription = description },
    ) {
        if (counts.elapsed > 0) {
            Row(Modifier.fillMaxSize()) {
                val segments = listOf(
                    Triple(counts.done, OccurrenceStatus.DONE, statusColor(OccurrenceStatus.DONE)),
                    Triple(counts.missed, OccurrenceStatus.MISSED, statusColor(OccurrenceStatus.MISSED)),
                    Triple(counts.skipped, OccurrenceStatus.SKIPPED, statusColor(OccurrenceStatus.SKIPPED)),
                )
                segments.forEach { (count, _, color) ->
                    if (count > 0) {
                        Box(
                            Modifier
                                .weight(count.toFloat())
                                .fillMaxHeight()
                                .background(color),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdherenceSummaryCard(
    summary: AdherenceSummary,
    modifier: Modifier = Modifier,
) {
    val counts = summary.counts
    val skippedLabel = stringResource(R.string.status_skipped).lowercase()
    Card(modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                AdherenceRing(summary.adherence)
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        formatCounts(counts, skippedLabel),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (counts.pending > 0) {
                        Text(
                            stringResource(R.string.stats_pending_note, counts.pending),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (summary.behind.last7 > 0 || summary.behind.last30 > 0) {
                        val parts = buildList {
                            if (summary.behind.last7 > 0) {
                                add(stringResource(R.string.stats_missed_7, summary.behind.last7))
                            }
                            if (summary.behind.last30 > 0) {
                                add(stringResource(R.string.stats_missed_30, summary.behind.last30))
                            }
                        }
                        Text(
                            parts.joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (summary.late > 0 && summary.lateRate != null) {
                        Text(
                            stringResource(
                                R.string.stats_late,
                                summary.late,
                                (summary.lateRate * 100).roundToInt(),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            AdherenceStackedBar(counts = counts)
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                SummaryLegendItem(stringResource(R.string.status_done), counts.done, OccurrenceStatus.DONE)
                SummaryLegendItem(stringResource(R.string.status_missed), counts.missed, OccurrenceStatus.MISSED)
                SummaryLegendItem(stringResource(R.string.status_skipped), counts.skipped, OccurrenceStatus.SKIPPED)
            }
        }
    }
}

@Composable
private fun SummaryLegendItem(label: String, count: Int, status: OccurrenceStatus) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        StatusGlyph(status = status, size = 12.dp)
        Text(
            "$label $count",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * Range-aware trend list: each bucket has a readable label, a stacked bar and
 * a direct percentage plus done/total count.
 */
@Composable
fun TrendList(
    trend: List<TrendPoint>,
    unit: TrendUnit,
    rangeTo: String,
    modifier: Modifier = Modifier,
) {
    val locale = appLocale()
    val includeYear = trend.any { point ->
        runCatching { app.takalif.core.Dates.parseDate(point.bucket).year }.getOrNull() !=
            runCatching { app.takalif.core.Dates.parseDate(rangeTo).year }.getOrNull()
    }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        trend.forEach { point ->
            val label = formatTrendLabel(point.bucket, unit, rangeTo, includeYear, locale)
            val description = if (point.adherence == null) {
                stringResource(R.string.stats_trend_no_data, label)
            } else {
                stringResource(
                    R.string.stats_trend_desc,
                    label,
                    formatAdherence(point.adherence),
                    point.counts.done,
                    point.counts.missed,
                    point.counts.skipped,
                )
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
                    modifier = Modifier.width(72.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
                AdherenceStackedBar(
                    counts = point.counts,
                    modifier = Modifier.weight(1f),
                    barHeight = 10.dp,
                )
                Column(
                    modifier = Modifier.width(54.dp),
                    horizontalAlignment = Alignment.End,
                ) {
                    Text(
                        formatAdherence(point.adherence),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.End,
                        color = if (point.adherence == null) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    )
                    if (point.adherence != null) {
                        Text(
                            "${point.counts.done}/${point.counts.done + point.counts.missed}",
                            style = MaterialTheme.typography.labelSmall,
                            textAlign = TextAlign.End,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
