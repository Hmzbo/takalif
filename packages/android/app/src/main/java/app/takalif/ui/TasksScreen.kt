package app.takalif.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.takalif.core.CalendarKind
import app.takalif.core.MonthMode
import app.takalif.core.PresetKind
import app.takalif.core.Rule
import app.takalif.core.ScheduleSpec
import app.takalif.core.WeekdayKey
import app.takalif.core.buildRRule
import app.takalif.core.describeRRule
import app.takalif.core.parseScheduleSpec
import app.takalif.core.scheduleIssue
import app.takalif.core.validateRRule
import app.takalif.data.CreateRuleInput
import app.takalif.data.TakalifRepository
import app.takalif.data.UpdateRuleInput
import kotlinx.coroutines.launch

/**
 * Recurring tasks: the list of rules (active + archived) and the create/edit
 * form. Edits that change the schedule open a new version from "Effective
 * from"; settled history is never rewritten.
 */
@Composable
fun TasksScreen(
    repo: TakalifRepository,
    refreshToken: Int,
    onMutated: () -> Unit,
) {
    var rules by remember { mutableStateOf<List<Rule>?>(null) }
    var today by remember { mutableStateOf("") }
    var defaultCalendar by remember { mutableStateOf(CalendarKind.GREGORIAN) }
    var creating by rememberSaveable { mutableStateOf(false) }
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmArchive by remember { mutableStateOf<Rule?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(refreshToken) {
        today = repo.today()
        defaultCalendar = repo.settings().defaultCalendar
        rules = repo.rules(includeArchived = true)
    }

    val loaded = rules
    if (loaded == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    val editing = editingId?.let { id -> loaded.firstOrNull { it.id == id } }
    if (creating || editing != null) {
        TaskForm(
            repo = repo,
            rule = editing,
            today = today,
            defaultCalendar = defaultCalendar,
            onSaved = {
                creating = false
                editingId = null
                onMutated()
            },
            onCancel = {
                creating = false
                editingId = null
            },
        )
        return
    }

    val active = loaded.filter { it.active }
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
            Button(onClick = { creating = true }) {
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

        if (active.isEmpty()) {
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
                onEdit = { editingId = rule.id },
                onArchive = { confirmArchive = rule },
            )
        }

        if (archived.isNotEmpty()) {
            Text(
                "Archived · history preserved",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
            archived.forEach { rule ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            rule.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            describeRRule(rule.rrule, rule.calendar),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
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
                    scope.launch {
                        runCatching { repo.archiveRule(rule.id) }
                            .onFailure { message = it.message }
                        confirmArchive = null
                        onMutated()
                    }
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
    onArchive: () -> Unit,
) {
    Card(Modifier.fillMaxWidth().clickable(onClick = onEdit)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                rule.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    describeRRule(rule.rrule, rule.calendar),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (rule.calendar != CalendarKind.GREGORIAN) {
                    Text(
                        "· ${calendarLabel(rule.calendar)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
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
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (!rule.description.isNullOrBlank()) {
                Text(rule.description, style = MaterialTheme.typography.bodyMedium)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = onEdit, contentPadding = PaddingValues(horizontal = 8.dp)) {
                    Text("Edit")
                }
                TextButton(onClick = onArchive, contentPadding = PaddingValues(horizontal = 8.dp)) {
                    Text("Archive", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TaskForm(
    repo: TakalifRepository,
    rule: Rule?,
    today: String,
    defaultCalendar: CalendarKind,
    onSaved: () -> Unit,
    onCancel: () -> Unit,
) {
    val initialToday = today.ifEmpty { java.time.LocalDate.now().toString() }
    var title by rememberSaveable(rule?.id) { mutableStateOf(rule?.title ?: "") }
    var description by rememberSaveable(rule?.id) { mutableStateOf(rule?.description ?: "") }
    var calendar by rememberSaveable(rule?.id) {
        mutableStateOf(rule?.calendar ?: defaultCalendar)
    }
    var dtstartDate by rememberSaveable(rule?.id) { mutableStateOf(rule?.dtstartDate ?: initialToday) }
    var dueTime by rememberSaveable(rule?.id) { mutableStateOf(rule?.dueTime ?: "") }
    var reminderTime by rememberSaveable(rule?.id) { mutableStateOf(rule?.reminderTime ?: "") }
    var category by rememberSaveable(rule?.id) { mutableStateOf(rule?.category ?: "") }
    var trackStreak by rememberSaveable(rule?.id) { mutableStateOf(rule?.trackStreak ?: false) }
    var effectiveFrom by rememberSaveable(rule?.id) { mutableStateOf(initialToday) }

    val initialSpec = remember(rule?.id) {
        if (rule == null) {
            ScheduleSpec(kind = PresetKind.DAILY)
        } else {
            parseScheduleSpec(rule.rrule)
                ?: ScheduleSpec(kind = PresetKind.CUSTOM, custom = rule.rrule)
        }
    }
    var spec by rememberSaveable(rule?.id, stateSaver = ScheduleSpecSaver) {
        mutableStateOf(initialSpec)
    }
    val scheduleProblem = scheduleIssue(spec)
    val computedRrule: String = if (rule != null && spec == initialSpec) {
        rule.rrule
    } else {
        buildRRule(spec)
    }

    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    BackHandler(enabled = !saving) { onCancel() }

    Column(
        modifier = Modifier
            .fillMaxSize()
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
        Card(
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
                }
            }
        }

        // ---- Calendar ------------------------------------------------------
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
        TimeField(
            label = "Remind me at",
            value = reminderTime,
            onValueChange = { reminderTime = it },
            supportingText = "Optional local notification time on the occurrence day.",
        )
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
                enabled = !saving,
                modifier = Modifier.weight(1f),
            ) { Text("Cancel") }
            Button(
                onClick = {
                    if (title.isBlank()) {
                        error = "A title is required."
                        return@Button
                    }
                    val problem = scheduleProblem ?: when {
                        computedRrule.isBlank() -> "A schedule is required."
                        !validateRRule(computedRrule, dtstartDate) -> "That schedule is not valid."
                        else -> null
                    }
                    if (problem != null) {
                        error = problem
                        return@Button
                    }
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
                },
                enabled = !saving,
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    when {
                        saving -> "Saving…"
                        rule == null -> "Create task"
                        else -> "Save changes"
                    },
                )
            }
        }
        Spacer(Modifier.height(24.dp))
    }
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
            )
        }.getOrNull()
    },
)
