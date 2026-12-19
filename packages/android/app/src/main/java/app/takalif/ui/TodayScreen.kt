package app.takalif.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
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

private val STATUS_LABEL = mapOf(
    OccurrenceStatus.DONE to "Done",
    OccurrenceStatus.MISSED to "Missed",
    OccurrenceStatus.SKIPPED to "Skipped",
)

/**
 * Today: one day of the ledger with check-off, day navigation, notes, the
 * recovery prompt for a long absence, and a warning for rules that fail to
 * expand. Mirrors the web TodayView contract on the on-device repository.
 */
@Composable
fun TodayScreen(
    repo: TakalifRepository,
    refreshToken: Int,
    date: String?,
    onDateChange: (String?) -> Unit,
    onMutated: () -> Unit,
    onNewTask: () -> Unit,
) {
    var snapshot by remember { mutableStateOf<DaySnapshot?>(null) }
    var settings by remember { mutableStateOf<Settings?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var noteTarget by remember { mutableStateOf<Occurrence?>(null) }
    var dismissedPromptKey by rememberSaveable { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(refreshToken, date) {
        settings = repo.settings()
        snapshot = repo.day(date)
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // ---- Date header + navigation --------------------------------------
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = if (isToday) "Today" else formatDayLabel(viewing),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                )
                val sub = listOfNotNull(
                    if (isToday) formatDateLong(viewing) else formatDateLong(viewing),
                    hijriSubLabel(viewing, settings),
                ).distinct()
                Text(
                    text = sub.joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = { onDateChange(Dates.addDays(viewing, -1)) }) {
                Icon(Icons.Default.KeyboardArrowLeft, contentDescription = "Previous day")
            }
            IconButton(onClick = { onDateChange(Dates.addDays(viewing, 1)) }) {
                Icon(Icons.Default.KeyboardArrowRight, contentDescription = "Next day")
            }
        }
        if (!isToday) {
            TextButton(onClick = { onDateChange(null) }, contentPadding = PaddingValues(0.dp)) {
                Text("Back to today (${formatDayLabel(snap.today)})")
            }
        }

        // ---- Recovery prompt -----------------------------------------------
        val prompt = snap.recoveryPrompt
        val promptKey = prompt?.let { "${it.from}:${it.to}" }
        if (prompt != null && promptKey != dismissedPromptKey) {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                ),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "${prompt.count} unlogged occurrence${if (prompt.count == 1) "" else "s"} " +
                            "from ${formatDayLabel(prompt.from)} to ${formatDayLabel(prompt.to)}, " +
                            "recorded as missed.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            scope.launch {
                                runCatching { repo.bulkExcuse(prompt.from, prompt.to, prompt.ruleIds) }
                                    .onFailure { message = it.message }
                                onMutated()
                            }
                        }) { Text("We were away — excuse all") }
                        TextButton(onClick = { dismissedPromptKey = promptKey }) {
                            Text("Dismiss")
                        }
                    }
                }
            }
        }

        // ---- Failed rules warning ------------------------------------------
        if (snap.failedRules.isNotEmpty()) {
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                ),
            ) {
                Text(
                    text = if (snap.failedRules.size == 1) {
                        "A task could not be expanded, so it is generating nothing. Check the tasks list."
                    } else {
                        "${snap.failedRules.size} tasks could not be expanded, so they are generating nothing. Check the tasks list."
                    },
                    modifier = Modifier.padding(16.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
        }

        // ---- Action message ------------------------------------------------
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
                    TextButton(onClick = { message = null }) { Text("OK") }
                }
            }
        }

        // ---- Empty state ---------------------------------------------------
        if (snap.occurrences.isEmpty()) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    if (isToday) "Nothing due today." else "Nothing due on this day.",
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    "Enjoy it, or add a recurring task.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(onClick = onNewTask) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("New task")
                }
            }
        }

        // ---- Occurrences ---------------------------------------------------
        snap.occurrences.forEach { occ ->
            val rule = snap.rules[occ.ruleId]
            OccurrenceCard(
                occ = occ,
                title = rule?.title ?: "(archived)",
                category = rule?.category,
                calendar = rule?.calendar ?: CalendarKind.GREGORIAN,
                dayElapsed = dayElapsed,
                onStatus = { target, excuse ->
                    scope.launch {
                        message = null
                        if (excuse) {
                            when (val res = repo.excuseOccurrence(occ.id)) {
                                is ExcuseResult.Ok -> Unit
                                ExcuseResult.NotFound -> message = "Occurrence not found."
                                ExcuseResult.AlreadyDone ->
                                    message = "Occurrence is already done and cannot be excused"
                            }
                        } else {
                            when (val res = repo.changeOccurrenceStatus(occ.id, target)) {
                                is StatusChangeResult.Ok -> Unit
                                StatusChangeResult.Elapsed ->
                                    message = "This day has already closed; its status is locked."
                                StatusChangeResult.NotFound -> message = "Occurrence not found."
                            }
                        }
                        onMutated()
                    }
                },
                onUndo = {
                    scope.launch {
                        message = null
                        when (val res = repo.resetOccurrence(occ.id)) {
                            is StatusChangeResult.Ok -> Unit
                            StatusChangeResult.Elapsed ->
                                message = "This day has already closed, so it cannot be reopened."
                            StatusChangeResult.NotFound -> message = "Occurrence not found."
                        }
                        onMutated()
                    }
                },
                onEditNote = { noteTarget = occ },
            )
        }

        Spacer(Modifier.height(16.dp))
    }

    // ---- Note dialog ---------------------------------------------------------
    val target = noteTarget
    if (target != null) {
        var draft by remember(target.id) { mutableStateOf(target.note ?: "") }
        AlertDialog(
            onDismissRequest = { noteTarget = null },
            title = { Text("Note") },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    placeholder = { Text("Add a line of context…") },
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
                        noteTarget = null
                        onMutated()
                    }
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { noteTarget = null }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun OccurrenceCard(
    occ: Occurrence,
    title: String,
    category: String?,
    calendar: CalendarKind,
    dayElapsed: Boolean,
    onStatus: (OccurrenceStatus, Boolean) -> Unit,
    onUndo: () -> Unit,
    onEditNote: () -> Unit,
) {
    Card(Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    textDecoration = if (occ.status == OccurrenceStatus.DONE) {
                        TextDecoration.LineThrough
                    } else {
                        null
                    },
                )
                val meta = listOfNotNull(
                    category?.takeIf { it.isNotBlank() },
                    occ.dueTime?.let { "due $it" },
                    if (calendar != CalendarKind.GREGORIAN) calendarLabel(calendar) else null,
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

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                listOf(
                    OccurrenceStatus.DONE to StatusColors.Done,
                    OccurrenceStatus.MISSED to StatusColors.Missed,
                    OccurrenceStatus.SKIPPED to StatusColors.Skipped,
                ).forEach { (target, color) ->
                    val isCurrent = occ.status == target
                    val isExcuse = dayElapsed && occ.status == OccurrenceStatus.MISSED && target == OccurrenceStatus.SKIPPED
                    val enabled = if (dayElapsed) isExcuse else !isCurrent
                    StatusChip(
                        label = STATUS_LABEL.getValue(target),
                        selected = isCurrent,
                        color = color,
                        enabled = enabled,
                        onClick = { onStatus(target, isExcuse) },
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onEditNote, contentPadding = PaddingValues(horizontal = 4.dp)) {
                    Text(if (occ.note.isNullOrBlank()) "Add note" else "Edit note")
                }
                if (!dayElapsed && occ.status != OccurrenceStatus.PENDING) {
                    TextButton(onClick = onUndo, contentPadding = PaddingValues(horizontal = 4.dp)) {
                        Text("Undo")
                    }
                }
            }
        }
    }
}
