package app.takalif.data

import androidx.room.withTransaction
import app.takalif.core.AdherenceSummary
import app.takalif.core.BackupDocument
import app.takalif.core.BackupInput
import app.takalif.core.CalendarKind
import app.takalif.core.DEFAULT_SETTINGS
import app.takalif.core.FailedRule
import app.takalif.core.RecoveryPrompt
import app.takalif.core.Streak
import app.takalif.core.Dates
import app.takalif.core.GeneratorInput
import app.takalif.core.GeneratorPlan
import app.takalif.core.MAX_WINDOW_DAYS
import app.takalif.core.Occurrence
import app.takalif.core.OccurrenceStatus
import app.takalif.core.PeriodReport
import app.takalif.core.RestoreCounts
import app.takalif.core.Rule
import app.takalif.core.RuleException
import app.takalif.core.RuleSummaryRef
import app.takalif.core.RuleVersion
import app.takalif.core.Settings
import app.takalif.core.SkipPeriod
import app.takalif.core.Timezones
import app.takalif.core.YearReview
import app.takalif.core.buildBackup
import app.takalif.core.buildReport
import app.takalif.core.buildYearReview
import app.takalif.core.computeStreak
import app.takalif.core.expandRRule
import app.takalif.core.generatePlan
import app.takalif.core.safeWindowDays
import app.takalif.core.summarise
import app.takalif.core.validateRRule
import java.time.Instant
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The on-device repository. Combines the persisted-state logic of the former
 * server's repository with its per-request materialisation and input
 * validation, since there is no network boundary anymore.
 *
 * One device, one SQLite file: there is no network, no auth, no pairing. All
 * SQL stays in the DAOs; this class owns transactions, domain mapping and the
 * invariants:
 *  - terminal occurrences are frozen (SQL `status = 'pending'` guards)
 *  - nothing exists before `rules.createdDate`
 *  - schedule edits open a new version, never rewrite old ones
 *  - a day closes at D+1 at `settings.dayRollover` in the stored timezone
 */

const val MAX_TEXT = 500

data class CreateRuleInput(
    val title: String,
    val description: String? = null,
    val rrule: String,
    val dtstartDate: String,
    val dueTime: String? = null,
    val reminderTime: String? = null,
    val calendar: CalendarKind? = null,
    val createdDate: String,
    val trackStreak: Boolean = false,
    val category: String? = null,
)

/**
 * Full-form edit payload (the device edit screen always holds every field),
 * which removes TS's undefined-vs-null partial-patch distinction.
 */
data class UpdateRuleInput(
    val title: String,
    val description: String?,
    val rrule: String,
    val dtstartDate: String,
    val dueTime: String?,
    val reminderTime: String?,
    val calendar: CalendarKind,
    val trackStreak: Boolean,
    val category: String?,
    /** Local civil date the new schedule takes effect. */
    val effectiveFrom: String,
)

data class EditPreview(
    val added: List<String>,
    val withdrawn: List<Occurrence>,
    val neutralised: List<Occurrence>,
    val changed: Boolean,
)

sealed interface StatusChangeResult {
    data class Ok(val occurrence: Occurrence) : StatusChangeResult
    data object NotFound : StatusChangeResult
    data object Elapsed : StatusChangeResult
}

sealed interface ExcuseResult {
    data class Ok(val occurrence: Occurrence) : ExcuseResult
    data object NotFound : ExcuseResult
    data object AlreadyDone : ExcuseResult
}

data class DueReminder(
    val occurrenceId: String,
    val ruleId: String,
    val ruleTitle: String,
    val scheduledDate: String,
    val dueTime: String?,
    val reminderTime: String,
)

/** Everything the Today screen needs for one day, after materialising. */
data class DaySnapshot(
    val date: String,
    val today: String,
    val occurrences: List<Occurrence>,
    val rules: Map<String, Rule>,
    val recoveryPrompt: RecoveryPrompt?,
    val failedRules: List<FailedRule>,
)

/** Per-rule detail data for a date range: summary, optional streak and rows. */
data class RuleReport(
    val rule: Rule,
    val from: String,
    val to: String,
    val occurrences: List<Occurrence>,
    val summary: AdherenceSummary,
    val streak: Streak?,
)

/**
 * Has this occurrence's day already closed?
 * The occurrence for date D stays open until D+1 at the rollover time in the
 * user's own timezone.
 */
fun isOccurrenceElapsed(scheduledDate: String, settings: Settings, now: Instant): Boolean {
    val closesAt = Timezones.zonedTimeToUtc(
        Dates.addDays(scheduledDate, 1),
        settings.dayRollover,
        settings.timezone,
    )
    return !now.isBefore(closesAt)
}

