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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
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
) {
    var rules by remember { mutableStateOf<List<Rule>?>(null) }
    var confirmArchive by remember { mutableStateOf<Rule?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(refreshToken) {
        rules = repo.rules(includeArchived = true)
    }

    fun mutate(block: suspend () -> Unit) {
        scope.launch {
            runCatching { block() }
                .onFailure { message = it.message ?: "Could not update the task" }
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
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    "Recurring tasks",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    "Repeating commitments. Time away lives under Settings, never as a task.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Button(onClick = onNewTask) {
                Icon(Icons.Default.Add, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text("New task")
            }
        }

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
                    TextButton(onClick = { message = null }) { Text("OK") }
                }
            }
        }

        if (active.isEmpty() && paused.isEmpty()) {
            Column(
                Modifier.fillMaxWidth().padding(vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text("No recurring tasks yet.", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Tap New task to create your first commitment.",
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
                "Paused · not generating",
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
                "Archived · history preserved",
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
            title = { Text("Archive task?") },
            text = {
                Text(
                    "\"${rule.title}\" stops generating new occurrences. Past entries stay in your history.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    mutate { repo.archiveRule(rule.id) }
                    confirmArchive = null
                }) { Text("Archive") }
            },
            dismissButton = {
                TextButton(onClick = { confirmArchive = null }) { Text("Keep") }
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
                            contentDescription = "More actions for ${rule.title}"
                        },
                    ) {
                        Icon(Icons.Default.MoreVert, contentDescription = null)
                    }
                    DropdownMenu(
                        expanded = menuOpen,
                        onDismissRequest = { menuOpen = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text("Duplicate") },
                            onClick = {
                                menuOpen = false
                                onDuplicate()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(if (rule.paused) "Resume" else "Pause") },
                            onClick = {
                                menuOpen = false
                                onTogglePause()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Archive", color = MaterialTheme.colorScheme.error) },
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
                    "Paused · resume from the menu",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onEdit, contentPadding = PaddingValues(horizontal = 8.dp)) {
                    Text("Edit")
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
                TextButton(onClick = onRestore) { Text("Restore") }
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
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            describeRRule(rule.rrule, rule.calendar),
            style = MaterialTheme.typography.bodyMedium,
            color = detailColor,
        )
        if (rule.calendar != CalendarKind.GREGORIAN) {
            Text(
                "· ${calendarLabel(rule.calendar)}",
                style = MaterialTheme.typography.bodySmall,
                color = if (muted) detailColor else MaterialTheme.colorScheme.primary,
            )
        }
    }
    val meta = listOfNotNull(
        rule.category?.takeIf { it.isNotBlank() },
        if (rule.trackStreak) "streak on" else null,
        rule.dueTime?.let { "due $it" },
        rule.reminderTime?.let { "reminds $it" },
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
    val formKey = rule?.id ?: template?.id ?: "new"
    var title by rememberSaveable(formKey) { mutableStateOf(rule?.title ?: template?.title ?: "") }
    var description by rememberSaveable(formKey) { mutableStateOf(rule?.description ?: "") }
    var calendar by rememberSaveable(formKey) {
        mutableStateOf(rule?.calendar ?: defaultCalendar)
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
    val scheduleProblem = scheduleIssue(spec, dtstartDate)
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
                error = e.message ?: "Could not save the task"
            } catch (e: Exception) {
                error = e.message ?: "Could not save the task"
            } finally {
                saving = false
            }
        }
    }

    fun validationProblem(): String? {
        if (title.isBlank()) return "A title is required."
        scheduleProblem?.let { return it }
        return when {
            computedRrule.isBlank() -> "A schedule is required."
            !validateRRule(computedRrule, dtstartDate) -> "That schedule is not valid."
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
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Text(
                if (rule == null) "New task" else "Edit task",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
        }

        OutlinedTextField(
            value = title,
            onValueChange = { title = it },
            label = { Text("Title") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = description,
            onValueChange = { description = it },
            label = { Text("Description (optional)") },
            minLines = 2,
            maxLines = 4,
            modifier = Modifier.fillMaxWidth(),
        )

        // ---- Calendar (before Schedule: month/day anchors depend on it) -----
        Text("Calendar", style = MaterialTheme.typography.titleMedium)
        ChipRow {
            CALENDAR_KINDS.forEach { kind ->
                FilterChip(
                    selected = calendar == kind,
                    onClick = { calendar = kind },
                    label = { Text(calendarLabel(kind)) },
                )
            }
        }
        Text(
            "Month and day anchors are interpreted in this calendar.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        // ---- Schedule ------------------------------------------------------
        Text("Schedule", style = MaterialTheme.typography.titleMedium)
        ScheduleEditor(
            spec = spec,
            onSpecChange = { spec = it },
            calendar = calendar,
            dtstart = dtstartDate,
        )
        val previewError = scheduleProblem ?: if (
            computedRrule.isNotBlank() && !validateRRule(computedRrule, dtstartDate)
        ) {
            "That schedule is not valid."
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
                    "Repeats",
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
                        describeRRule(computedRrule, calendar),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        "Next occurrences",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                    if (nextDates.isEmpty()) {
                        Text(
                            "None in the next 12 years from today.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("next-occurrences"),
                        )
                    } else {
                        Text(
                            nextDates.joinToString(" · ") { formatDateMedium(it) },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("next-occurrences"),
                        )
                    }
                }
            }
        }

        DateField(
            label = "Starts on",
            value = dtstartDate,
            onValueChange = { dtstartDate = it },
        )
        Text(
            "Nothing is ever materialised before the task was created.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        TimeField(
            label = "Due time",
            value = dueTime,
            onValueChange = { dueTime = it },
            supportingText = "Optional. When set, lateness becomes measurable.",
        )
        TimeQuickPicks(prefix = "due", value = dueTime, onValueChange = { dueTime = it })
        TimeField(
            label = "Remind me at",
            value = reminderTime,
            onValueChange = { reminderTime = it },
            supportingText = "Optional local notification time on the occurrence day.",
        )
        TimeQuickPicks(prefix = "remind", value = reminderTime, onValueChange = { reminderTime = it })
        OutlinedTextField(
            value = category,
            onValueChange = { category = it },
            label = { Text("Category (optional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(
                checked = trackStreak,
                onCheckedChange = { trackStreak = it },
            )
            Text("Track a streak for this task")
        }

        if (rule != null) {
            DateField(
                label = "Effective from",
                value = effectiveFrom,
                onValueChange = { effectiveFrom = it },
            )
            Text(
                "Schedule edits open a new version from this date. Settled history is never rewritten.",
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
            ) { Text("Cancel") }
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
                                error = e.message ?: "Could not preview the schedule change"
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
                    when {
                        saving -> "Saving…"
                        previewing -> "Checking…"
                        rule == null -> "Create task"
                        else -> "Save changes"
                    },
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
    val effectiveLabel = runCatching { formatDateMedium(effectiveFrom) }.getOrDefault(effectiveFrom)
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
                "Schedule change preview",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            Text(
                "Takes effect from $effectiveLabel. Settled history is never rewritten.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!preview.changed) {
                Text(
                    "No pending ledger entries change. The new schedule starts on this date.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            } else {
                if (preview.added.isNotEmpty()) {
                    PreviewChangeRow(
                        title = "Adds ${preview.added.size} new occurrence${plural(preview.added.size)}",
                        dates = preview.added,
                    )
                }
                if (preview.withdrawn.isNotEmpty()) {
                    PreviewChangeRow(
                        title = "Withdraws ${preview.withdrawn.size} pending occurrence${plural(preview.withdrawn.size)}",
                        dates = preview.withdrawn.map { it.scheduledDate },
                    )
                }
                if (preview.neutralised.isNotEmpty()) {
                    PreviewChangeRow(
                        title = "Marks ${preview.neutralised.size} past pending occurrence${plural(preview.neutralised.size)} as skipped",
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
                ) { Text("Keep editing") }
                Button(
                    onClick = onConfirm,
                    enabled = !saving,
                    modifier = Modifier.weight(1f),
                ) { Text(if (saving) "Saving…" else "Apply change") }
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
        Text(
            summarizeDates(dates),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun plural(count: Int): String = if (count == 1) "" else "s"

private fun summarizeDates(dates: List<String>, limit: Int = 4): String {
    val shown = dates.take(limit).joinToString(" · ") { date ->
        runCatching { formatDateMedium(date) }.getOrDefault(date)
    }
    return if (dates.size > limit) "$shown · +${dates.size - limit} more" else shown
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
