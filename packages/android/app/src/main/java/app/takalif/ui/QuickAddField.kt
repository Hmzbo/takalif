package app.takalif.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.takalif.R
import app.takalif.core.CalendarKind
import app.takalif.core.buildRRule
import app.takalif.core.parseQuickAdd
import app.takalif.core.validateRRule
import app.takalif.data.CreateRuleInput
import app.takalif.data.TakalifRepository
import kotlinx.coroutines.launch

/**
 * One-line natural-language quick add: "Gym Mon Wed Fri", "Rent on the 1st of
 * every month", "الرياضة كل يوم". The phrase is parsed in pure core code into a
 * title plus [app.takalif.core.ScheduleSpec], then saved through the normal
 * repository path (never bypassing validation or the created-date floor).
 */
@Composable
fun QuickAddField(
    repo: TakalifRepository,
    today: String,
    defaultCalendar: CalendarKind,
    onCreated: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var text by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun submit() {
        if (busy || text.isBlank() || today.isBlank()) return
        val parsed = parseQuickAdd(text)
        if (parsed == null) {
            error = context.getString(R.string.quick_add_unrecognised)
            return
        }
        val rrule = buildRRule(parsed.spec)
        if (!validateRRule(rrule, today)) {
            error = context.getString(R.string.quick_add_unrecognised)
            return
        }
        busy = true
        error = null
        scope.launch {
            try {
                repo.createRule(
                    CreateRuleInput(
                        title = parsed.title,
                        rrule = rrule,
                        dtstartDate = today,
                        calendar = defaultCalendar,
                        createdDate = today,
                    ),
                )
                text = ""
                onCreated()
            } catch (e: Exception) {
                error = e.message ?: context.getString(R.string.quick_add_unrecognised)
            } finally {
                busy = false
            }
        }
    }

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = text,
                onValueChange = {
                    text = it
                    error = null
                },
                label = { Text(stringResource(R.string.quick_add_label)) },
                placeholder = { Text(stringResource(R.string.quick_add_placeholder)) },
                singleLine = true,
                modifier = Modifier.weight(1f).testTag("quick-add-input"),
            )
            Button(
                onClick = { submit() },
                enabled = !busy && text.isNotBlank() && today.isNotBlank(),
                modifier = Modifier.testTag("quick-add-submit"),
            ) {
                Text(stringResource(R.string.quick_add_button))
            }
        }
        error?.let { message ->
            Text(
                message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}