class TakalifRepository(
    private val db: TakalifDatabase,
    private val clock: () -> Instant = { Instant.now() },
    private val idGenerator: () -> String = { UUID.randomUUID().toString() },
) {
    private val settingsDao = db.settingsDao()
    private val ruleDao = db.ruleDao()
    private val versionDao = db.ruleVersionDao()
    private val occurrenceDao = db.occurrenceDao()
    private val skipPeriodDao = db.skipPeriodDao()
    private val exceptionDao = db.exceptionDao()

    // Memoised materialisation. Single writer: only repository mutations can
    // invalidate the plan, plus the calendar day / rollover boundary changing
    // as time passes. Concurrent reads share one generator pass.
    private data class MaterializeKey(
        val today: String,
        val rolloverDay: String,
        val timezone: String,
        val dayRollover: String,
        val lookbackDays: Int,
        val lookaheadDays: Int,
        val dataVersion: Long,
    )

    private val materializeMutex = Mutex()
    private val dataVersion = AtomicLong(0)
    @Volatile private var cachedPlan: GeneratorPlan? = null
    @Volatile private var cachedKey: MaterializeKey? = null

    private fun invalidateMaterialized() {
        dataVersion.incrementAndGet()
    }

    // ---------------------------------------------------------------------
    // Reads
    // ---------------------------------------------------------------------

    suspend fun settings(): Settings =
        settingsDao.get()?.toDomain() ?: DEFAULT_SETTINGS

    /**
     * First-launch timezone detection: when no settings row exists yet, store
     * the device's IANA zone as the default (decision 2026-12-07: auto-detect
     * on launch) and return it. Subsequent launches leave the stored value
     * alone so a manual choice survives.
     */
    suspend fun ensureFirstLaunchSettings(defaultTimeZone: String): Settings {
        settingsDao.get()?.let { return it.toDomain() }
        val zone = runCatching { java.time.ZoneId.of(defaultTimeZone).id }
            .getOrDefault(DEFAULT_SETTINGS.timezone)
        val defaults = DEFAULT_SETTINGS.copy(timezone = zone)
        settingsDao.upsert(defaults.toEntity())
        invalidateMaterialized()
        return defaults
    }

    suspend fun today(): String = safeToday(settings(), clock())

    suspend fun rules(includeArchived: Boolean = false): List<Rule> =
        if (includeArchived) ruleDao.allIncludingArchived().map { it.toDomain() }
        else ruleDao.active().map { it.toDomain() }

    suspend fun rule(id: String): Rule? = ruleDao.byId(id)?.toDomain()

    suspend fun versions(): List<RuleVersion> = versionDao.all().map { it.toDomain() }

    suspend fun occurrences(from: String, to: String): List<Occurrence> {
        materialize()
        return occurrenceDao.between(from, to).map { it.toDomain() }
    }

    suspend fun allOccurrences(): List<Occurrence> = occurrenceDao.all().map { it.toDomain() }

    suspend fun occurrence(id: String): Occurrence? = occurrenceDao.byId(id)?.toDomain()

    /** The day view's rows: `date` or today when omitted, after materialising. */
    suspend fun occurrencesOn(date: String? = null): List<Occurrence> {
        materialize()
        val target = date ?: today()
        return occurrenceDao.onDate(target).map { it.toDomain() }
    }

    /**
     * The Today screen's snapshot: materialises first, then returns the
     * requested day (or today), its occurrences, the rule metadata the UI
     * needs for titles, and any recovery prompt / failed rules from the plan.
     */
    suspend fun day(date: String? = null): DaySnapshot {
        val plan = materialize()
        val target = date ?: plan.today
        require(Dates.isValidDate(target)) { "date must be YYYY-MM-DD" }
        val rules = ruleDao.allIncludingArchived().associate { it.id to it.toDomain() }
        return DaySnapshot(
            date = target,
            today = plan.today,
            occurrences = occurrenceDao.onDate(target).map { it.toDomain() },
            rules = rules,
            recoveryPrompt = plan.recoveryPrompt,
            failedRules = plan.failedRules,
        )
    }

    suspend fun skipPeriods(): List<SkipPeriod> = skipPeriodDao.all().map { it.toDomain() }

    suspend fun exceptions(): List<RuleException> = exceptionDao.all().map { it.toDomain() }

    // ---------------------------------------------------------------------
    // Backup / restore
    // ---------------------------------------------------------------------

    /** Everything the user owns, ready to serialise with `backupToJson`. */
    suspend fun exportBackup(now: Instant = clock()): BackupDocument = buildBackup(
        BackupInput(
            settings = settings(),
            rules = rules(includeArchived = true),
            ruleVersions = versions(),
            occurrences = allOccurrences(),
            skipPeriods = skipPeriods(),
            exceptions = exceptions(),
        ),
        now = now,
    )

    /**
     * Replace the entire dataset with a validated backup, atomically.
     * Validation runs in `parseBackupDocument` before this call, and the
     * delete + insert runs in one transaction, so a failure leaves the
     * previous dataset intact. Restore is an explicit user action, which is
     * why it may write terminal rows the generator never would. Reminder
     * bookkeeping is reset: it records that *this* device already showed a
     * notification, not ledger state.
     */
    suspend fun restoreBackup(doc: BackupDocument): RestoreCounts {
        val ts = clock().toString()
        val restoredSettings = doc.settings.copy(
            lookbackDays = safeWindowDays(doc.settings.lookbackDays, DEFAULT_SETTINGS.lookbackDays),
            lookaheadDays = safeWindowDays(doc.settings.lookaheadDays, DEFAULT_SETTINGS.lookaheadDays),
        )
        val counts = db.withTransaction {
            occurrenceDao.deleteAll()
            exceptionDao.deleteAll()
            versionDao.deleteAll()
            skipPeriodDao.deleteAll()
            ruleDao.deleteAll()

            for (r in doc.rules) ruleDao.insert(r.toEntity())
            for (v in doc.ruleVersions) versionDao.insert(v.toEntity())
            for (o in doc.occurrences) {
                occurrenceDao.insert(
                    OccurrenceEntity(
                        id = o.id,
                        ruleId = o.ruleId,
                        ruleVersion = o.ruleVersion,
                        scheduledDate = o.scheduledDate,
                        dueTime = o.dueTime,
                        status = o.status.toString(),
                        completedAt = o.completedAt,
                        note = o.note,
                        remindedAt = null,
                        createdAt = o.createdAt ?: ts,
                        updatedAt = o.updatedAt ?: ts,
                    ),
                )
            }
            for (s in doc.skipPeriods) {
                skipPeriodDao.insert(
                    SkipPeriodEntity(
                        id = s.id,
                        startDate = s.startDate,
                        endDate = s.endDate,
                        reason = s.reason,
                        createdAt = s.createdAt ?: ts,
                    ),
                )
            }
            for (e in doc.exceptions) {
                exceptionDao.insert(
                    ExceptionEntity(
                        id = e.id ?: idGenerator(),
                        ruleId = e.ruleId,
                        date = e.date,
                    ),
                )
            }
            settingsDao.upsert(restoredSettings.toEntity())
            RestoreCounts(
                rules = doc.rules.size,
                ruleVersions = doc.ruleVersions.size,
                occurrences = doc.occurrences.size,
                skipPeriods = doc.skipPeriods.size,
                exceptions = doc.exceptions.size,
            )
        }
        invalidateMaterialized()
        materialize()
        return counts
    }

    // ---------------------------------------------------------------------
    // The generator, applied to Room
    // ---------------------------------------------------------------------

    /**
     * Run the generator and persist its plan in a single transaction. The
     * plan is computed from committed state and applied atomically, so a
     * reader never observes a half-materialised window.
     */
    suspend fun materialize(): GeneratorPlan = materializeMutex.withLock {
        val now = clock()
        val settings = settings()
        val lookback = safeWindowDays(settings.lookbackDays, DEFAULT_SETTINGS.lookbackDays)
        val lookahead = safeWindowDays(settings.lookaheadDays, DEFAULT_SETTINGS.lookaheadDays)
        val key = MaterializeKey(
            today = safeToday(settings, now),
            rolloverDay = safeRolloverDay(settings, now),
            timezone = settings.timezone,
            dayRollover = settings.dayRollover,
            lookbackDays = lookback,
            lookaheadDays = lookahead,
            dataVersion = dataVersion.get(),
        )
        cachedPlan?.let { plan ->
            if (cachedKey == key) return@withLock plan
        }

        val plan = db.withTransaction {
            val rules = ruleDao.active().map { it.toDomain() }
            val versions = versionDao.all().map { it.toDomain() }
            val skipPeriods = skipPeriodDao.all().map { it.toDomain() }
            val exceptions = exceptionDao.all().map { it.toDomain() }

            // A superset of the window, so reconciliation can see rows just outside it.
            val pad = 1
            val today = key.today
            val from = Dates.addDays(Dates.addDays(today, -lookback), -pad)
            val to = Dates.addDays(Dates.addDays(today, lookahead), pad)
            val existing = occurrenceDao.between(from, to).map { it.toDomain() }

            val generated = generatePlan(
                GeneratorInput(
                    settings = settings,
                    rules = rules,
                    versions = versions,
                    skipPeriods = skipPeriods,
                    exceptions = exceptions,
                    occurrences = existing,
                    now = now,
                ),
            )

            val ts = now.toString()
            for (o in generated.toInsert) {
                occurrenceDao.insertIgnore(
                    OccurrenceEntity(
                        id = idGenerator(),
                        ruleId = o.ruleId,
                        ruleVersion = o.ruleVersion,
                        scheduledDate = o.scheduledDate,
                        dueTime = o.dueTime,
                        status = o.status.toString(),
                        completedAt = null,
                        note = null,
                        remindedAt = null,
                        createdAt = ts,
                        updatedAt = ts,
                    ),
                )
            }
            for (u in generated.toUpdate) {
                occurrenceDao.updatePending(
                    u.id,
                    u.status.toString(),
                    if (u.notePresent) u.note else null,
                    ts,
                )
            }
            for (s in generated.sweep) {
                occurrenceDao.updatePending(s.id, s.status.toString(), null, ts)
            }
            for (d in generated.toDelete) {
                occurrenceDao.deletePending(d.id)
            }
            generated
        }
        cachedKey = key
        val clean = plan.copy(
            toInsert = emptyList(),
            toUpdate = emptyList(),
            toDelete = emptyList(),
            sweep = emptyList(),
            recovered = emptyList(),
            recoveryPrompt = null,
        )
        cachedPlan = clean
        val changed = plan.toInsert.isNotEmpty() || plan.toUpdate.isNotEmpty() ||
            plan.toDelete.isNotEmpty() || plan.sweep.isNotEmpty() || plan.recovered.isNotEmpty()
        if (changed) plan else clean
    }

    // ---------------------------------------------------------------------
    // Settings
    // ---------------------------------------------------------------------

    /**
     * Persist settings after sanitising + validating them. Window bounds are
     * clamped (safeWindowDays); bad timezone / rollover / calendar values are
     * rejected loudly because this is the UI's own input, not untrusted data.
     */
    suspend fun updateSettings(next: Settings): Settings {
        validateSettings(next)
        val sanitised = next.copy(
            lookbackDays = safeWindowDays(next.lookbackDays, DEFAULT_SETTINGS.lookbackDays),
            lookaheadDays = safeWindowDays(next.lookaheadDays, DEFAULT_SETTINGS.lookaheadDays),
        )
        settingsDao.upsert(sanitised.toEntity())
        invalidateMaterialized()
        return settings()
    }

    private fun validateSettings(s: Settings) {
        runCatching { java.time.ZoneId.of(s.timezone) }.getOrElse {
            throw IllegalArgumentException("Unknown IANA timezone: ${s.timezone}")
        }
        require(Timezones.isValidTime(s.dayRollover)) { "dayRollover must be HH:MM" }
    }

    // ---------------------------------------------------------------------
    // Rules
    // ---------------------------------------------------------------------

    suspend fun createRule(input: CreateRuleInput): Rule {
        val title = requireTitle(input.title)
        val description = validateOptionalText(input.description, "description")
        val category = validateOptionalText(input.category, "category")
        require(Dates.isValidDate(input.dtstartDate)) { "dtstartDate must be YYYY-MM-DD" }
        require(Dates.isValidDate(input.createdDate)) { "createdDate must be YYYY-MM-DD" }
        require(validateRRule(input.rrule, input.dtstartDate)) { "Invalid or unsupported RRULE: ${input.rrule}" }
        validateOptionalTime(input.dueTime, "dueTime")
        validateOptionalTime(input.reminderTime, "reminderTime")
        val calendar = input.calendar ?: settings().defaultCalendar

        val id = idGenerator()
        val ts = clock().toString()
        db.withTransaction {
            ruleDao.insert(
                RuleEntity(
                    id = id,
                    title = title,
                    description = description,
                    rrule = input.rrule.trim(),
                    dtstartDate = input.dtstartDate,
                    dueTime = input.dueTime,
                    calendar = calendar.tag,
                    reminderTime = input.reminderTime,
                    createdDate = input.createdDate,
                    trackStreak = input.trackStreak,
                    category = category,
                    active = true,
                    paused = false,
                    pausedFrom = null,
                    createdAt = ts,
                    updatedAt = ts,
                ),
            )
            versionDao.insert(
                RuleVersionEntity(
                    id = idGenerator(),
                    ruleId = id,
                    version = 1,
                    rrule = input.rrule.trim(),
                    dtstartDate = input.dtstartDate,
                    effectiveFrom = input.createdDate,
                    createdAt = ts,
                ),
            )
        }
        invalidateMaterialized()
        materialize()
        return ruleDao.byId(id)!!.toDomain()
    }

    /**
     * Dry run for a schedule change. Reports the three outcomes separately:
     * - `added`       dates the new schedule introduces, not yet in the ledger
     * - `withdrawn`   existing unlogged occurrences the new schedule drops
     * - `neutralised` existing unlogged occurrences moved to `skipped`
     */
    suspend fun previewRuleEdit(
        ruleId: String,
        rrule: String,
        dtstartDate: String,
        calendar: CalendarKind,
        effectiveFrom: String,
    ): EditPreview {
        val empty = EditPreview(emptyList(), emptyList(), emptyList(), false)
        val settings = settings()
        val current = ruleDao.byId(ruleId)?.toDomain() ?: return empty
        if (rrule == current.rrule && dtstartDate == current.dtstartDate && calendar == current.calendar) {
            return empty
        }
        require(Dates.isValidDate(effectiveFrom)) { "effectiveFrom must be YYYY-MM-DD" }
        require(Dates.isValidDate(dtstartDate)) { "dtstartDate must be YYYY-MM-DD" }
        require(validateRRule(rrule, dtstartDate)) { "Invalid or unsupported RRULE: $rrule" }

        val now = clock()
        val today = safeToday(settings, now)
        val from = Dates.addDays(Dates.addDays(today, -safeWindowDays(settings.lookbackDays, DEFAULT_SETTINGS.lookbackDays)), -1)
        val to = Dates.addDays(Dates.addDays(today, safeWindowDays(settings.lookaheadDays, DEFAULT_SETTINGS.lookaheadDays)), 1)

        val versions = versionDao.all().map { it.toDomain() }
        val nextVersion = (versions.filter { it.ruleId == ruleId }.maxOfOrNull { it.version } ?: 0) + 1
        val existing = occurrenceDao.between(from, to).map { it.toDomain() }

        val probe = generatePlan(
            GeneratorInput(
                settings = settings,
                rules = listOf(current.copy(rrule = rrule, dtstartDate = dtstartDate, calendar = calendar)),
                versions = versions + RuleVersion(
                    id = "preview",
                    ruleId = ruleId,
                    version = nextVersion,
                    rrule = rrule,
                    dtstartDate = dtstartDate,
                    effectiveFrom = effectiveFrom,
                    createdAt = now.toString(),
                ),
                skipPeriods = skipPeriodDao.all().map { it.toDomain() },
                exceptions = exceptionDao.all().map { it.toDomain() },
                occurrences = existing,
                now = now,
            ),
        )

        val added = probe.toInsert.filter { it.ruleId == ruleId }.map { it.scheduledDate }.sorted()
        val byId = existing.associateBy { it.id }
        val withdrawn = probe.toDelete.mapNotNull { d -> byId[d.id]?.takeIf { it.status == OccurrenceStatus.PENDING } }
        val neutralised = probe.toUpdate.mapNotNull { u -> byId[u.id]?.takeIf { it.status == OccurrenceStatus.PENDING } }

        return EditPreview(
            added = added,
            withdrawn = withdrawn,
            neutralised = neutralised,
            changed = added.isNotEmpty() || withdrawn.isNotEmpty() || neutralised.isNotEmpty(),
        )
    }

    suspend fun updateRule(ruleId: String, input: UpdateRuleInput): Rule? {
        val current = ruleDao.byId(ruleId)?.toDomain() ?: return null
        val title = requireTitle(input.title)
        val description = validateOptionalText(input.description, "description")
        val category = validateOptionalText(input.category, "category")
        require(Dates.isValidDate(input.dtstartDate)) { "dtstartDate must be YYYY-MM-DD" }
        require(Dates.isValidDate(input.effectiveFrom)) { "effectiveFrom must be YYYY-MM-DD" }
        require(validateRRule(input.rrule, input.dtstartDate)) { "Invalid or unsupported RRULE: ${input.rrule}" }
        validateOptionalTime(input.dueTime, "dueTime")
        validateOptionalTime(input.reminderTime, "reminderTime")

        val ts = clock().toString()
        val scheduleChanged =
            input.rrule != current.rrule ||
                input.dtstartDate != current.dtstartDate ||
                input.calendar != current.calendar

        db.withTransaction {
            val next = current.copy(
                title = title,
                description = description,
                rrule = input.rrule.trim(),
                dtstartDate = input.dtstartDate,
                dueTime = input.dueTime,
                calendar = input.calendar,
                reminderTime = input.reminderTime,
                trackStreak = input.trackStreak,
                category = category,
                updatedAt = ts,
            )
            ruleDao.update(next.toEntity())
            if (scheduleChanged) {
                val nextVersion = versionDao.maxVersion(ruleId) + 1
                versionDao.insert(
                    RuleVersionEntity(
                        id = idGenerator(),
                        ruleId = ruleId,
                        version = nextVersion,
                        rrule = next.rrule,
                        dtstartDate = next.dtstartDate,
                        effectiveFrom = input.effectiveFrom,
                        createdAt = ts,
                    ),
                )
            }
        }
        invalidateMaterialized()
        materialize()
        return ruleDao.byId(ruleId)!!.toDomain()
    }

    /**
     * Soft delete. History stays queryable. Future pending rows are withdrawn
     * in the same transaction; past rows are real history and left alone.
     */
    suspend fun archiveRule(ruleId: String): Boolean {
        val existing = ruleDao.byId(ruleId) ?: return false
        val today = safeToday(settings(), clock())
        val ts = clock().toString()
        db.withTransaction {
            ruleDao.archive(existing.id, ts)
            occurrenceDao.deleteFuturePending(existing.id, today)
        }
        invalidateMaterialized()
        materialize()
        return true
    }

    /**
     * Pause stops future materialisation without archiving anything; resume
     * lets the generator fill the window again. Future pending rows are
     * withdrawn on pause, past and today's rows stay as they are. On resume the
     * days spent paused are recorded as per-rule exceptions so the materialiser
     * never backfills them as missed.
     */
    suspend fun setRulePaused(ruleId: String, paused: Boolean): Boolean {
        val existing = ruleDao.byId(ruleId) ?: return false
        if (!existing.active) return false
        val today = safeToday(settings(), clock())
        val ts = clock().toString()
        val pausedFrom = if (paused) existing.pausedFrom ?: today else existing.pausedFrom
        db.withTransaction {
            if (!paused && existing.pausedFrom != null) {
                val gapStart = Dates.addDays(existing.pausedFrom, 1)
                val gapEnd = Dates.addDays(today, -1)
                if (gapStart <= gapEnd) {
                    insertGapExceptions(existing, gapStart, gapEnd)
                }
            }
            ruleDao.setPaused(
                existing.id,
                paused,
                if (paused) pausedFrom else null,
                ts,
            )
            if (paused) occurrenceDao.deleteFuturePending(existing.id, today)
        }
        invalidateMaterialized()
        materialize()
        return true
    }

    /** Record the dates a rule would have expected in a pause/archive gap. */
    private suspend fun insertGapExceptions(ruleEntity: RuleEntity, from: String, to: String) {
        for (date in gapDates(ruleEntity, from, to)) {
            exceptionDao.insertIgnore(
                ExceptionEntity(
                    id = idGenerator(),
                    ruleId = ruleEntity.id,
                    date = date,
                ),
            )
        }
    }

    /** Dates the rule's version history expected inside a gap. */
    private suspend fun gapDates(
        ruleEntity: RuleEntity,
        from: String,
        to: String,
    ): List<String> {
        val versions = versionDao.all()
            .filter { it.ruleId == ruleEntity.id }
            .sortedBy { it.version }
        if (versions.isEmpty()) return emptyList()
        val out = sortedSetOf<String>()
        for (index in versions.indices) {
            val version = versions[index]
            val next = versions.getOrNull(index + 1)
            val lo = maxOf(from, version.effectiveFrom)
            val hi = minOf(to, if (next != null) Dates.addDays(next.effectiveFrom, -1) else to)
            if (lo > hi) continue
            runCatching {
                expandRRule(
                    version.rrule,
                    version.dtstartDate,
                    lo,
                    hi,
                    CalendarKind.fromTag(ruleEntity.calendar) ?: CalendarKind.GREGORIAN,
                )
            }.getOrDefault(emptyList())
                .filter { it >= ruleEntity.createdDate }
                .forEach { out.add(it) }
        }
        return out.toList()
    }

    /**
     * Bring an archived rule back as an active schedule without rewriting
     * history. Like resuming a pause, the archived span is recorded as
     * exceptions so it is not backfilled as missed.
     */
    suspend fun restoreRule(ruleId: String): Boolean {
        val existing = ruleDao.byId(ruleId) ?: return false
        if (existing.active) return false
        val now = clock()
        val settings = settings()
        val today = safeToday(settings, now)
        val archivedDate = runCatching {
            safeToday(settings, Instant.parse(existing.updatedAt))
        }.getOrNull()
        val ts = now.toString()
        val changed = db.withTransaction {
            if (archivedDate != null) {
                val gapStart = Dates.addDays(archivedDate, 1)
                val gapEnd = Dates.addDays(today, -1)
                if (gapStart <= gapEnd) {
                    insertGapExceptions(existing, gapStart, gapEnd)
                }
            }
            ruleDao.restore(existing.id, ts)
        }
        if (changed == 0) return false
        invalidateMaterialized()
        materialize()
        return true
    }

    /**
     * Duplicate a rule's definition as a fresh schedule starting today: new id,
     * new version 1, no copied ledger history. The first occurrence is
     * materialised immediately within the current window.
     */
    suspend fun duplicateRule(ruleId: String): Rule? {
        val current = ruleDao.byId(ruleId)?.toDomain() ?: return null
        val today = safeToday(settings(), clock())
        val id = idGenerator()
        val ts = clock().toString()
        val title = "Copy of ${current.title}".take(MAX_TEXT)
        db.withTransaction {
            ruleDao.insert(
                RuleEntity(
                    id = id,
                    title = title,
                    description = current.description,
                    rrule = current.rrule,
                    dtstartDate = current.dtstartDate,
                    dueTime = current.dueTime,
                    calendar = current.calendar.tag,
                    reminderTime = current.reminderTime,
                    createdDate = today,
                    trackStreak = current.trackStreak,
                    category = current.category,
                    active = true,
                    paused = false,
                    pausedFrom = null,
                    createdAt = ts,
                    updatedAt = ts,
                ),
            )
            versionDao.insert(
                RuleVersionEntity(
                    id = idGenerator(),
                    ruleId = id,
                    version = 1,
                    rrule = current.rrule,
                    dtstartDate = current.dtstartDate,
                    effectiveFrom = today,
                    createdAt = ts,
                ),
            )
        }
        invalidateMaterialized()
        materialize()
        return ruleDao.byId(id)?.toDomain()
    }

    // ---------------------------------------------------------------------
    // Occurrence lifecycle and notes
    // ---------------------------------------------------------------------

    /**
     * Move an occurrence between statuses while its day is still open.
     * Humans mis-click; once the day closes, rows are frozen.
     */
    suspend fun changeOccurrenceStatus(
        occurrenceId: String,
        status: OccurrenceStatus,
    ): StatusChangeResult {
        require(status != OccurrenceStatus.PENDING) { "status must be done, missed or skipped" }
        val existing = occurrenceDao.byId(occurrenceId)?.toDomain() ?: return StatusChangeResult.NotFound
        val settings = settings()
        val now = clock()
        if (isOccurrenceElapsed(existing.scheduledDate, settings, now)) return StatusChangeResult.Elapsed

        val ts = now.toString()
        val completedAt = if (status == OccurrenceStatus.DONE) ts else null
        db.withTransaction {
            occurrenceDao.setStatus(occurrenceId, status.toString(), completedAt, ts)
        }
        invalidateMaterialized()
        materialize()
        val updated = occurrenceDao.byId(occurrenceId)?.toDomain()
            ?: return StatusChangeResult.NotFound
        return StatusChangeResult.Ok(updated)
    }

    /**
     * The only way out of a terminal state back to `pending`, and only while
     * the day is still open (otherwise the next sweep would mark it missed).
     */
    suspend fun resetOccurrence(occurrenceId: String): StatusChangeResult {
        val existing = occurrenceDao.byId(occurrenceId)?.toDomain() ?: return StatusChangeResult.NotFound
        val settings = settings()
        val now = clock()
        if (isOccurrenceElapsed(existing.scheduledDate, settings, now)) return StatusChangeResult.Elapsed
        val updated = db.withTransaction {
            val changed = occurrenceDao.reset(occurrenceId, now.toString())
            if (changed == 0) null else occurrenceDao.byId(occurrenceId)?.toDomain()
        } ?: return StatusChangeResult.NotFound
        invalidateMaterialized()
        return StatusChangeResult.Ok(updated)
    }

    /**
     * Excuse an occurrence: `skipped`, so it leaves the adherence denominator,
     * whether or not its day has closed. `done` rows are never touched.
     */
    suspend fun excuseOccurrence(occurrenceId: String): ExcuseResult {
        val existing = occurrenceDao.byId(occurrenceId)?.toDomain() ?: return ExcuseResult.NotFound
        if (existing.status == OccurrenceStatus.DONE) return ExcuseResult.AlreadyDone
        val ts = clock().toString()
        db.withTransaction {
            occurrenceDao.excuse(occurrenceId, ts)
        }
        invalidateMaterialized()
        materialize()
        val updated = occurrenceDao.byId(occurrenceId)?.toDomain()
            ?: return ExcuseResult.NotFound
        return ExcuseResult.Ok(updated)
    }

    /**
     * Excuse every unlogged occurrence in a date range, optionally limited to
     * a set of rules. This is the recovery prompt's "we were away" action.
     */
    suspend fun bulkExcuse(from: String, to: String, ruleIds: List<String>? = null): Int {
        require(Dates.isValidDate(from) && Dates.isValidDate(to)) { "from and to must be YYYY-MM-DD" }
        require(to >= from) { "to must not precede from" }
        require(Dates.daysBetween(from, to) <= MAX_WINDOW_DAYS) { "range must not exceed $MAX_WINDOW_DAYS days" }
        val ts = clock().toString()
        val excused = db.withTransaction {
            if (ruleIds.isNullOrEmpty()) {
                occurrenceDao.bulkExcuse(from, to, ts)
            } else {
                occurrenceDao.bulkExcuseForRules(from, to, ruleIds, ts)
            }
        }
        invalidateMaterialized()
        materialize()
        return excused
    }

    /** Set or clear the free-text note. Notes are annotation, never ledger state. */
    suspend fun setOccurrenceNote(occurrenceId: String, note: String?): Occurrence? {
        if (note != null && note.length > MAX_TEXT) {
            throw IllegalArgumentException("note must be at most $MAX_TEXT characters")
        }
        val trimmed = note?.trim()?.takeIf { it.isNotEmpty() }
        val ts = clock().toString()
        val changed = db.withTransaction { occurrenceDao.setNote(occurrenceId, trimmed, ts) }
        if (changed == 0) return null
        invalidateMaterialized()
        return occurrenceDao.byId(occurrenceId)?.toDomain()
    }

    // ---------------------------------------------------------------------
    // Skip periods
    // ---------------------------------------------------------------------

    suspend fun createSkipPeriod(startDate: String, endDate: String, reason: String? = null): SkipPeriod {
        require(Dates.isValidDate(startDate) && Dates.isValidDate(endDate)) { "startDate and endDate must be YYYY-MM-DD" }
        require(endDate >= startDate) { "endDate must not precede startDate" }
        val cleanReason = validateOptionalText(reason, "reason")
        val id = idGenerator()
        val ts = clock().toString()
        db.withTransaction {
            skipPeriodDao.insert(SkipPeriodEntity(id, startDate, endDate, cleanReason, ts))
        }
        invalidateMaterialized()
        materialize()
        return skipPeriodDao.byId(id)!!.toDomain()
    }

    suspend fun deleteSkipPeriod(id: String): Boolean {
        val removed = db.withTransaction { skipPeriodDao.delete(id) > 0 }
        if (!removed) return false
        invalidateMaterialized()
        materialize()
        return true
    }

    // ---------------------------------------------------------------------
    // Reports
    // ---------------------------------------------------------------------

    suspend fun buildPeriodReport(from: String, to: String): PeriodReport {
        require(Dates.isValidDate(from) && Dates.isValidDate(to)) { "from and to must be YYYY-MM-DD" }
        require(to >= from) { "to must not precede from" }
        require(Dates.daysBetween(from, to) <= MAX_WINDOW_DAYS) { "range must not exceed $MAX_WINDOW_DAYS days" }
        materialize()
        val settings = settings()
        val rules = ruleDao.allIncludingArchived().map { it.toDomain() }
        val occurrences = occurrenceDao.between(from, to).map { it.toDomain() }
        return buildReport(
            settings = settings,
            today = safeToday(settings, clock()),
            from = from,
            to = to,
            occurrences = occurrences,
            rules = rules.map { RuleSummaryRef(it.id, it.title, it.trackStreak) },
        )
    }

    /** Optional year-in-review for one civil year, from retained ledger rows. */
    suspend fun yearReview(year: Int): YearReview {
        require(year in 1900..2200) { "year out of range" }
        materialize()
        val settings = settings()
        val today = safeToday(settings, clock())
        val from = "$year-01-01"
        val to = "$year-12-31"
        val rules = ruleDao.allIncludingArchived().map { it.toDomain() }
        val occurrences = occurrenceDao.between(from, to).map { it.toDomain() }
        return buildYearReview(
            settings = settings,
            today = today,
            year = year,
            occurrences = occurrences,
            rules = rules.map { RuleSummaryRef(it.id, it.title, it.trackStreak) },
        )
    }

    /** One task's detail view: its rows in range, adherence summary and opt-in streak. */
    suspend fun buildRuleReport(ruleId: String, from: String, to: String): RuleReport? {
        require(Dates.isValidDate(from) && Dates.isValidDate(to)) { "from and to must be YYYY-MM-DD" }
        require(to >= from) { "to must not precede from" }
        require(Dates.daysBetween(from, to) <= MAX_WINDOW_DAYS) { "range must not exceed $MAX_WINDOW_DAYS days" }
        materialize()
        val rule = ruleDao.byId(ruleId)?.toDomain() ?: return null
        val settings = settings()
        val today = safeToday(settings, clock())
        val occurrences = occurrenceDao.between(from, to)
            .map { it.toDomain() }
            .filter { it.ruleId == ruleId }
        return RuleReport(
            rule = rule,
            from = from,
            to = to,
            occurrences = occurrences,
            summary = summarise(occurrences, today, settings),
            streak = if (rule.trackStreak) computeStreak(occurrences, today) else null,
        )
    }

    // ---------------------------------------------------------------------
    // Reminders (Phase 4 will schedule notifications from these)
    // ---------------------------------------------------------------------

    /**
     * Occurrences owed a reminder right now: today's rows, still pending,
     * never reminded, belonging to a rule whose reminder time has passed.
     */
    suspend fun findDueReminders(now: Instant = clock()): List<DueReminder> {
        val settings = settings()
        val today = safeToday(settings, now)
        return occurrenceDao.dueReminderCandidates(today).mapNotNull { row ->
            val dueAt = runCatching {
                Timezones.zonedTimeToUtc(today, row.reminderTime, settings.timezone)
            }.getOrNull() ?: return@mapNotNull null
            if (now.isBefore(dueAt)) return@mapNotNull null
            DueReminder(
                occurrenceId = row.id,
                ruleId = row.ruleId,
                ruleTitle = row.ruleTitle,
                scheduledDate = row.scheduledDate,
                dueTime = row.dueTime,
                reminderTime = row.reminderTime,
            )
        }
    }

    suspend fun markReminded(occurrenceIds: List<String>, now: Instant = clock()) {
        if (occurrenceIds.isEmpty()) return
        occurrenceDao.markReminded(occurrenceIds, now.toString())
        invalidateMaterialized()
    }

    // ---------------------------------------------------------------------
    // Validation helpers
    // ---------------------------------------------------------------------

    private fun requireTitle(raw: String): String {
        val title = raw.trim()
        require(title.isNotEmpty()) { "title is required" }
        require(title.length <= MAX_TEXT) { "title must be at most $MAX_TEXT characters" }
        return title
    }

    private fun validateOptionalText(value: String?, field: String): String? {
        if (value == null) return null
        require(value.length <= MAX_TEXT) { "$field must be at most $MAX_TEXT characters" }
        return value
    }

    private fun validateOptionalTime(value: String?, field: String) {
        if (value == null || value.isEmpty()) return
        require(Timezones.isValidTime(value)) { "$field must be HH:MM" }
    }
}

