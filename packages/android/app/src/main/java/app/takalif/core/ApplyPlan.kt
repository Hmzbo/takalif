package app.takalif.core

private fun planKey(ruleId: String, scheduledDate: LocalDate): String = "$ruleId|$scheduledDate"

/**
 * Apply a plan to an in-memory occurrence list. Ported from the TypeScript
 * core frozen at tag `v0.1.0`.
 *
 * Pure: returns a new list and never mutates its input. The database layer
 * applies the same plan against SQL; tests use this to simulate persistence,
 * which is what makes the idempotency invariant testable for real.
 */
fun applyPlan(
    plan: GeneratorPlan,
    occurrences: List<Occurrence>,
    newId: () -> String,
): List<Occurrence> {
    val byKey = LinkedHashMap<String, Occurrence>()
    val keyById = HashMap<String, String>()
    for (occ in occurrences) {
        val k = planKey(occ.ruleId, occ.scheduledDate)
        byKey[k] = occ.copy()
        keyById[occ.id] = k
    }

    // Deletes first, so that a toDelete followed by a toInsert of the same
    // key resolves in favour of the insert.
    for (del in plan.toDelete) byKey.remove(planKey(del.ruleId, del.scheduledDate))

    for (planned in plan.toInsert) {
        val k = planKey(planned.ruleId, planned.scheduledDate)
        if (byKey.containsKey(k)) continue
        val created = Occurrence(
            id = newId(),
            ruleId = planned.ruleId,
            ruleVersion = planned.ruleVersion,
            scheduledDate = planned.scheduledDate,
            dueTime = planned.dueTime,
            status = planned.status,
            completedAt = null,
            note = null,
        )
        byKey[k] = created
        keyById[created.id] = k
    }

    val updates: List<Pair<String, OccurrenceStatus>> = plan.toUpdate.map { it.id to it.status } +
        plan.sweep.map { it.id to it.status }
    val noteById: Map<String, Pair<String?, Boolean>> =
        (plan.toUpdate.map { it.id to (it.note to it.notePresent) } +
            plan.sweep.map { it.id to (it.note to it.notePresent) }).toMap()

    for ((id, status) in updates) {
        val k = keyById[id] ?: continue
        val occ = byKey[k] ?: continue
        // Terminal states are frozen: nothing downstream may rewrite history.
        if (occ.status != OccurrenceStatus.PENDING) continue
        val noteUpdate = noteById[id]
        byKey[k] = occ.copy(
            status = status,
            note = if (noteUpdate != null && noteUpdate.second) noteUpdate.first else occ.note,
        )
    }

    return byKey.values.sortedWith(
        compareBy<Occurrence> { it.scheduledDate }.thenBy { it.ruleId },
    )
}

/** Mark an occurrence completed. Throws on anything already terminal. */
fun completeOccurrence(occ: Occurrence, completedAt: String): Occurrence {
    if (occ.status != OccurrenceStatus.PENDING) {
        throw IllegalStateException("Occurrence ${occ.id} is ${occ.status} and cannot be completed")
    }
    return occ.copy(status = OccurrenceStatus.DONE, completedAt = completedAt)
}

fun occurrencesFor(occurrences: List<Occurrence>, ruleId: String): List<Occurrence> =
    occurrences.filter { it.ruleId == ruleId }.sortedBy { it.scheduledDate }

fun datesOf(occurrences: List<Occurrence>): List<LocalDate> =
    occurrences.map { it.scheduledDate }.sorted()
