package app.takalif.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.takalif.R
import app.takalif.core.CalendarKind
import app.takalif.core.Dates
import app.takalif.core.Occurrence
import app.takalif.core.OccurrenceStatus
import app.takalif.core.Settings
import app.takalif.data.DaySnapshot
import app.takalif.data.ExcuseResult
import app.takalif.data.StatusChangeResult
import app.takalif.data.TakalifRepository
import kotlinx.coroutines.launch

/**
 * Today: one day of the ledger as a hero date + week strip, with the big
 * check as the one-tap primary action, a secondary Missed/Skipped/Excuse
 * path, a recovery sheet for long absences, and undo via snackbar.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TodayScreen(
    repo: TakalifRepository,
    refreshToken: Int,
    date: String?,
    onDateChange: (String?) -> Unit,
    onMutated: () -> Unit,
    onNewTask: () -> Unit,
    onCreateFromTemplate: (QuickTaskTemplate) -> Unit = {},
    snackbarHostState: SnackbarHostState? = null,
    weekStartsOn: WeekStart = WeekStart.MONDAY,
    defaultCalendar: CalendarKind = CalendarKind.GREGORIAN,
    cache: ScreenCache? = null,
) {
    val screenCache = cache ?: remember { ScreenCache() }
    val cacheHit = screenCache.todayCacheValid &&
        screenCache.todayRequestKey == date &&
        screenCache.todaySnapshot != null
    var snapshot by remember { mutableStateOf(if (cacheHit) screenCache.todaySnapshot else null) }
    var settings by remember { mutableStateOf(if (cacheHit) screenCache.todaySettings else null) }
    val initialWeek = remember {
        val snap = if (cacheHit) screenCache.todaySnapshot else null
        if (snap != null) {
            val from = weekStart(snap.date, weekStartsOn.firstDay)
            val to = Dates.addDays(from, 6)
            screenCache.lastOccurrences(from, to)
                ?.groupBy { it.scheduledDate }
                .orEmpty()
        } else {
            emptyMap()
        }
    }
    var weekOccurrences by remember { mutableStateOf(initialWeek) }
    var message by remember { mutableStateOf<String?>(null) }
    var noteTargetId by rememberSaveable { mutableStateOf<String?>(null) }
    var dismissedPromptKey by rememberSaveable { mutableStateOf<String?>(null) }
    var busyOccurrenceId by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val context = LocalContext.current
    val ownSnackbar = remember { SnackbarHostState() }
    val snackbar = snackbarHostState ?: ownSnackbar
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    LaunchedEffect(refreshToken, date) {
        if (
            screenCache.todayCacheValid &&
            screenCache.todayLoadedRevision == refreshToken &&
            screenCache.todayRequestKey == date &&
            screenCache.todaySnapshot != null
        ) {
            settings = screenCache.todaySettings
            snapshot = screenCache.todaySnapshot
            return@LaunchedEffect
        }
        val loadedSettings = repo.settings()
        val loadedSnapshot = repo.day(date)
        settings = loadedSettings
        snapshot = loadedSnapshot
        screenCache.todaySettings = loadedSettings
        screenCache.todaySnapshot = loadedSnapshot
        screenCache.todayRequestKey = date
        screenCache.todayCacheValid = true
        screenCache.todayLoadedRevision = refreshToken
    }

    val anchor = snapshot?.date
    LaunchedEffect(refreshToken, anchor, weekStartsOn) {
        if (anchor != null) {
            val from = weekStart(anchor, weekStartsOn.firstDay)
            val to = Dates.addDays(from, 6)
            val cached = screenCache.cachedOccurrences(from, to, refreshToken)
            if (cached != null) {
                weekOccurrences = cached.groupBy { it.scheduledDate }
                return@LaunchedEffect
            }
            val loaded = runCatching { repo.occurrences(from, to) }.getOrDefault(emptyList())
            screenCache.putOccurrences(from, to, refreshToken, loaded)
            weekOccurrences = loaded.groupBy { it.scheduledDate }
        }
    }

    fun changeStatus(occ: Occurrence, title: String, target: OccurrenceStatus, excuse: Boolean) {
        if (busyOccurrenceId != null) return
        busyOccurrenceId = occ.id
        scope.launch {
            message = null
            var ok = false
            if (excuse) {
                when (val res = repo.excuseOccurrence(occ.id)) {
                    is ExcuseResult.Ok -> ok = true
                    ExcuseResult.NotFound ->
                        message = context.getString(R.string.today_occurrence_not_found)
                    ExcuseResult.AlreadyDone ->
                        message = context.getString(R.string.today_already_done_excuse)
                }
            } else {
                when (val res = repo.changeOccurrenceStatus(occ.id, target)) {
                    is StatusChangeResult.Ok -> ok = true
                    StatusChangeResult.Elapsed ->
                        message = context.getString(R.string.today_day_closed_locked)
                    StatusChangeResult.NotFound ->
                        message = context.getString(R.string.today_occurrence_not_found)
                }
            }
            busyOccurrenceId = null
            if (ok) {
                view.performConfirmHaptic()
                onMutated()
                if (excuse) {
                    snackbar.showSnackbar(
                        message = context.getString(R.string.today_marked_time_away),
                        duration = SnackbarDuration.Short,
                    )
                } else {
                    val result = snackbar.showSnackbar(
                        message = context.getString(
                            R.string.today_marked_status,
                            title,
                            context.getString(statusRes(target)).lowercase(),
                        ),
                        actionLabel = context.getString(R.string.action_undo),
                        duration = SnackbarDuration.Short,
                    )
                    if (result == SnackbarResult.ActionPerformed) {
                        when (val undo = repo.resetOccurrence(occ.id)) {
                            is StatusChangeResult.Ok -> {
                                view.performConfirmHaptic()
                                onMutated()
                            }
                            StatusChangeResult.Elapsed ->
                                message = context.getString(R.string.today_day_closed_reopen)
                            StatusChangeResult.NotFound ->
                                message = context.getString(R.string.today_occurrence_not_found)
                        }
                    }
                }
            } else {
                onMutated()
            }
        }
    }

    fun undoOccurrence(occ: Occurrence) {
        if (busyOccurrenceId != null) return
        busyOccurrenceId = occ.id
        scope.launch {
            message = null
            val ok = when (val res = repo.resetOccurrence(occ.id)) {
                is StatusChangeResult.Ok -> true
                StatusChangeResult.Elapsed -> {
                    message = context.getString(R.string.today_day_closed_reopen)
                    false
                }
                StatusChangeResult.NotFound -> {
                    message = context.getString(R.string.today_occurrence_not_found)
                    false
                }
            }
            busyOccurrenceId = null
            if (ok) view.performConfirmHaptic()
            onMutated()
        }
    }

    val snap = snapshot
    if (snap == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    val viewing = snap.date
    val isToday = viewing == snap.today
    val dayElapsed = viewing < snap.today
    val locale = appLocale()
    val weekDates = weekDays(weekStart(viewing, weekStartsOn.firstDay))
    val archivedLabel = stringResource(R.string.status_archived)
    val taskFallback = stringResource(R.string.today_task_fallback)

    Box(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // ---- Hero date -------------------------------------------------
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = if (isToday) stringResource(R.string.today_title) else formatDayLabel(viewing, locale),
                        style = MaterialTheme.typography.headlineLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    val sub = listOfNotNull(
                        formatDateLong(viewing, locale),
                        hijriSubLabel(viewing, settings, locale),
                    ).distinct()
                    Text(
                        text = sub.joinToString(" · "),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = { onDateChange(Dates.addDays(viewing, -1)) }) {
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                        contentDescription = stringResource(R.string.today_previous_day),
                    )
                }
                IconButton(onClick = { onDateChange(Dates.addDays(viewing, 1)) }) {
                    Icon(
                        Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = stringResource(R.string.today_next_day),
                    )
                }
            }
            if (!isToday) {
                TextButton(onClick = { onDateChange(null) }, contentPadding = PaddingValues(0.dp)) {
                    Text(stringResource(R.string.today_back_to_today, formatDayLabel(snap.today, locale)))
                }
            }

            // ---- Week strip ------------------------------------------------
            WeekStrip(
                days = weekDates,
                viewing = viewing,
                today = snap.today,
                occurrences = weekOccurrences,
                onSelect = { day -> onDateChange(if (day == snap.today) null else day) },
            )

            // ---- Natural-language quick add --------------------------------
            val quickAddCreated = stringResource(R.string.quick_add_created)
            QuickAddField(
                repo = repo,
                today = snap.today,
                defaultCalendar = defaultCalendar,
                onCreated = {
                    view.performConfirmHaptic()
                    onMutated()
                    scope.launch { snackbar.showSnackbar(quickAddCreated) }
                },
            )

            // ---- Day summary -----------------------------------------------
            if (snap.occurrences.isNotEmpty()) {
                DaySummary(snap.occurrences)
            }

            if (dayElapsed) {
                LockedDayBanner(rollover = settings?.dayRollover)
            }

            // ---- Failed rules warning --------------------------------------
            if (snap.failedRules.isNotEmpty()) {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                    ),
                ) {
                    Text(
                        text = if (snap.failedRules.size == 1) {
                            stringResource(R.string.today_failed_one)
                        } else {
                            stringResource(R.string.today_failed_many, snap.failedRules.size)
                        },
                        modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
            }

            // ---- Action message --------------------------------------------
            message?.let { text ->
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                    ),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text,
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                        TextButton(onClick = { message = null }) {
                            Text(stringResource(R.string.action_ok))
                        }
                    }
                }
            }

            // ---- Empty state -----------------------------------------------
            if (snap.occurrences.isEmpty()) {
                TodayEmptyState(
                    isToday = isToday,
                    firstRun = snap.rules.isEmpty(),
                    onNewTask = onNewTask,
                    onCreateFromTemplate = onCreateFromTemplate,
                )
            }

            // ---- Occurrences -----------------------------------------------
            snap.occurrences.forEach { occ ->
                val rule = snap.rules[occ.ruleId]
                OccurrenceCard(
                    occ = occ,
                    title = rule?.title ?: archivedLabel,
                    category = rule?.category,
                    calendar = rule?.calendar ?: CalendarKind.GREGORIAN,
                    dayElapsed = dayElapsed,
                    busy = busyOccurrenceId == occ.id,
                    onDone = { changeStatus(occ, rule?.title ?: taskFallback, OccurrenceStatus.DONE, excuse = false) },
                    onStatus = { target ->
                        changeStatus(occ, rule?.title ?: taskFallback, target, excuse = false)
                    },
                    onExcuse = {
                        changeStatus(occ, rule?.title ?: taskFallback, OccurrenceStatus.SKIPPED, excuse = true)
                    },
                    onUndo = { undoOccurrence(occ) },
                    onEditNote = { noteTargetId = occ.id },
                )
            }

            Spacer(Modifier.height(48.dp))
        }

        if (snackbarHostState == null) {
            SnackbarHost(
                hostState = ownSnackbar,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }

    // ---- Recovery bottom sheet ---------------------------------------------
    val prompt = snap.recoveryPrompt
    val promptKey = prompt?.let { "${it.from}:${it.to}" }
    if (prompt != null && promptKey != dismissedPromptKey) {
        ModalBottomSheet(
            onDismissRequest = { dismissedPromptKey = promptKey },
            sheetState = sheetState,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    stringResource(R.string.today_recovery_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    stringResource(
                        R.string.today_recovery_body,
                        prompt.count,
                        formatDayLabel(prompt.from, locale),
                        formatDayLabel(prompt.to, locale),
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(
                    onClick = {
                        scope.launch {
                            val failure = runCatching {
                                repo.bulkExcuse(prompt.from, prompt.to, prompt.ruleIds)
                            }.exceptionOrNull()
                            if (failure == null) {
                                view.performConfirmHaptic()
                                dismissedPromptKey = promptKey
                                onMutated()
                                snackbar.showSnackbar(
                                    context.getString(R.string.today_excused_time_away),
                                    duration = SnackbarDuration.Short,
                                )
                            } else {
                                message = failure.message ?: context.getString(R.string.today_could_not_excuse)
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.today_excuse_all)) }
                TextButton(
                    onClick = { dismissedPromptKey = promptKey },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.today_keep_missed)) }
            }
        }
    }

    // ---- Note dialog ---------------------------------------------------------
    val target = snap.occurrences.firstOrNull { it.id == noteTargetId }
    if (target != null) {
        var draft by rememberSaveable(target.id) { mutableStateOf(target.note ?: "") }
        AlertDialog(
            onDismissRequest = { noteTargetId = null },
            title = { Text(stringResource(R.string.today_note)) },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    placeholder = { Text(stringResource(R.string.today_note_placeholder)) },
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val toSave = draft
                    scope.launch {
                        runCatching { repo.setOccurrenceNote(target.id, toSave) }
                            .onFailure { message = it.message }
                        noteTargetId = null
                        onMutated()
                    }
                }) { Text(stringResource(R.string.action_save)) }
            },
            dismissButton = {
                TextButton(onClick = { noteTargetId = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

@Composable
private fun WeekStrip(
    days: List<String>,
    viewing: String,
    today: String,
    occurrences: Map<String, List<Occurrence>>,
    onSelect: (String) -> Unit,
) {
    val context = LocalContext.current
    val locale = appLocale()
    Row(
        modifier = Modifier.fillMaxWidth().selectableGroup(),
    ) {
        days.forEach { day ->
            val selected = day == viewing
            val isToday = day == today
            val items = occurrences[day].orEmpty()
            val weekday = formatDayLabel(day, locale).substringBefore(" ")
            val dayNumber = day.takeLast(2).trimStart('0')
            val description = buildString {
                if (isToday) append(context.getString(R.string.today_week_today) + ", ")
                append(formatDateMedium(day, locale))
                if (items.isEmpty()) {
                    append(", " + context.getString(R.string.today_week_nothing_due))
                } else {
                    append(", " + context.getString(R.string.today_week_due, items.size) + " ")
                    append(
                        items.joinToString(", ") { occ ->
                            context.getString(statusRes(occ.status))
                        },
                    )
                }
            }
            val selectedContent = MaterialTheme.colorScheme.onPrimary
            val normalContent = MaterialTheme.colorScheme.onSurface
            val weekdayColor = if (selected) selectedContent else MaterialTheme.colorScheme.onSurfaceVariant
            Column(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 68.dp)
                    .selectable(
                        selected = selected,
                        role = Role.Tab,
                        onClick = { onSelect(day) },
                    )
                    .clearAndSetSemantics {
                        role = Role.Tab
                        this.selected = selected
                        contentDescription = description
                        onClick(label = context.getString(R.string.today_show_day)) {
                            onSelect(day)
                            true
                        }
                    }
                    .padding(2.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (selected) MaterialTheme.colorScheme.primary else Color.Transparent)
                    .border(
                        width = if (isToday && !selected) 1.5.dp else 0.dp,
                        color = if (isToday && !selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                        shape = RoundedCornerShape(14.dp),
                    )
                    .padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    weekday,
                    style = MaterialTheme.typography.labelSmall,
                    color = weekdayColor,
                    maxLines = 1,
                )
                Text(
                    dayNumber,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (selected || isToday) FontWeight.Bold else FontWeight.Medium,
                    color = if (!selected && isToday) MaterialTheme.colorScheme.primary else {
                        if (selected) selectedContent else normalContent
                    },
                )
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    items.take(3).forEach { occ ->
                        StatusGlyph(
                            status = occ.status,
                            size = 7.dp,
                            tint = if (selected) selectedContent else null,
                        )
                    }
                    if (items.size > 3) {
                        Text(
                            "+${items.size - 3}",
                            fontSize = 8.sp,
                            color = weekdayColor,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DaySummary(occurrences: List<Occurrence>) {
    val counts = occurrences.groupingBy { it.status }.eachCount()
    val done = counts[OccurrenceStatus.DONE] ?: 0
    val missed = counts[OccurrenceStatus.MISSED] ?: 0
    val skipped = counts[OccurrenceStatus.SKIPPED] ?: 0
    val pending = counts[OccurrenceStatus.PENDING] ?: 0
    val parts = buildList {
        add(stringResource(R.string.today_day_summary_done, done))
        if (missed > 0) add(stringResource(R.string.today_day_summary_missed, missed))
        if (skipped > 0) add(stringResource(R.string.today_day_summary_skipped, skipped))
        if (pending > 0) add(stringResource(R.string.today_day_summary_pending, pending))
    }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = parts.joinToString(" · "),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun LockedDayBanner(rollover: String?) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StatusGlyph(
                status = OccurrenceStatus.PENDING,
                size = 14.dp,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            Text(
                stringResource(
                    R.string.today_locked_banner,
                    rollover ?: stringResource(R.string.today_rollover_fallback),
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TodayEmptyState(
    isToday: Boolean,
    firstRun: Boolean,
    onNewTask: () -> Unit,
    onCreateFromTemplate: (QuickTaskTemplate) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.size(76.dp),
        ) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(
                    Icons.Default.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(38.dp),
                )
            }
        }
        Text(
            if (isToday) stringResource(R.string.today_nothing_due) else stringResource(R.string.today_nothing_due_other_day),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            if (firstRun) {
                stringResource(R.string.today_first_run_body)
            } else {
                stringResource(R.string.today_empty_body)
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Button(onClick = onNewTask) {
            Icon(Icons.Default.Add, contentDescription = null)
            Spacer(Modifier.width(6.dp))
            Text(stringResource(R.string.today_new_task))
        }
        if (firstRun) {
            Spacer(Modifier.height(4.dp))
            Text(
                stringResource(R.string.today_start_template),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                QUICK_TASK_TEMPLATES.forEach { template ->
                    val title = stringResource(template.titleRes)
                    val subtitle = stringResource(template.subtitleRes)
                    SuggestionChip(
                        onClick = { onCreateFromTemplate(template) },
                        label = { Text("$title · $subtitle") },
                    )
                }
            }
        }
    }
}

@Composable
private fun CompletionButton(
    checked: Boolean,
    enabled: Boolean,
    contentDescription: String,
    onClick: () -> Unit,
) {
    val scale by animateFloatAsState(
        targetValue = if (checked) 1f else 0.92f,
        animationSpec = TakalifMotion.ExpressiveSpring,
        label = "completionScale",
    )
    val background = if (checked) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }
    val foreground = when {
        checked -> MaterialTheme.colorScheme.onPrimary
        enabled -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
    }
    Surface(
        shape = CircleShape,
        color = background,
        border = BorderStroke(
            1.5.dp,
            if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = Modifier
            .size(52.dp)
            .toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Checkbox,
                onValueChange = { if (!checked) onClick() },
            )
            .semantics { this.contentDescription = contentDescription },
    ) {
        Box(
            modifier = Modifier.fillMaxSize().scale(scale),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) {
                Icon(
                    Icons.Default.Check,
                    contentDescription = null,
                    tint = foreground,
                    modifier = Modifier.size(26.dp),
                )
            } else {
                StatusGlyph(
                    status = OccurrenceStatus.PENDING,
                    size = 20.dp,
                    tint = foreground,
                )
            }
        }
    }
}

@Composable
private fun OccurrenceCard(
    occ: Occurrence,
    title: String,
    category: String?,
    calendar: CalendarKind,
    dayElapsed: Boolean,
    busy: Boolean,
    onDone: () -> Unit,
    onStatus: (OccurrenceStatus) -> Unit,
    onExcuse: () -> Unit,
    onUndo: () -> Unit,
    onEditNote: () -> Unit,
) {
    val isDone = occ.status == OccurrenceStatus.DONE
    Card(Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CompletionButton(
                    checked = isDone,
                    enabled = !dayElapsed && !isDone && !busy,
                    contentDescription = if (isDone) {
                        stringResource(R.string.today_done_content, title)
                    } else {
                        stringResource(R.string.today_mark_done, title)
                    },
                    onClick = onDone,
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        textDecoration = if (isDone) TextDecoration.LineThrough else null,
                    )
                    val meta = listOfNotNull(
                        category?.takeIf { it.isNotBlank() },
                        occ.dueTime?.let { stringResource(R.string.due_at, it) },
                        if (calendar != CalendarKind.GREGORIAN) localizedCalendarLabel(calendar) else null,
                    )
                    if (meta.isNotEmpty()) {
                        Text(
                            meta.joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (!occ.note.isNullOrBlank()) {
                        Text(
                            occ.note,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (dayElapsed) {
                    if (occ.status == OccurrenceStatus.MISSED) {
                        StatusChip(
                            status = OccurrenceStatus.SKIPPED,
                            label = stringResource(R.string.status_excuse),
                            selected = false,
                            enabled = !busy,
                            onClick = onExcuse,
                        )
                    }
                } else {
                    listOf(OccurrenceStatus.MISSED, OccurrenceStatus.SKIPPED).forEach { target ->
                        val isCurrent = occ.status == target
                        StatusChip(
                            status = target,
                            label = localizedStatusLabel(target),
                            selected = isCurrent,
                            enabled = !isCurrent && !busy,
                            onClick = { onStatus(target) },
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onEditNote, contentPadding = PaddingValues(horizontal = 4.dp)) {
                    Text(
                        if (occ.note.isNullOrBlank()) {
                            stringResource(R.string.today_add_note)
                        } else {
                            stringResource(R.string.today_edit_note)
                        },
                    )
                }
                if (!dayElapsed && occ.status != OccurrenceStatus.PENDING && !busy) {
                    TextButton(onClick = onUndo, contentPadding = PaddingValues(horizontal = 4.dp)) {
                        Text(stringResource(R.string.action_undo))
                    }
                }
            }
        }
    }
}