private fun safeToday(settings: Settings, now: Instant): String = try {
    Timezones.todayInTimeZone(settings.timezone, now)
} catch (e: Exception) {
    Timezones.todayInTimeZone("UTC", now)
}

private fun safeRolloverDay(settings: Settings, now: Instant): String = try {
    Timezones.rolloverDay(settings.timezone, settings.dayRollover, now)
} catch (e: Exception) {
    Timezones.rolloverDay("UTC", DEFAULT_SETTINGS.dayRollover, now)
}

// ---------------------------------------------------------------------------
// Entity <-> domain mappers
// ---------------------------------------------------------------------------

private fun SettingsEntity.toDomain(): Settings = Settings(
    timezone = timezone,
    dayRollover = dayRollover,
    lookbackDays = lookbackDays,
    lookaheadDays = lookaheadDays,
    defaultCalendar = CalendarKind.fromTag(defaultCalendar) ?: DEFAULT_SETTINGS.defaultCalendar,
    email = email,
    ntfyTopic = ntfyTopic,
    ntfyServer = ntfyServer,
)

private fun Settings.toEntity(): SettingsEntity = SettingsEntity(
    id = 1,
    timezone = timezone,
    dayRollover = dayRollover,
    lookbackDays = lookbackDays,
    lookaheadDays = lookaheadDays,
    defaultCalendar = defaultCalendar.tag,
    email = email,
    ntfyTopic = ntfyTopic,
    ntfyServer = ntfyServer,
)

