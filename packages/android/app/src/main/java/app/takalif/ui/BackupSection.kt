package app.takalif.ui

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.takalif.R
import app.takalif.core.BackupDocument
import app.takalif.core.backupToJson
import app.takalif.core.ledgerToCsv
import app.takalif.core.parseBackupDocument
import app.takalif.core.rulesToVCalendar
import app.takalif.core.toLedgerCsvRows
import app.takalif.data.TakalifRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val MAX_BACKUP_BYTES = 50 * 1024 * 1024

/**
 * Backup & export via the system file picker (Storage Access Framework):
 * full JSON backup (restorable), CSV ledger (spreadsheet) and VTODO schedules
 * (calendar apps). No storage permission is needed — the user picks the file.
 *
 * Restore is explicit and confirmed, and replaces the whole on-device dataset
 * atomically (parse validates before any row is touched).
 */
@Composable
fun BackupSection(repo: TakalifRepository, onMutated: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var pendingRestore by remember { mutableStateOf<BackupDocument?>(null) }
    var lastBackupMillis by remember { mutableStateOf(loadLastBackupMillis(context)) }

    fun start() {
        busy = true
        message = null
        error = null
    }

    fun finish(failure: Throwable? = null, note: String? = null) {
        busy = false
        if (failure != null) {
            error = failure.message ?: context.getString(R.string.backup_could_not_read)
        } else if (note != null) {
            message = note
        }
    }

    suspend fun stamp(): String = runCatching { repo.today() }.getOrNull() ?: "backup"

    val exportBackup = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            start()
            var note: String? = null
            val failure = runCatching {
                val doc = repo.exportBackup()
                val json = backupToJson(doc)
                withContext(Dispatchers.IO) { writeTextFile(context, uri, json) }
                val nowMillis = System.currentTimeMillis()
                recordLastBackup(context, nowMillis)
                lastBackupMillis = nowMillis
                note = context.getString(
                    R.string.backup_saved,
                    doc.rules.size,
                    doc.occurrences.size,
                )
            }.exceptionOrNull()
            finish(failure, note)
        }
    }

    val exportCsv = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            start()
            var note: String? = null
            val failure = runCatching {
                val occurrences = repo.allOccurrences()
                val rules = repo.rules(includeArchived = true)
                val csv = withContext(Dispatchers.Default) {
                    ledgerToCsv(toLedgerCsvRows(occurrences, rules))
                }
                withContext(Dispatchers.IO) { writeTextFile(context, uri, csv) }
                note = context.getString(R.string.backup_ledger_saved, occurrences.size)
            }.exceptionOrNull()
            finish(failure, note)
        }
    }

    val exportVtodo = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/calendar"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            start()
            var note: String? = null
            val failure = runCatching {
                val rules = repo.rules(includeArchived = true)
                val ics = withContext(Dispatchers.Default) { rulesToVCalendar(rules) }
                withContext(Dispatchers.IO) { writeTextFile(context, uri, ics) }
                note = context.getString(R.string.backup_schedules_saved, rules.size)
            }.exceptionOrNull()
            finish(failure, note)
        }
    }

    val pickBackup = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            start()
            var parsed: BackupDocument? = null
            val failure = runCatching {
                val text = withContext(Dispatchers.IO) { readTextFile(context, uri) }
                parsed = parseBackupDocument(text)
            }.exceptionOrNull()
            val doc = parsed
            if (doc != null) {
                // Pause here: the user confirms before anything is replaced.
                busy = false
                message = null
                error = null
                pendingRestore = doc
            } else {
                finish(
                    failure ?: IllegalStateException(context.getString(R.string.backup_could_not_read)),
                )
            }
        }
    }

    Text(stringResource(R.string.backup_title), style = MaterialTheme.typography.titleMedium)
    Text(
        stringResource(R.string.backup_intro),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    val nowMillis = System.currentTimeMillis()
    val needsBackup = backupNeedsNudge(lastBackupMillis, nowMillis)
    val nudgeText = backupNudgeText(context, lastBackupMillis, nowMillis)
    if (needsBackup) {
        Card(
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
            ),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                nudgeText,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        }
    } else {
        Text(
            nudgeText,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    Button(
        onClick = {
            scope.launch { exportBackup.launch("takalif-backup-${stamp()}.json") }
        },
        enabled = !busy,
        modifier = Modifier.fillMaxWidth(),
    ) { Text(stringResource(R.string.backup_export_json)) }
    Text(
        stringResource(R.string.backup_export_json_help),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    OutlinedButton(
        onClick = { pickBackup.launch(arrayOf("*/*")) },
        enabled = !busy,
        modifier = Modifier.fillMaxWidth(),
    ) { Text(stringResource(R.string.backup_restore)) }
    Text(
        stringResource(R.string.backup_restore_help),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    Text(
        stringResource(R.string.backup_other_formats),
        style = MaterialTheme.typography.titleSmall,
        modifier = Modifier.padding(top = 4.dp),
    )
    Text(
        stringResource(R.string.backup_other_formats_help),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    OutlinedButton(
        onClick = {
            scope.launch { exportCsv.launch("takalif-ledger-${stamp()}.csv") }
        },
        enabled = !busy,
        modifier = Modifier.fillMaxWidth(),
    ) { Text(stringResource(R.string.backup_export_csv)) }

    OutlinedButton(
        onClick = {
            scope.launch { exportVtodo.launch("takalif-schedules-${stamp()}.ics") }
        },
        enabled = !busy,
        modifier = Modifier.fillMaxWidth(),
    ) { Text(stringResource(R.string.backup_export_vtodo)) }

    if (busy) {
        Spacer(Modifier.height(4.dp))
        LinearProgressIndicator(Modifier.fillMaxWidth())
    }
    message?.let { text ->
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
    }
    error?.let { text ->
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
    }

    Spacer(Modifier.height(8.dp))

    pendingRestore?.let { doc ->
        AlertDialog(
            onDismissRequest = { pendingRestore = null },
            title = { Text(stringResource(R.string.backup_restore_confirm_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.backup_restore_confirm_body,
                        doc.exportedAt.take(10),
                        doc.rules.size,
                        doc.occurrences.size,
                        doc.skipPeriods.size,
                    ),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingRestore = null
                    scope.launch {
                        start()
                        var note: String? = null
                        val failure = runCatching {
                            val counts = repo.restoreBackup(doc)
                            onMutated()
                            note = context.getString(
                                R.string.backup_restored,
                                counts.rules,
                                counts.occurrences,
                            )
                        }.exceptionOrNull()
                        finish(failure, note)
                    }
                }) { Text(stringResource(R.string.action_restore)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingRestore = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            },
        )
    }
}

/** Localized backup nudge using the same 30-day staleness rule as [backupNeedsNudge]. */
internal fun backupNudgeText(context: Context, lastBackupMillis: Long?, nowMillis: Long): String {
    if (lastBackupMillis == null) return context.getString(R.string.backup_nudge_none)
    val days = ((nowMillis - lastBackupMillis).coerceAtLeast(0L)) / (24 * 60 * 60 * 1000L)
    return when {
        days == 0L -> context.getString(R.string.backup_nudge_today)
        days == 1L -> context.getString(R.string.backup_nudge_yesterday)
        days < 30L -> context.getString(R.string.backup_nudge_days, days)
        else -> context.getString(R.string.backup_nudge_stale, days)
    }
}

private const val BACKUP_PREFS = "takalif-backup"
private const val KEY_LAST_BACKUP = "last-backup-ms"

internal fun loadLastBackupMillis(context: Context): Long? =
    context.getSharedPreferences(BACKUP_PREFS, Context.MODE_PRIVATE)
        .getLong(KEY_LAST_BACKUP, 0L)
        .takeIf { it > 0L }

internal fun recordLastBackup(context: Context, nowMillis: Long) {
    context.getSharedPreferences(BACKUP_PREFS, Context.MODE_PRIVATE)
        .edit()
        .putLong(KEY_LAST_BACKUP, nowMillis)
        .apply()
}

private fun writeTextFile(context: Context, uri: Uri, text: String) {
    val stream = context.contentResolver.openOutputStream(uri, "wt")
        ?: error(context.getString(R.string.backup_could_not_open))
    stream.use { it.write(text.toByteArray(Charsets.UTF_8)) }
}

private fun readTextFile(context: Context, uri: Uri): String {
    val stream = context.contentResolver.openInputStream(uri)
        ?: error(context.getString(R.string.backup_could_not_open))
    return stream.use { input ->
        val buffer = java.io.ByteArrayOutputStream()
        val chunk = ByteArray(64 * 1024)
        while (true) {
            val read = input.read(chunk)
            if (read < 0) break
            if (buffer.size() + read > MAX_BACKUP_BYTES) {
                error(context.getString(R.string.backup_too_large))
            }
            buffer.write(chunk, 0, read)
        }
        String(buffer.toByteArray(), Charsets.UTF_8)
    }
}
