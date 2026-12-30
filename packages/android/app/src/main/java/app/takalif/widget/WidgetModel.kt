package app.takalif.widget

import app.takalif.core.Occurrence
import app.takalif.core.OccurrenceStatus
import app.takalif.core.Rule

/** One line in the home-screen widget. */
data class WidgetRow(
    val occurrenceId: String,
    val title: String,
    val dueTime: String?,
    val status: OccurrenceStatus,
)

data class WidgetTodayModel(
    val rows: List<WidgetRow>,
    val overflow: Int,
    val done: Int,
    val total: Int,
)

/**
 * Pure projection from today's ledger rows to widget rows. Pending items come
 * first so the next thing to do is always visible; completed items stay as a
 * quiet record of progress. Keeps the widget deterministic and testable
 * without Android.
 */
fun buildTodayWidgetModel(
    occurrences: List<Occurrence>,
    rules: Map<String, Rule>,
    maxRows: Int = 4,
): WidgetTodayModel {
    val ordered = occurrences.sortedWith(
        compareBy<Occurrence>(
            { if (it.status == OccurrenceStatus.PENDING) 0 else 1 },
            { it.dueTime ?: "99:99" },
            { rules[it.ruleId]?.title?.lowercase() ?: "" },
        ),
    )
    val rows = ordered.take(maxRows).map { occ ->
        WidgetRow(
            occurrenceId = occ.id,
            title = rules[occ.ruleId]?.title ?: "(archived)",
            dueTime = occ.dueTime,
            status = occ.status,
        )
    }
    return WidgetTodayModel(
        rows = rows,
        overflow = (ordered.size - rows.size).coerceAtLeast(0),
        done = occurrences.count { it.status == OccurrenceStatus.DONE },
        total = occurrences.size,
    )
}