private fun RuleEntity.toDomain(): Rule = Rule(
    id = id,
    title = title,
    description = description,
    rrule = rrule,
    dtstartDate = dtstartDate,
    dueTime = dueTime,
    reminderTime = reminderTime,
    calendar = CalendarKind.fromTag(calendar) ?: CalendarKind.GREGORIAN,
    createdDate = createdDate,
    trackStreak = trackStreak,
    category = category,
    active = active,
    paused = paused,
    pausedFrom = pausedFrom,
    createdAt = createdAt,
    updatedAt = updatedAt,
)

private fun Rule.toEntity(): RuleEntity = RuleEntity(
    id = id,
    title = title,
    description = description,
    rrule = rrule,
    dtstartDate = dtstartDate,
    dueTime = dueTime,
    calendar = calendar.tag,
    reminderTime = reminderTime,
    createdDate = createdDate,
    trackStreak = trackStreak,
    category = category,
    active = active,
    paused = paused,
    pausedFrom = pausedFrom,
    createdAt = createdAt,
    updatedAt = updatedAt,
)

private fun RuleVersionEntity.toDomain(): RuleVersion = RuleVersion(
    id = id,
    ruleId = ruleId,
    version = version,
    rrule = rrule,
    dtstartDate = dtstartDate,
    effectiveFrom = effectiveFrom,
    createdAt = createdAt,
)

private fun RuleVersion.toEntity(): RuleVersionEntity = RuleVersionEntity(
    id = id,
    ruleId = ruleId,
    version = version,
    rrule = rrule,
    dtstartDate = dtstartDate,
    effectiveFrom = effectiveFrom,
    createdAt = createdAt,
)

private fun OccurrenceEntity.toDomain(): Occurrence = Occurrence(
    id = id,
    ruleId = ruleId,
    ruleVersion = ruleVersion,
    scheduledDate = scheduledDate,
    dueTime = dueTime,
    status = OccurrenceStatus.fromString(status),
    completedAt = completedAt,
    note = note,
    createdAt = createdAt,
    updatedAt = updatedAt,
)

private fun SkipPeriodEntity.toDomain(): SkipPeriod = SkipPeriod(
    id = id,
    startDate = startDate,
    endDate = endDate,
    reason = reason,
    createdAt = createdAt,
)

private fun ExceptionEntity.toDomain(): RuleException = RuleException(
    ruleId = ruleId,
    date = date,
    id = id,
)
