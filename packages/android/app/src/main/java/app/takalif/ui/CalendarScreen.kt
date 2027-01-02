package app.takalif.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.takalif.R
import app.takalif.core.CalendarKind
import app.takalif.core.Dates
import app.takalif.core.Occurrence
import app.takalif.core.OccurrenceStatus
import app.takalif.core.Rule
import app.takalif.core.Settings
import app.takalif.data.TakalifRepository
import java.util.Locale

enum class CalendarMode(val label: String) { WEEK("Week"), MONTH("Month") }

private const val MAX_SHOWN = 4

private data class CalRange(
    val from: String,
    val to: String,
    val cells: List<String>,
    val month: Int? = null,
    val year: Int? = null,
)

/**
 * Calendar: a 7-day execution view (items + status dots, tap → Today) and a
 * month overview grid (dots per day, tap → Today). Reads
 * `repo.occurrences(from, to)`; no time slots, no drag, no event creation.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalendarScreen(
    repo: TakalifRepository,
    refreshToken: Int,
    onSelectDate: (String) -> Unit,
    weekStartsOn: WeekStart = WeekStart.MONDAY,
    cache: ScreenCache? = null,
) {
    val screenCache = cache ?: remember { ScreenCache() }
    val cacheAvailable = screenCache.appSettings != null && screenCache.appToday != null
    var settings by remember { mutableStateOf(if (cacheAvailable) screenCache.appSettings else null) }
    var today by remember { mutableStateOf(if (cacheAvailable) screenCache.appToday else null) }
    var mode by rememberSaveable { mutableStateOf(CalendarMode.WEEK) }
    var anchor by rememberSaveable { mutableStateOf<String?>(null) }
    var rules by remember {
        mutableStateOf<Map<String, Rule>>(
            if (cacheAvailable) {
                screenCache.appRules?.associateBy { it.id }.orEmpty()
            } else {
                emptyMap()
            },
        )
    }

    LaunchedEffect(refreshToken) {
        if (
            screenCache.appRevision == refreshToken &&
            screenCache.appSettings != null &&
            screenCache.appToday != null
        ) {
            settings = screenCache.appSettings
            today = screenCache.appToday
            return@LaunchedEffect
        }
        settings = repo.settings()
        today = repo.today()
    }

    val base = anchor ?: today
    val range: CalRange? = remember(mode, base, weekStartsOn) {
        val b = base ?: return@remember null
        if (mode == CalendarMode.WEEK) {
            val from = weekStart(b, weekStartsOn.firstDay)
            val to = Dates.addDays(from, 6)
            CalRange(from, to, weekDays(from))
        } else {
            val first = monthFirst(b)
            val y = first.substring(0, 4).toInt()
            val m = first.substring(5, 7).toInt()
            val cells = monthGrid(y, m, weekStartsOn.firstDay)
            CalRange(cells.first(), cells.last(), cells, month = m, year = y)
        }
    }
    var occurrences by remember {
        mutableStateOf(
            range?.let {
                screenCache.cachedOccurrences(it.from, it.to, refreshToken)
                    ?: screenCache.lastOccurrences(it.from, it.to)
            },
        )
    }

    LaunchedEffect(refreshToken, range) {
        val r = range ?: return@LaunchedEffect
        val cachedRules =
            if (screenCache.appRevision == refreshToken) {
                screenCache.appRules?.associateBy { it.id }
            } else {
                null
            }
        val cachedOccurrences = screenCache.cachedOccurrences(r.from, r.to, refreshToken)
        if (cachedRules != null) rules = cachedRules
        if (cachedRules != null && cachedOccurrences != null) {
            occurrences = cachedOccurrences
            return@LaunchedEffect
        }
        if (cachedRules == null) {
            rules = repo.rules(includeArchived = true).associateBy { it.id }
        }
        val loaded = repo.occurrences(r.from, r.to)
        occurrences = loaded
        screenCache.putOccurrences(r.from, r.to, refreshToken, loaded)
    }

    val byDate = remember(occurrences) {
        occurrences.orEmpty().groupBy { it.scheduledDate }
    }

    val locale = appLocale()
    val context = androidx.compose.ui.platform.LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        ScreenHeader(
            title = when {
                range == null -> stringResource(R.string.calendar_title)
                mode == CalendarMode.WEEK -> stringResource(
                    R.string.calendar_week_of,
                    formatDayLabel(range.from, locale),
                )
                else -> formatMonthYear(
                    "${range.year}-${(range.month ?: 1).toString().padStart(2, '0')}-01",
                    locale,
                )
            },
            actions = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CalendarMode.entries.forEach { m ->
                        FilterChip(
                            selected = mode == m,
                            onClick = { mode = m },
                            label = { Text(calendarModeLabel(m)) },
                        )
                    }
                }
            },
        )

        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = {
                val b = base ?: return@IconButton
                anchor = if (mode == CalendarMode.WEEK) {
                    Dates.addDays(weekStart(b, weekStartsOn.firstDay), -7)
                } else {
                    shiftMonth(monthFirst(b), -1)
                }
            }) {
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    contentDescription = stringResource(
                        R.string.calendar_previous,
                        stringResource(
                            if (mode == CalendarMode.WEEK) R.string.calendar_weekday_prev else R.string.calendar_weekday_month,
                        ),
                    ),
                )
            }
            TextButton(onClick = { anchor = null }) {
                Text(
                    stringResource(
                        if (mode == CalendarMode.WEEK) R.string.calendar_this_week else R.string.calendar_this_month,
                    ),
                )
            }
            IconButton(onClick = {
                val b = base ?: return@IconButton
                anchor = if (mode == CalendarMode.WEEK) {
                    Dates.addDays(weekStart(b, weekStartsOn.firstDay), 7)
                } else {
                    shiftMonth(monthFirst(b), 1)
                }
            }) {
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = stringResource(
                        R.string.calendar_next,
                        stringResource(
                            if (mode == CalendarMode.WEEK) R.string.calendar_weekday_prev else R.string.calendar_weekday_month,
                        ),
                    ),
                )
            }
        }

        if (range == null || occurrences == null) {
            Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return@Column
        }

        val openDayLabel = stringResource(R.string.calendar_open_day)
        if (mode == CalendarMode.WEEK) {
            range.cells.forEach { day ->
                val items = byDate[day].orEmpty()
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClickLabel = openDayLabel) { onSelectDate(day) },
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    formatDayLabel(day, locale),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = if (day == today) FontWeight.Bold else FontWeight.Medium,
                                    color = if (day == today) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                )
                                hijriSubLabel(day, settings, locale)?.let { sub ->
                                    Text(
                                        sub,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            if (day == today) {
                                Text(
                                    stringResource(R.string.today_title),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                        if (items.isEmpty()) {
                            Text(
                                stringResource(R.string.calendar_nothing_due),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            items.take(MAX_SHOWN).forEach { occ ->
                                Row(
                                    modifier = Modifier.semantics(mergeDescendants = true) {},
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    StatusGlyph(
                                        status = occ.status,
                                        size = 14.dp,
                                        contentDescription = localizedStatusLabel(occ.status),
                                    )
                                    Text(
                                        rules[occ.ruleId]?.title ?: stringResource(R.string.status_archived),
                                        style = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier.weight(1f),
                                    )
                                    occ.dueTime?.let {
                                        Text(
                                            it,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                            if (items.size > MAX_SHOWN) {
                                Text(
                                    stringResource(R.string.calendar_more, items.size - MAX_SHOWN),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            }
        } else {
            // Month grid
            val weekdays = weekDays(weekStart("2026-10-05", weekStartsOn.firstDay)).map {
                formatWeekdayShort(it, locale)
            }
            Row(Modifier.fillMaxWidth()) {
                weekdays.forEach { w ->
                    Text(
                        w,
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            val prefix = "${range.year}-${(range.month ?: 1).toString().padStart(2, '0')}"
            val hijriCalendar = settings?.defaultCalendar ?: CalendarKind.GREGORIAN
            range.cells.chunked(7).forEach { week ->
                Row(Modifier.fillMaxWidth()) {
                    week.forEach { day ->
                        val inMonth = day.take(7) == prefix
                        val items = byDate[day].orEmpty()
                        val isToday = day == today
                        val hijriDay = if (hijriCalendar != CalendarKind.GREGORIAN) {
                            runCatching { app.takalif.core.Calendars.toHijri(day, hijriCalendar).day }.getOrNull()
                        } else {
                            null
                        }
                        val dayDescription = buildString {
                            if (isToday) append(context.getString(R.string.today_week_today) + ", ")
                            append(formatDateMedium(day, locale))
                            if (items.isEmpty()) {
                                append(", " + context.getString(R.string.today_week_nothing_due))
                            } else {
                                append(", " + context.getString(R.string.today_week_due, items.size) + " ")
                                append(
                                    items.joinToString("; ") { occ ->
                                        val title = rules[occ.ruleId]?.title
                                            ?: context.getString(R.string.status_archived_task)
                                        "$title ${context.getString(statusRes(occ.status))}"
                                    },
                                )
                            }
                        }
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 56.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    if (isToday) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                                )
                                .clickable(onClickLabel = openDayLabel) { onSelectDate(day) }
                                .clearAndSetSemantics {
                                    role = Role.Button
                                    contentDescription = dayDescription
                                    onClick(label = openDayLabel) {
                                        onSelectDate(day)
                                        true
                                    }
                                }
                                .padding(vertical = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            val alpha = if (inMonth) 1f else 0.38f
                            Text(
                                day.takeLast(2).trimStart('0'),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha),
                            )
                            if (hijriDay != null) {
                                Text(
                                    hijriDay.toString(),
                                    fontSize = 9.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha),
                                )
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                items.take(3).forEach { occ -> StatusGlyph(occ.status, size = 11.dp) }
                                if (items.size > 3) {
                                    Text(
                                        "+${items.size - 3}",
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha),
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                listOf(
                    OccurrenceStatus.PENDING,
                    OccurrenceStatus.DONE,
                    OccurrenceStatus.MISSED,
                    OccurrenceStatus.SKIPPED,
                ).forEach { status ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        StatusGlyph(status, size = 11.dp)
                        Text(
                            localizedStatusLabel(status),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            Text(
                stringResource(R.string.calendar_legend_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (occurrences.orEmpty().isEmpty()) {
            Text(
                stringResource(
                    R.string.calendar_nothing_in,
                    stringResource(
                        if (mode == CalendarMode.WEEK) R.string.calendar_weekday_prev else R.string.calendar_weekday_month,
                    ),
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun calendarModeLabel(mode: CalendarMode): String = stringResource(
    when (mode) {
        CalendarMode.WEEK -> R.string.calendar_week
        CalendarMode.MONTH -> R.string.calendar_month
    },
)
