package app.takalif.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.takalif.R
import app.takalif.core.CalendarKind
import app.takalif.core.Dates
import app.takalif.core.EndMode
import app.takalif.core.MonthMode
import app.takalif.core.MonthlyDayMode
import app.takalif.core.PresetKind
import app.takalif.core.Rule
import app.takalif.core.ScheduleSpec
import app.takalif.core.WeekdayKey
import app.takalif.core.buildRRule
import app.takalif.core.describeRRule
import app.takalif.core.parseScheduleSpec
import app.takalif.core.scheduleIssue
import app.takalif.core.upcomingOccurrences
import app.takalif.core.validateRRule
import app.takalif.data.CreateRuleInput
import app.takalif.data.EditPreview
import app.takalif.data.TakalifRepository
import app.takalif.data.UpdateRuleInput
import app.takalif.notifications.ReminderNotifications
import app.takalif.notifications.ReminderScheduler
import java.util.Locale
import kotlinx.coroutines.launch

/**
 * Recurring tasks: the list of rules (active, paused and archived). Creating or
 * editing is handled by the app shell through a full-screen TaskFormScreen
 * destination so Today and Tasks share the same one-tap flow.
 */
@Composable
fun TasksScreen(
    repo: TakalifRepository,
    refreshToken: Int,
    onMutated: () -> Unit,
    onNewTask: () -> Unit = {},
    onEditRule: (Rule) -> Unit = {},
    defaultCalendar: CalendarKind = CalendarKind.GREGORIAN,
    cache: ScreenCache? = null,
) {
    val screenCache = cache ?: remember { ScreenCache() }
    val cacheAvailable = screenCache.appRules != null && screenCache.appToday != null
    var rules by remember {
        mutableStateOf(if (cacheAvailable) screenCache.appRules else null)
    }
    var today by remember {
        mutableStateOf(if (cacheAvailable) screenCache.appToday.orEmpty() else "")
    }
    var confirmArchive by remember { mutableStateOf<Rule?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    LaunchedEffect(refreshToken) {
        if (
            screenCache.appRevision == refreshToken &&
            screenCache.appRules != null &&
            screenCache.appToday != null
        ) {
            today = screenCache.appToday.orEmpty()
            rules = screenCache.appRules
            return@LaunchedEffect
        }
        val loadedToday = repo.today()
        val loadedRules = repo.rules(includeArchived = true)
        today = loadedToday
        rules = loadedRules
    }

    fun mutate(block: suspend () -> Unit) {
        scope.launch {
            runCatching { block() }
                .onFailure { message = it.message ?: context.getString(R.string.tasks_could_not_update) }
            onMutated()
        }
    }

    val loaded = rules
    if (loaded == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    val active = loaded.filter { it.active && !it.paused }
    val paused = loaded.filter { it.active && it.paused }
    val archived = loaded.filterNot { it.active }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ScreenHeader(
            title = stringResource(R.string.screen_tasks_title),
            subtitle = stringResource(R.string.tasks_subtitle),
            actions = {
                Button(onClick = onNewTask) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text(stringResource(R.string.tasks_new_task))
                }
            },
        )

        QuickAddField(
            repo = repo,
            today = today,
            defaultCalendar = defaultCalendar,
            onCreated = onMutated,
        )

        message?.let { text ->
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                ),
            ) {
                Row(
                    Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text,
                        Modifier.weight(1f),
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                    TextButton(onClick = { message = null }) { Text(stringResource(R.string.action_ok)) }
                }
            }
        }

        if (active.isEmpty() && paused.isEmpty()) {
            Column(
                Modifier.fillMaxWidth().padding(vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(stringResource(R.string.tasks_empty_title), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(R.string.tasks_empty_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        active.forEach { rule ->
            TaskCard(
                rule = rule,
                onEdit = { onEditRule(rule) },
                onDuplicate = { mutate { repo.duplicateRule(rule.id) } },
                onTogglePause = { mutate { repo.setRulePaused(rule.id, true) } },
                onArchive = { confirmArchive = rule },
            )
        }

        if (paused.isNotEmpty()) {
            Text(
                stringResource(R.string.tasks_paused_header),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
            paused.forEach { rule ->
                TaskCard(
                    rule = rule,
                    onEdit = { onEditRule(rule) },
                    onDuplicate = { mutate { repo.duplicateRule(rule.id) } },
                    onTogglePause = { mutate { repo.setRulePaused(rule.id, false) } },
                    onArchive = { confirmArchive = rule },
                )
            }
        }

        if (archived.isNotEmpty()) {
            Text(
                stringResource(R.string.tasks_archived_header),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
            archived.forEach { rule ->
                ArchivedTaskCard(
                    rule = rule,
                    onRestore = { mutate { repo.restoreRule(rule.id) } },
                )
            }
        }

        Spacer(Modifier.height(24.dp))
    }

    confirmArchive?.let { rule ->
        AlertDialog(
            onDismissRequest = { confirmArchive = null },
            title = { Text(stringResource(R.string.tasks_archive_title)) },
            text = { Text(stringResource(R.string.tasks_archive_body, rule.title)) },
            confirmButton = {
                TextButton(onClick = {
                    mutate { repo.archiveRule(rule.id) }
                    confirmArchive = null
                }) { Text(stringResource(R.string.action_archive)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmArchive = null }) {
                    Text(stringResource(R.string.action_keep))
                }
            },
        )
    }
}

@Composable
private fun TaskCard(
    rule: Rule,
    onEdit: () -> Unit,
    onDuplicate: () -> Unit,
    onTogglePause: () -> Unit,
    onArchive: () -> Unit,
) {
    var menuOpen by remember { mutableStateOf(false) }
    val moreActionsLabel = stringResource(R.string.tasks_more_actions, rule.title)
    Card(Modifier.fillMaxWidth().clickable(onClick = onEdit)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Text(
                    rule.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                Box {
                    IconButton(
                        onClick = { menuOpen = true },
                        modifier = Modifier.semantics {
                            contentDescription = moreActionsLabel
                        },
                    ) {
                        Icon(Icons.Default.MoreVert, contentDescription = null)
                    }
                    DropdownMenu(
                        expanded = menuOpen,
                        onDismissRequest = { menuOpen = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.tasks_duplicate)) },
                            onClick = {
                                menuOpen = false
                                onDuplicate()
                            },
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    stringResource(
                                        if (rule.paused) R.string.tasks_resume else R.string.tasks_pause,
                                    ),
                                )
                            },
                            onClick = {
                                menuOpen = false
                                onTogglePause()
                            },
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    stringResource(R.string.action_archive),
                                    color = MaterialTheme.colorScheme.error,
                                )
                            },
                            onClick = {
                                menuOpen = false
                                onArchive()
                            },
                        )
                    }
                }
            }
            RuleDetails(rule)
            if (rule.paused) {
                Text(
                    stringResource(R.string.tasks_paused_hint),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onEdit, contentPadding = PaddingValues(horizontal = 8.dp)) {
                    Text(stringResource(R.string.action_edit))
                }
            }
        }
    }
}

