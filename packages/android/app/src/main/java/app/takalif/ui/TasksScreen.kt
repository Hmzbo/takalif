package app.takalif.ui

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
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.takalif.core.CalendarKind
import app.takalif.core.PresetKind
import app.takalif.core.Rule
import app.takalif.core.WeekdayKey
import app.takalif.core.WEEKDAYS_LIST
import app.takalif.core.buildRRule
import app.takalif.core.describeRRule
import app.takalif.core.parseMonthDays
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
    var creating by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Rule?>(null) }
    var confirmArchive by remember { mutableStateOf<Rule?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(refreshToken) {
        today = repo.today()
        rules = repo.rules(includeArchived = true)
    }

    if (creating || editing != null) {
        TaskForm(
            repo = repo,
            rule = editing,
            today = today,
            onSaved = {
                creating = false
                editing = null
                onMutated()
            },
            onCancel = {
                creating = false
                editing = null
            },
        )
        return
    }

    val loaded = rules
    if (loaded == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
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
                onEdit = { editing = rule },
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
                            describeRRule(rule.rrule),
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
                    describeRRule(rule.rrule),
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
    onSaved: () -> Unit,
    onCancel: () -> Unit,
) {
    val initialToday = today.ifEmpty { java.time.LocalDate.now().toString() }
    var title by remember(rule?.id) { mutableStateOf(rule?.title ?: "") }
    var description by remember(rule?.id) { mutableStateOf(rule?.description ?: "") }
    var calendar by remember(rule?.id) { mutableStateOf(rule?.calendar ?: CalendarKind.GREGORIAN) }
    var dtstartDate by remember(rule?.id) { mutableStateOf(rule?.dtstartDate ?: initialToday) }
    var dueTime by remember(rule?.id) { mutableStateOf(rule?.dueTime ?: "") }
    var reminderTime by remember(rule?.id) { mutableStateOf(rule?.reminderTime ?: "") }
    var category by remember(rule?.id) { mutableStateOf(rule?.category ?: "") }
    var trackStreak by remember(rule?.id) { mutableStateOf(rule?.trackStreak ?: false) }
    var effectiveFrom by remember(rule?.id) { mutableStateOf(initialToday) }

    // Create-mode schedule builder.
    var preset by remember(rule?.id) { mutableStateOf(PresetKind.DAILY) }
    var days by remember(rule?.id) { mutableStateOf(emptySet<WeekdayKey>()) }
    var monthDaysText by remember(rule?.id) { mutableStateOf("1") }
    var intervalText by remember(rule?.id) { mutableStateOf("1") }
    var customText by remember(rule?.id) { mutableStateOf("") }

    // Edit-mode schedule starts read-only; the user opts into RRULE editing.
    var editRrule by remember(rule?.id) { mutableStateOf(rule?.rrule ?: "FREQ=DAILY") }
    var editingSchedule by remember(rule?.id) { mutableStateOf(false) }

    val computedRrule: String = if (rule == null) {
        if (preset == PresetKind.CUSTOM) {
            customText.trim()
        } else {
            buildRRule(
                kind = preset,
                days = days.toList(),
                monthDays = parseMonthDays(monthDaysText),
                interval = intervalText.toIntOrNull() ?: 1,
            )
        }
    } else {
        editRrule.trim()
    }

    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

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
        if (rule == null) {
            ChipRow {
                PresetKind.entries.forEach { p ->
                    FilterChip(
                        selected = preset == p,
                        onClick = { preset = p },
                        label = { Text(p.label) },
                    )
                }
            }
            when (preset) {
                PresetKind.WEEKLY -> {
                    ChipRow {
                        WEEKDAYS_LIST.forEach { day ->
                            FilterChip(
                                selected = day in days,
                                onClick = {
                                    days = if (day in days) days - day else days + day
                                },
                                label = { Text(day.label) },
                            )
                        }
                    }
                }
                PresetKind.MONTHLY -> {
                    OutlinedTextField(
                        value = monthDaysText,
                        onValueChange = { monthDaysText = it },
                        label = { Text("Days of the month") },
                        supportingText = { Text("Comma-separated, e.g. 1, 15. A day that does not exist is skipped, never moved.") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                else -> Unit
            }
            if (preset != PresetKind.CUSTOM && preset != PresetKind.WEEKDAYS) {
                OutlinedTextField(
                    value = intervalText,
                    onValueChange = { intervalText = it.filter(Char::isDigit) },
                    label = { Text("Every N (1 = every time)") },
                    supportingText = { Text("2 means every second day, week or month.") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (preset == PresetKind.CUSTOM) {
                OutlinedTextField(
                    value = customText,
                    onValueChange = { customText = it },
                    label = { Text("RRULE") },
                    placeholder = { Text("FREQ=WEEKLY;BYDAY=TU;INTERVAL=2") },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            val previewText = if (computedRrule.isNotEmpty() && validateRRule(computedRrule, dtstartDate)) {
                describeRRule(computedRrule)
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
                        "Will create: $computedRrule",
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (previewText != null) {
                        Text(
                            previewText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        } else {
            if (!editingSchedule) {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    ),
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            editRrule,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            describeRRule(editRrule),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        TextButton(
                            onClick = { editingSchedule = true },
                            contentPadding = PaddingValues(horizontal = 4.dp),
                        ) { Text("Change schedule…") }
                    }
                }
            } else {
                OutlinedTextField(
                    value = editRrule,
                    onValueChange = { editRrule = it },
                    label = { Text("RRULE") },
                    supportingText = { Text("A bare RFC 5545 value, e.g. FREQ=WEEKLY;BYDAY=TU;INTERVAL=2.") },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    describeRRule(editRrule),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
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

        OutlinedTextField(
            value = dueTime,
            onValueChange = { dueTime = it },
            label = { Text("Due time (optional, HH:MM)") },
            supportingText = { Text("When set, lateness becomes measurable.") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = reminderTime,
            onValueChange = { reminderTime = it },
            label = { Text("Remind me at (optional, HH:MM)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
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
                    if (computedRrule.isBlank()) {
                        error = "A schedule is required."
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