@Composable
private fun ArchivedTaskCard(
    rule: Rule,
    onRestore: () -> Unit,
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    rule.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onRestore) { Text(stringResource(R.string.action_restore)) }
            }
            RuleDetails(rule, muted = true)
        }
    }
}

@Composable
private fun RuleDetails(rule: Rule, muted: Boolean = false) {
    val detailColor = if (muted) {
        MaterialTheme.colorScheme.onSurfaceVariant
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val locale = appLocale()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            describeRRule(rule.rrule, rule.calendar, locale),
            style = MaterialTheme.typography.bodyMedium,
            color = detailColor,
        )
        if (rule.calendar != CalendarKind.GREGORIAN) {
            Text(
                "· ${localizedCalendarLabel(rule.calendar)}",
                style = MaterialTheme.typography.bodySmall,
                color = if (muted) detailColor else MaterialTheme.colorScheme.primary,
            )
        }
    }
    val meta = listOfNotNull(
        rule.category?.takeIf { it.isNotBlank() },
        if (rule.trackStreak) stringResource(R.string.tasks_streak_on) else null,
        rule.dueTime?.let { stringResource(R.string.due_at, it) },
        rule.reminderTime?.let { stringResource(R.string.reminds_at, it) },
    )
    if (meta.isNotEmpty()) {
        Text(
            meta.joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            color = detailColor,
        )
    }
    if (!rule.description.isNullOrBlank()) {
        Text(
            rule.description,
            style = MaterialTheme.typography.bodyMedium,
            color = if (muted) detailColor else MaterialTheme.colorScheme.onSurface,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TaskFormScreen(
    repo: TakalifRepository,
    rule: Rule?,
    today: String,
    defaultCalendar: CalendarKind,
    onSaved: () -> Unit,
    onCancel: () -> Unit,
    template: QuickTaskTemplate? = null,
) {
    val initialToday = today.ifEmpty { java.time.LocalDate.now().toString() }
    val context = LocalContext.current
    val locale = appLocale()
    val notificationsEnabled = remember { ReminderNotifications.enabled(context) }
    val exactAlarmsAllowed = remember { ReminderScheduler.canScheduleExactAlarms(context) }
    val formKey = rule?.id ?: template?.id ?: "new"
    var title by rememberSaveable(formKey) {
        mutableStateOf(rule?.title ?: template?.let { context.getString(it.titleRes) } ?: "")
    }
    var description by rememberSaveable(formKey) { mutableStateOf(rule?.description ?: "") }
    var calendar by rememberSaveable(formKey) {
        mutableStateOf(rule?.calendar ?: templateCalendar(template, defaultCalendar))
    }
    var dtstartDate by rememberSaveable(formKey) { mutableStateOf(rule?.dtstartDate ?: initialToday) }
    var dueTime by rememberSaveable(formKey) { mutableStateOf(rule?.dueTime ?: "") }
    var reminderTime by rememberSaveable(formKey) { mutableStateOf(rule?.reminderTime ?: "") }
    var category by rememberSaveable(formKey) { mutableStateOf(rule?.category ?: "") }
    var trackStreak by rememberSaveable(formKey) { mutableStateOf(rule?.trackStreak ?: false) }
    var effectiveFrom by rememberSaveable(formKey) { mutableStateOf(initialToday) }

    val initialSpec = remember(formKey) {
        when {
            rule != null -> parseScheduleSpec(rule.rrule)
                ?: ScheduleSpec(kind = PresetKind.CUSTOM, custom = rule.rrule)
            template != null -> template.spec
            else -> ScheduleSpec(kind = PresetKind.DAILY)
        }
    }
    var spec by rememberSaveable(formKey, stateSaver = ScheduleSpecSaver) {
        mutableStateOf(initialSpec)
    }
    val scheduleProblem = scheduleIssue(spec, dtstartDate, locale)
    val computedRrule: String = if (rule != null && spec == initialSpec) {
        rule.rrule
    } else {
        buildRRule(spec)
    }
    val scheduleChanged = rule != null && (
        computedRrule != rule.rrule ||
            dtstartDate != rule.dtstartDate ||
            calendar != rule.calendar
        )

    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var previewing by remember { mutableStateOf(false) }
    var pendingPreview by remember { mutableStateOf<EditPreview?>(null) }
    val scope = rememberCoroutineScope()

    BackHandler(enabled = !saving && !previewing && pendingPreview == null) { onCancel() }

    val saveNow: () -> Unit = {
        saving = true
        error = null
        scope.launch {
            try {
                if (rule == null) {
                    repo.createRule(
                        CreateRuleInput(
                            title = title.trim(),
                            description = description.trim().takeIf { it.isNotEmpty() },
                            rrule = computedRrule,
                            dtstartDate = dtstartDate.trim(),
                            dueTime = dueTime.trim().takeIf { it.isNotEmpty() },
                            reminderTime = reminderTime.trim().takeIf { it.isNotEmpty() },
                            calendar = calendar,
                            createdDate = initialToday,
                            trackStreak = trackStreak,
                            category = category.trim().takeIf { it.isNotEmpty() },
                        ),
                    )
                } else {
                    repo.updateRule(
                        rule.id,
                        UpdateRuleInput(
                            title = title.trim(),
                            description = description.trim().takeIf { it.isNotEmpty() },
                            rrule = computedRrule,
                            dtstartDate = dtstartDate.trim(),
                            dueTime = dueTime.trim().takeIf { it.isNotEmpty() },
                            reminderTime = reminderTime.trim().takeIf { it.isNotEmpty() },
                            calendar = calendar,
                            trackStreak = trackStreak,
                            category = category.trim().takeIf { it.isNotEmpty() },
                            effectiveFrom = effectiveFrom.trim(),
                        ),
                    )
                }
                onSaved()
            } catch (e: IllegalArgumentException) {
                error = e.message ?: context.getString(R.string.tasks_form_could_not_save)
            } catch (e: Exception) {
                error = e.message ?: context.getString(R.string.tasks_form_could_not_save)
            } finally {
                saving = false
            }
        }
    }

    fun validationProblem(): String? {
        if (title.isBlank()) return context.getString(R.string.tasks_form_title_required)
        scheduleProblem?.let { return it }
        return when {
            computedRrule.isBlank() -> context.getString(R.string.tasks_form_schedule_required)
            !validateRRule(computedRrule, dtstartDate) -> context.getString(R.string.tasks_form_invalid)
            else -> null
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onCancel) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
            }
            Text(
                stringResource(if (rule == null) R.string.tasks_form_new else R.string.tasks_form_edit),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
        }

        OutlinedTextField(
            value = title,
            onValueChange = { title = it },
            label = { Text(stringResource(R.string.tasks_form_title)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = description,
            onValueChange = { description = it },
            label = { Text(stringResource(R.string.tasks_form_description)) },
            minLines = 2,
            maxLines = 4,
            modifier = Modifier.fillMaxWidth(),
        )

        // ---- Calendar (before Schedule: month/day anchors depend on it) -----
        Text(stringResource(R.string.tasks_form_calendar), style = MaterialTheme.typography.titleMedium)
        ChipRow {
            CALENDAR_KINDS.forEach { kind ->
                FilterChip(
                    selected = calendar == kind,
                    onClick = { calendar = kind },
                    label = { Text(localizedCalendarLabel(kind)) },
                )
            }
        }
        Text(
            stringResource(R.string.tasks_form_calendar_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        // ---- Schedule ------------------------------------------------------
        Text(stringResource(R.string.tasks_form_schedule), style = MaterialTheme.typography.titleMedium)
        ScheduleEditor(
            spec = spec,
            onSpecChange = { spec = it },
            calendar = calendar,
            dtstart = dtstartDate,
        )
        val previewError = scheduleProblem ?: if (
            computedRrule.isNotBlank() && !validateRRule(computedRrule, dtstartDate)
        ) {
            context.getString(R.string.tasks_form_invalid)
        } else {
            null
        }
        val scheduleAnchor = if (
            rule != null && Dates.isValidDate(effectiveFrom) && effectiveFrom > initialToday
        ) {
            effectiveFrom
        } else {
            initialToday
        }
        val nextDates = remember(computedRrule, dtstartDate, calendar, scheduleAnchor, previewError) {
            if (previewError != null) {
                emptyList()
            } else {
                upcomingOccurrences(
                    rrule = computedRrule,
                    dtstart = dtstartDate,
                    calendar = calendar,
                    from = scheduleAnchor,
                    limit = 3,
                )
            }
        }
        Card(
            modifier = Modifier.fillMaxWidth().testTag("schedule-preview"),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant,
            ),
        ) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    stringResource(R.string.tasks_form_repeats),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (previewError != null) {
                    Text(
                        previewError,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                } else {
                    Text(
                        describeRRule(computedRrule, calendar, locale),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        stringResource(R.string.tasks_form_next),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                    if (nextDates.isEmpty()) {
                        Text(
                            stringResource(R.string.tasks_form_none_next),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("next-occurrences"),
                        )
                    } else {
                        Text(
                            nextDates.joinToString(" · ") { formatDateMedium(it, locale) },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("next-occurrences"),
                        )
                    }
                }
            }
        }

        DateField(
            label = stringResource(R.string.tasks_form_starts),
            value = dtstartDate,
            onValueChange = { dtstartDate = it },
        )
        Text(
            stringResource(R.string.tasks_form_created_floor),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        TimeField(
            label = stringResource(R.string.tasks_form_due_time),
            value = dueTime,
            onValueChange = { dueTime = it },
            supportingText = stringResource(R.string.tasks_form_due_help),
        )
        TimeQuickPicks(
            prefix = stringResource(R.string.tasks_form_quick_due),
            value = dueTime,
            onValueChange = { dueTime = it },
        )
        TimeField(
            label = stringResource(R.string.tasks_form_remind),
            value = reminderTime,
            onValueChange = { reminderTime = it },
            supportingText = when {
                reminderTime.isNotBlank() && !notificationsEnabled ->
                    context.getString(R.string.tasks_form_remind_no_permission)
                reminderTime.isNotBlank() && !exactAlarmsAllowed ->
                    context.getString(R.string.tasks_form_remind_inexact)
                else -> context.getString(R.string.tasks_form_remind_help)
            },
        )
        TimeQuickPicks(
            prefix = stringResource(R.string.tasks_form_quick_remind),
            value = reminderTime,
            onValueChange = { reminderTime = it },
        )
        OutlinedTextField(
            value = category,
            onValueChange = { category = it },
            label = { Text(stringResource(R.string.tasks_form_category)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(
                checked = trackStreak,
                onCheckedChange = { trackStreak = it },
            )
            Text(stringResource(R.string.tasks_form_streak))
        }

        if (rule != null) {
            DateField(
                label = stringResource(R.string.tasks_form_effective),
                value = effectiveFrom,
                onValueChange = { effectiveFrom = it },
            )
            Text(
                stringResource(R.string.tasks_form_effective_help),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        error?.let { text ->
            Text(text, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = onCancel,
                enabled = !saving && !previewing,
                modifier = Modifier.weight(1f),
            ) { Text(stringResource(R.string.action_cancel)) }
            Button(
                onClick = {
                    val problem = validationProblem()
                    if (problem != null) {
                        error = problem
                        return@Button
                    }
                    error = null
                    if (rule != null && scheduleChanged) {
                        previewing = true
                        scope.launch {
                            try {
                                pendingPreview = repo.previewRuleEdit(
                                    ruleId = rule.id,
                                    rrule = computedRrule,
                                    dtstartDate = dtstartDate.trim(),
                                    calendar = calendar,
                                    effectiveFrom = effectiveFrom.trim(),
                                )
                            } catch (e: Exception) {
                                error = e.message ?: context.getString(R.string.tasks_form_could_not_preview)
                            } finally {
                                previewing = false
                            }
                        }
                    } else {
                        saveNow()
                    }
                },
                enabled = !saving && !previewing,
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    stringResource(
                        when {
                            saving -> R.string.tasks_form_saving
                            previewing -> R.string.tasks_form_checking
                            rule == null -> R.string.tasks_form_create
                            else -> R.string.tasks_form_save
                        },
                    ),
                )
            }
        }
        Spacer(Modifier.height(24.dp))
    }

    pendingPreview?.let { preview ->
        ScheduleChangeSheet(
            preview = preview,
            effectiveFrom = effectiveFrom,
            saving = saving,
            onConfirm = {
                pendingPreview = null
                saveNow()
            },
            onDismiss = { pendingPreview = null },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TimeQuickPicks(
    prefix: String,
    value: String,
    onValueChange: (String) -> Unit,
) {
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        TIME_PRESETS.forEach { time ->
            FilterChip(
                selected = value == time,
                onClick = { onValueChange(time) },
                label = { Text(time) },
                modifier = Modifier.testTag("quick-$prefix-$time"),
            )
        }
    }
}

private val TIME_PRESETS: List<String> = listOf("09:00", "12:00", "18:00", "21:00")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ScheduleChangeSheet(
    preview: EditPreview,
    effectiveFrom: String,
    saving: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val locale = appLocale()
    val effectiveLabel = runCatching { formatDateMedium(effectiveFrom, locale) }.getOrDefault(effectiveFrom)
    ModalBottomSheet(
        onDismissRequest = { if (!saving) onDismiss() },
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                stringResource(R.string.preview_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            Text(
                stringResource(R.string.preview_takes_effect, effectiveLabel),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!preview.changed) {
                Text(
                    stringResource(R.string.preview_no_change),
                    style = MaterialTheme.typography.bodyMedium,
                )
            } else {
                if (preview.added.isNotEmpty()) {
                    PreviewChangeRow(
                        title = stringResource(R.string.preview_adds, preview.added.size),
                        dates = preview.added,
                    )
                }
                if (preview.withdrawn.isNotEmpty()) {
                    PreviewChangeRow(
                        title = stringResource(R.string.preview_withdraws, preview.withdrawn.size),
                        dates = preview.withdrawn.map { it.scheduledDate },
                    )
                }
                if (preview.neutralised.isNotEmpty()) {
                    PreviewChangeRow(
                        title = stringResource(R.string.preview_marks, preview.neutralised.size),
                        dates = preview.neutralised.map { it.scheduledDate },
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    enabled = !saving,
                    modifier = Modifier.weight(1f),
                ) { Text(stringResource(R.string.preview_keep_editing)) }
                Button(
                    onClick = onConfirm,
                    enabled = !saving,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        stringResource(
                            if (saving) R.string.tasks_form_saving else R.string.preview_apply,
                        ),
                    )
                }
            }
        }
    }
}

@Composable
private fun PreviewChangeRow(
    title: String,
    dates: List<String>,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
        )
        val locale = appLocale()
        val overflow = (dates.size - 4).coerceAtLeast(0)
        val moreText = if (overflow > 0) stringResource(R.string.calendar_more, overflow) else ""
        Text(
            summarizeDates(dates, locale, moreText = moreText),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun summarizeDates(
    dates: List<String>,
    locale: Locale,
    limit: Int = 4,
    moreText: String = "",
): String {
    val shown = dates.take(limit).joinToString(" · ") { date ->
        runCatching { formatDateMedium(date, locale) }.getOrDefault(date)
    }
    return if (dates.size > limit) "$shown · $moreText" else shown
}

@Composable
private fun ChipRow(content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}

/** Saves the schedule builder state across rotation/process death. */
internal val ScheduleSpecSaver: Saver<ScheduleSpec, Any> = listSaver(
    save = { spec ->
        listOf(
            spec.kind.name,
            spec.days.joinToString(",") { it.name },
            spec.monthDays.sorted().joinToString(","),
            spec.monthMode.name,
            spec.selectedMonths.sorted().joinToString(","),
            spec.interval,
            spec.custom,
            spec.monthlyDayMode.name,
            spec.nthWeekday?.name ?: "",
            spec.nthOrdinal,
            spec.endMode.name,
            spec.endDate,
            spec.endCount,
        )
    },
    restore = { saved ->
        runCatching {
            fun codes(value: String): List<String> =
                value.split(",").map { it.trim() }.filter { it.isNotEmpty() }
            ScheduleSpec(
                kind = PresetKind.valueOf(saved[0] as String),
                days = codes(saved[1] as String).map { WeekdayKey.valueOf(it) }.toSet(),
                monthDays = codes(saved[2] as String).map { it.toInt() }.toSet(),
                monthMode = MonthMode.valueOf(saved[3] as String),
                selectedMonths = codes(saved[4] as String).map { it.toInt() }.toSet(),
                interval = saved[5] as Int,
                custom = saved[6] as String,
                monthlyDayMode = (saved.getOrNull(7) as? String)
                    ?.let { runCatching { MonthlyDayMode.valueOf(it) }.getOrNull() }
                    ?: MonthlyDayMode.DAYS,
                nthWeekday = (saved.getOrNull(8) as? String)
                    ?.takeIf { it.isNotEmpty() }
                    ?.let { runCatching { WeekdayKey.valueOf(it) }.getOrNull() },
                nthOrdinal = saved.getOrNull(9) as? Int ?: 1,
                endMode = (saved.getOrNull(10) as? String)
                    ?.let { runCatching { EndMode.valueOf(it) }.getOrNull() }
                    ?: EndMode.NEVER,
                endDate = saved.getOrNull(11) as? String ?: "",
                endCount = saved.getOrNull(12) as? Int ?: 0,
            )
        }.getOrNull()
    },
)
