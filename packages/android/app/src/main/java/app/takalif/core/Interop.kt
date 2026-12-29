package app.takalif.core

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * Backup, CSV ledger and CalDAV export. Ported from the TypeScript core
 * frozen at tag `v0.1.0`.
 *
 * The JSON envelope keeps the exact field names of the v0.1.0 server line, so
 * a backup taken on either side restores on the other. Validation always runs
 * before any row is touched: a corrupt file can never leave a half-restored
 * database.
 */

/** Version of the backup envelope. Bump when the shape changes. */
const val BACKUP_VERSION = 1

private const val EPOCH = "1970-01-01T00:00:00.000Z"

/**
 * Complete, portable snapshot of everything the user owns.
 * Reminder bookkeeping (`reminded_at`) is deliberately excluded: it records
 * that *this* device already showed a notification, not ledger state.
 */
data class BackupDocument(
    val version: Int = BACKUP_VERSION,
    val exportedAt: String,
    val settings: Settings,
    val rules: List<Rule>,
    val ruleVersions: List<RuleVersion>,
    val occurrences: List<Occurrence>,
    val skipPeriods: List<SkipPeriod>,
    val exceptions: List<RuleException>,
)

data class BackupInput(
    val settings: Settings,
    val rules: List<Rule>,
    val ruleVersions: List<RuleVersion>,
    val occurrences: List<Occurrence>,
    val skipPeriods: List<SkipPeriod>,
    val exceptions: List<RuleException>,
)

/** Rows written by a restore, for the confirmation message. */
data class RestoreCounts(
    val rules: Int,
    val ruleVersions: Int,
    val occurrences: Int,
    val skipPeriods: Int,
    val exceptions: Int,
)

/** Assemble a versioned envelope. Pure; the caller decides where it goes. */
fun buildBackup(input: BackupInput, now: Instant = Instant.now()): BackupDocument = BackupDocument(
    version = BACKUP_VERSION,
    exportedAt = ISO_MILLIS.format(now),
    settings = input.settings,
    rules = input.rules,
    ruleVersions = input.ruleVersions,
    occurrences = input.occurrences,
    skipPeriods = input.skipPeriods,
    exceptions = input.exceptions,
)

/** Same shape as the server's `Date.toISOString()`: always millisecond precision. */
private val ISO_MILLIS: DateTimeFormatter =
    DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC)

// ---------------------------------------------------------------------------
// JSON serialisation
// ---------------------------------------------------------------------------

private fun JSONObject.putNullable(key: String, value: String?) {
    put(key, value ?: JSONObject.NULL)
}

private fun settingsToJson(s: Settings): JSONObject = JSONObject().apply {
    put("timezone", s.timezone)
    put("dayRollover", s.dayRollover)
    put("lookbackDays", s.lookbackDays)
    put("lookaheadDays", s.lookaheadDays)
    put("defaultCalendar", s.defaultCalendar.tag)
    putNullable("email", s.email)
    putNullable("ntfyTopic", s.ntfyTopic)
    putNullable("ntfyServer", s.ntfyServer)
}

private fun ruleToJson(r: Rule): JSONObject = JSONObject().apply {
    put("id", r.id)
    put("title", r.title)
    putNullable("description", r.description)
    put("rrule", r.rrule)
    put("dtstartDate", r.dtstartDate)
    putNullable("dueTime", r.dueTime)
    putNullable("reminderTime", r.reminderTime)
    put("calendar", r.calendar.tag)
    put("createdDate", r.createdDate)
    put("trackStreak", r.trackStreak)
    putNullable("category", r.category)
    put("active", r.active)
    // Optional Android extension; omitted when false so unaffected backups keep
    // the v0.1.0 shape.
    if (r.paused) {
        put("paused", true)
        r.pausedFrom?.let { put("pausedFrom", it) }
    }
    put("createdAt", r.createdAt)
    put("updatedAt", r.updatedAt)
}

private fun versionToJson(v: RuleVersion): JSONObject = JSONObject().apply {
    put("id", v.id)
    put("ruleId", v.ruleId)
    put("version", v.version)
    put("rrule", v.rrule)
    put("dtstartDate", v.dtstartDate)
    put("effectiveFrom", v.effectiveFrom)
    put("createdAt", v.createdAt)
}

private fun occurrenceToJson(o: Occurrence): JSONObject = JSONObject().apply {
    put("id", o.id)
    put("ruleId", o.ruleId)
    put("ruleVersion", o.ruleVersion)
    put("scheduledDate", o.scheduledDate)
    putNullable("dueTime", o.dueTime)
    put("status", o.status.toString())
    putNullable("completedAt", o.completedAt)
    putNullable("note", o.note)
    putNullable("createdAt", o.createdAt)
    putNullable("updatedAt", o.updatedAt)
}

private fun skipPeriodToJson(s: SkipPeriod): JSONObject = JSONObject().apply {
    put("id", s.id)
    put("startDate", s.startDate)
    put("endDate", s.endDate)
    putNullable("reason", s.reason)
    putNullable("createdAt", s.createdAt)
}

private fun exceptionToJson(e: RuleException): JSONObject = JSONObject().apply {
    putNullable("id", e.id)
    put("ruleId", e.ruleId)
    put("date", e.date)
}

/** Serialise a backup to the JSON text the v0.1.0 server also produces. */
fun backupToJson(doc: BackupDocument): String {
    val root = JSONObject()
    root.put("version", doc.version)
    root.put("exportedAt", doc.exportedAt)
    root.put("settings", settingsToJson(doc.settings))
    root.put("rules", JSONArray().also { arr -> doc.rules.forEach { arr.put(ruleToJson(it)) } })
    root.put(
        "ruleVersions",
        JSONArray().also { arr -> doc.ruleVersions.forEach { arr.put(versionToJson(it)) } },
    )
    root.put(
        "occurrences",
        JSONArray().also { arr -> doc.occurrences.forEach { arr.put(occurrenceToJson(it)) } },
    )
    root.put(
        "skipPeriods",
        JSONArray().also { arr -> doc.skipPeriods.forEach { arr.put(skipPeriodToJson(it)) } },
    )
    root.put(
        "exceptions",
        JSONArray().also { arr -> doc.exceptions.forEach { arr.put(exceptionToJson(it)) } },
    )
    return root.toString(2)
}

// ---------------------------------------------------------------------------
// Validation helpers
// ---------------------------------------------------------------------------

private val STATUSES = setOf("pending", "done", "missed", "skipped")

private fun fail(path: String, message: String): Nothing =
    throw IllegalArgumentException("Invalid backup at $path: $message")

private fun requireString(obj: JSONObject, field: String, path: String): String {
    val value = obj.opt(field)
    if (value !is String || value.isEmpty()) fail("$path.$field", "must be a non-empty string")
    return value
}

/** Ids travel into UIDs, filenames and SQL keys: no line breaks, ever. */
private fun requireId(obj: JSONObject, field: String, path: String): String {
    val value = requireString(obj, field, path)
    if (value.contains('\n') || value.contains('\r')) {
        fail("$path.$field", "must not contain line breaks")
    }
    return value
}

private fun optionalString(obj: JSONObject, field: String, path: String): String? {
    if (!obj.has(field) || obj.isNull(field)) return null
    val value = obj.opt(field)
    if (value !is String) fail("$path.$field", "must be a string or null")
    return value
}

private fun optionalBool(obj: JSONObject, field: String, path: String, default: Boolean): Boolean {
    if (!obj.has(field)) return default
    val value = obj.opt(field)
    if (value !is Boolean) fail("$path.$field", "must be a boolean")
    return value
}

private fun requireIso(value: Any?, path: String): String {
    if (value !is String || runCatching { Instant.parse(value) }.isFailure) {
        fail(path, "must be an ISO-8601 timestamp")
    }
    return value as String
}

private fun requireInt(obj: JSONObject, field: String, path: String): Int {
    val value = obj.opt(field)
    return when (value) {
        is Int -> value
        is Long -> if (value in Int.MIN_VALUE..Int.MAX_VALUE) {
            value.toInt()
        } else {
            fail("$path.$field", "must be an integer")
        }
        is Double -> if (value % 1.0 == 0.0 && value >= Int.MIN_VALUE && value <= Int.MAX_VALUE) {
            value.toInt()
        } else {
            fail("$path.$field", "must be an integer")
        }
        else -> fail("$path.$field", "must be an integer")
    }
}

private fun requireArray(root: JSONObject, field: String): JSONArray {
    val value = root.opt(field)
    if (value !is JSONArray) fail(field, "must be an array")
    return value
}

private fun JSONArray.requireObject(index: Int, path: String): JSONObject =
    optJSONObject(index) ?: fail(path, "must be an object")

private fun optionalTime(obj: JSONObject, field: String, path: String): String? {
    val value = optionalString(obj, field, path) ?: return null
    if (!Timezones.isValidTime(value)) fail("$path.$field", "must be HH:MM or null")
    return value
}

// ---------------------------------------------------------------------------
// Parsing
// ---------------------------------------------------------------------------

private fun parseSettings(value: Any?): Settings {
    val obj = value as? JSONObject ?: fail("settings", "must be an object")
    val timezone = requireString(obj, "timezone", "settings")
    if (runCatching { ZoneId.of(timezone) }.isFailure) {
        fail("settings.timezone", "must be a known IANA timezone")
    }
    val rollover = requireString(obj, "dayRollover", "settings")
    if (!Timezones.isValidTime(rollover)) fail("settings.dayRollover", "must be HH:MM")
    for (field in listOf("lookbackDays", "lookaheadDays")) {
        val n = requireInt(obj, field, "settings")
        if (n < 0 || n > MAX_WINDOW_DAYS) {
            fail("settings.$field", "must be an integer between 0 and $MAX_WINDOW_DAYS")
        }
    }
    val calendar = CalendarKind.fromTag(requireString(obj, "defaultCalendar", "settings"))
        ?: fail("settings.defaultCalendar", "must be a known calendar")
    val email = optionalString(obj, "email", "settings")
    if (email != null && !Regex("""^[^\s@]+@[^\s@]+\.[^\s@]+$""").matches(email)) {
        fail("settings.email", "must be a valid address or null")
    }
    // Same bounds as the settings screen: a crafted backup must not store what
    // the interactive UI would reject.
    val topic = optionalString(obj, "ntfyTopic", "settings")
    if (topic != null && !Regex("""^[A-Za-z0-9_\-/]{1,64}$""").matches(topic)) {
        fail("settings.ntfyTopic", "must be 1-64 characters of letters, numbers, -, _ or /")
    }
    val server = optionalString(obj, "ntfyServer", "settings")
    if (server != null && !Regex("""^https?://.{1,200}$""", RegexOption.IGNORE_CASE).matches(server)) {
        fail("settings.ntfyServer", "must be an http(s) URL")
    }
    return Settings(
        timezone = timezone,
        dayRollover = rollover,
        lookbackDays = requireInt(obj, "lookbackDays", "settings"),
        lookaheadDays = requireInt(obj, "lookaheadDays", "settings"),
        defaultCalendar = calendar,
        email = email,
        ntfyTopic = topic,
        ntfyServer = server,
    )
}

private fun parseRule(item: JSONObject, path: String): Rule {
    val id = requireId(item, "id", path)
    val title = requireString(item, "title", path)
    if (title.length > 500) fail("$path.title", "must be at most 500 characters")
    val rrule = requireString(item, "rrule", path)
    val dtstartDate = requireString(item, "dtstartDate", path)
    if (!Dates.isValidDate(dtstartDate)) fail("$path.dtstartDate", "must be YYYY-MM-DD")
    if (!validateRRule(rrule, dtstartDate)) fail("$path.rrule", "is not a supported RRULE")
    val createdDate = requireString(item, "createdDate", path)
    if (!Dates.isValidDate(createdDate)) fail("$path.createdDate", "must be YYYY-MM-DD")
    val calendar = if (item.has("calendar")) {
        CalendarKind.fromTag(requireString(item, "calendar", path))
            ?: fail("$path.calendar", "must be a known calendar")
    } else {
        CalendarKind.GREGORIAN
    }
    val paused = optionalBool(item, "paused", path, default = false)
    val pausedFrom = if (paused) {
        optionalString(item, "pausedFrom", path)?.also {
            if (!Dates.isValidDate(it)) fail("$path.pausedFrom", "must be YYYY-MM-DD")
        }
    } else {
        null
    }
    return Rule(
        id = id,
        title = title,
        description = optionalString(item, "description", path),
        rrule = rrule,
        dtstartDate = dtstartDate,
        dueTime = optionalTime(item, "dueTime", path),
        reminderTime = optionalTime(item, "reminderTime", path),
        calendar = calendar,
        createdDate = createdDate,
        trackStreak = optionalBool(item, "trackStreak", path, default = false),
        category = optionalString(item, "category", path),
        active = optionalBool(item, "active", path, default = true),
        paused = paused,
        pausedFrom = pausedFrom,
        createdAt = optionalString(item, "createdAt", path) ?: EPOCH,
        updatedAt = optionalString(item, "updatedAt", path) ?: EPOCH,
    )
}

private fun parseRules(arr: JSONArray): List<Rule> {
    val seen = HashSet<String>()
    val out = ArrayList<Rule>(arr.length())
    for (i in 0 until arr.length()) {
        val path = "rules[$i]"
        val rule = parseRule(arr.requireObject(i, path), path)
        if (!seen.add(rule.id)) fail(path, "duplicate rule id \"${rule.id}\"")
        out.add(rule)
    }
    return out
}

private fun parseRuleVersions(arr: JSONArray, ruleIds: Set<String>): List<RuleVersion> {
    val seenIds = HashSet<String>()
    val seenPairs = HashSet<String>()
    val out = ArrayList<RuleVersion>(arr.length())
    for (i in 0 until arr.length()) {
        val path = "ruleVersions[$i]"
        val item = arr.requireObject(i, path)
        val id = requireId(item, "id", path)
        if (!seenIds.add(id)) fail(path, "duplicate version id \"$id\"")
        val ruleId = requireString(item, "ruleId", path)
        if (ruleId !in ruleIds) fail("$path.ruleId", "references an unknown rule")
        val version = requireInt(item, "version", path)
        if (version < 1) fail("$path.version", "must be a positive integer")
        if (!seenPairs.add("$ruleId\u0000$version")) fail(path, "duplicate (ruleId, version)")
        val rrule = requireString(item, "rrule", path)
        val dtstartDate = requireString(item, "dtstartDate", path)
        if (!Dates.isValidDate(dtstartDate)) fail("$path.dtstartDate", "must be YYYY-MM-DD")
        if (!validateRRule(rrule, dtstartDate)) fail("$path.rrule", "is not a supported RRULE")
        val effectiveFrom = requireString(item, "effectiveFrom", path)
        if (!Dates.isValidDate(effectiveFrom)) fail("$path.effectiveFrom", "must be YYYY-MM-DD")
        out.add(
            RuleVersion(
                id = id,
                ruleId = ruleId,
                version = version,
                rrule = rrule,
                dtstartDate = dtstartDate,
                effectiveFrom = effectiveFrom,
                createdAt = optionalString(item, "createdAt", path) ?: EPOCH,
            ),
        )
    }
    return out
}

private fun parseOccurrences(
    arr: JSONArray,
    ruleIds: Set<String>,
    createdDates: Map<String, String>,
    versionKeys: Set<String>,
): List<Occurrence> {
    val seenIds = HashSet<String>()
    val seenPairs = HashSet<String>()
    val out = ArrayList<Occurrence>(arr.length())
    for (i in 0 until arr.length()) {
        val path = "occurrences[$i]"
        val item = arr.requireObject(i, path)
        val id = requireId(item, "id", path)
        if (!seenIds.add(id)) fail(path, "duplicate occurrence id \"$id\"")
        val ruleId = requireString(item, "ruleId", path)
        if (ruleId !in ruleIds) fail("$path.ruleId", "references an unknown rule")
        val scheduledDate = requireString(item, "scheduledDate", path)
        if (!Dates.isValidDate(scheduledDate)) fail("$path.scheduledDate", "must be YYYY-MM-DD")
        // Nothing exists before the rule was created: a crafted file must not
        // invent failures from before tracking began.
        val created = createdDates[ruleId]
        if (created != null && scheduledDate < created) {
            fail("$path.scheduledDate", "precedes the rule's createdDate")
        }
        if (!seenPairs.add("$ruleId\u0000$scheduledDate")) fail(path, "duplicate (ruleId, scheduledDate)")
        val ruleVersion = requireInt(item, "ruleVersion", path)
        if (ruleVersion < 1) fail("$path.ruleVersion", "must be a positive integer")
        if ("$ruleId\u0000$ruleVersion" !in versionKeys) {
            fail("$path.ruleVersion", "references an unknown rule version")
        }
        val status = item.opt("status")
        if (status !is String || status !in STATUSES) fail("$path.status", "must be a known status")
        val completedAt = optionalString(item, "completedAt", path)?.let {
            requireIso(it, "$path.completedAt")
        }
        out.add(
            Occurrence(
                id = id,
                ruleId = ruleId,
                ruleVersion = ruleVersion,
                scheduledDate = scheduledDate,
                dueTime = optionalTime(item, "dueTime", path),
                status = OccurrenceStatus.fromString(status),
                completedAt = completedAt,
                note = optionalString(item, "note", path),
                createdAt = optionalString(item, "createdAt", path),
                updatedAt = optionalString(item, "updatedAt", path),
            ),
        )
    }
    return out
}

private fun parseSkipPeriods(arr: JSONArray): List<SkipPeriod> {
    val seenIds = HashSet<String>()
    val out = ArrayList<SkipPeriod>(arr.length())
    for (i in 0 until arr.length()) {
        val path = "skipPeriods[$i]"
        val item = arr.requireObject(i, path)
        val id = requireId(item, "id", path)
        if (!seenIds.add(id)) fail(path, "duplicate skip period id \"$id\"")
        val startDate = requireString(item, "startDate", path)
        val endDate = requireString(item, "endDate", path)
        if (!Dates.isValidDate(startDate) || !Dates.isValidDate(endDate)) {
            fail(path, "dates must be YYYY-MM-DD")
        }
        if (endDate < startDate) fail(path, "endDate must not precede startDate")
        out.add(
            SkipPeriod(
                id = id,
                startDate = startDate,
                endDate = endDate,
                reason = optionalString(item, "reason", path),
                createdAt = optionalString(item, "createdAt", path),
            ),
        )
    }
    return out
}

private fun parseExceptions(arr: JSONArray, ruleIds: Set<String>): List<RuleException> {
    val seenPairs = HashSet<String>()
    val seenIds = HashSet<String>()
    val out = ArrayList<RuleException>(arr.length())
    for (i in 0 until arr.length()) {
        val path = "exceptions[$i]"
        val item = arr.requireObject(i, path)
        val id = optionalString(item, "id", path)?.also {
            if (!seenIds.add(it)) fail(path, "duplicate exception id \"$it\"")
        }
        val ruleId = requireString(item, "ruleId", path)
        if (ruleId !in ruleIds) fail("$path.ruleId", "references an unknown rule")
        val date = requireString(item, "date", path)
        if (!Dates.isValidDate(date)) fail("$path.date", "must be YYYY-MM-DD")
        if (!seenPairs.add("$ruleId\u0000$date")) fail(path, "duplicate (ruleId, date)")
        out.add(RuleException(ruleId = ruleId, date = date, id = id))
    }
    return out
}

/**
 * Validate and parse a backup document (JSON text). Throws a descriptive
 * [IllegalArgumentException] on the first problem; validation always runs
 * before any row is touched.
 */
fun parseBackupDocument(text: String): BackupDocument {
    val root = try {
        JSONObject(text)
    } catch (e: Exception) {
        fail("$", "must be a JSON object")
    }
    if (root.opt("version") != BACKUP_VERSION) fail("version", "must be $BACKUP_VERSION")
    val exportedAt = requireIso(root.opt("exportedAt"), "exportedAt")

    val settings = parseSettings(root.opt("settings"))
    val rules = parseRules(requireArray(root, "rules"))
    val ruleIds = rules.map { it.id }.toSet()
    val createdDates = rules.associate { it.id to it.createdDate }
    val ruleVersions = parseRuleVersions(requireArray(root, "ruleVersions"), ruleIds)
    val versionKeys = ruleVersions.map { "${it.ruleId}\u0000${it.version}" }.toSet()
    val occurrences = parseOccurrences(
        requireArray(root, "occurrences"),
        ruleIds,
        createdDates,
        versionKeys,
    )
    val skipPeriods = parseSkipPeriods(requireArray(root, "skipPeriods"))
    val exceptions = parseExceptions(requireArray(root, "exceptions"), ruleIds)

    return BackupDocument(
        version = BACKUP_VERSION,
        exportedAt = exportedAt,
        settings = settings,
        rules = rules,
        ruleVersions = ruleVersions,
        occurrences = occurrences,
        skipPeriods = skipPeriods,
        exceptions = exceptions,
    )
}

// ---------------------------------------------------------------------------
// CSV export (ledger)
// ---------------------------------------------------------------------------

/** One ledger row joined with its rule, ready for spreadsheet use. */
data class LedgerCsvRow(
    val ruleId: String,
    val ruleTitle: String,
    val scheduledDate: LocalDate,
    val status: OccurrenceStatus,
    val dueTime: String?,
    val completedAt: String?,
    val ruleVersion: Int,
    val calendar: CalendarKind,
    val category: String?,
)

const val LEDGER_CSV_HEADER =
    "rule_id,rule_title,scheduled_date,status,due_time,completed_at,rule_version,calendar,category"

private fun csvField(value: Any?): String {
    var text = value?.toString() ?: ""
    // Spreadsheet formula injection: titles and categories are user-controlled,
    // and Excel/Sheets evaluate a leading = + - @ as a formula on open. Prefix
    // with a single quote, per OWASP CSV guidance.
    if (Regex("""^[=+\-@\t\r]""").containsMatchIn(text)) text = "'$text"
    if (Regex("""[",\r\n]""").containsMatchIn(text)) {
        return "\"" + text.replace("\"", "\"\"") + "\""
    }
    return text
}

/** RFC 4180 quoting. Newline is `\n`; a trailing newline terminates the file. */
fun ledgerToCsv(rows: List<LedgerCsvRow>): String {
    val lines = mutableListOf(LEDGER_CSV_HEADER)
    for (r in rows) {
        lines.add(
            listOf(
                csvField(r.ruleId),
                csvField(r.ruleTitle),
                csvField(r.scheduledDate),
                csvField(r.status.toString()),
                csvField(r.dueTime),
                csvField(r.completedAt),
                csvField(r.ruleVersion),
                csvField(r.calendar.tag),
                csvField(r.category),
            ).joinToString(","),
        )
    }
    return lines.joinToString("\n") + "\n"
}

/** Join occurrences with their rules for CSV export. Unknown rules read as archived. */
fun toLedgerCsvRows(occurrences: List<Occurrence>, rules: List<Rule>): List<LedgerCsvRow> {
    val byId = rules.associateBy { it.id }
    return occurrences.map { o ->
        val rule = byId[o.ruleId]
        LedgerCsvRow(
            ruleId = o.ruleId,
            ruleTitle = rule?.title ?: "(archived)",
            scheduledDate = o.scheduledDate,
            status = o.status,
            dueTime = o.dueTime,
            completedAt = o.completedAt,
            ruleVersion = o.ruleVersion,
            calendar = rule?.calendar ?: CalendarKind.GREGORIAN,
            category = rule?.category,
        )
    }
}

// ---------------------------------------------------------------------------
// CalDAV VTODO export (schedules)
// ---------------------------------------------------------------------------

/** Escape RFC 5545 TEXT: backslash, newline, comma, semicolon (RFC 5545 §3.3.11). */
fun escapeVText(value: String): String =
    value.replace("\\", "\\\\")
        // Lambda replacement: the string overload treats backslash as an escape,
        // which would turn `\n` into a bare `n`.
        .replace(Regex("""\r\n|\r|\n""")) { "\\n" }
        .replace(",", "\\,")
        .replace(";", "\\;")

/** Fold a content line at 75 octets with a space continuation (RFC 5545 §3.1). */
fun foldVLine(line: String): String {
    if (line.toByteArray(Charsets.UTF_8).size <= 75) return line
    val parts = mutableListOf<String>()
    val current = StringBuilder()
    var currentBytes = 0
    fun limit(): Int = if (parts.isEmpty()) 75 else 74

    var index = 0
    while (index < line.length) {
        val codePoint = line.codePointAt(index)
        val piece = String(Character.toChars(codePoint))
        val size = piece.toByteArray(Charsets.UTF_8).size
        if (currentBytes + size > limit()) {
            parts.add(if (parts.isEmpty()) current.toString() else " $current")
            current.setLength(0)
            currentBytes = 0
        }
        current.append(piece)
        currentBytes += size
        index += Character.charCount(codePoint)
    }
    parts.add(if (parts.isEmpty()) current.toString() else " $current")
    return parts.joinToString("\r\n")
}

private val BASIC_UTC: DateTimeFormatter =
    DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC)

private fun toBasicDate(iso: String?): String? {
    if (iso == null) return null
    return runCatching { BASIC_UTC.format(Instant.parse(iso)) }.getOrNull()
}

private fun toBasicDay(date: LocalDate): String = date.replace("-", "")

/**
 * Serialise rules as a VCALENDAR of VTODOs.
 *
 * The RRULE is exported without the `CALENDAR=` extension and the rule's
 * calendar travels in `X-TAKALIF-CALENDAR`; `EXDATE` parts embedded in the
 * stored RRULE are lifted into real `EXDATE` properties. Archived rules export
 * as `STATUS:CANCELLED`.
 */
fun rulesToVCalendar(rules: List<Rule>, now: Instant = Instant.now()): String {
    val dtstamp = BASIC_UTC.format(now)
    val lines = mutableListOf("BEGIN:VCALENDAR", "VERSION:2.0", "PRODID:-//Takalif//Rules//EN")
    for (rule in rules.sortedBy { it.id }) {
        lines.addAll(ruleToVTodo(rule, dtstamp))
    }
    lines.add("END:VCALENDAR")
    return lines.joinToString("\r\n") { foldVLine(it) } + "\r\n"
}

private fun ruleToVTodo(rule: Rule, dtstamp: String): List<String> {
    val (withoutExdates, exdates) = splitExDates(rule.rrule)
    val rrule = runCatching { parseCalendarQualifier(withoutExdates).rule }
        .getOrDefault(withoutExdates)
    val out = mutableListOf(
        "BEGIN:VTODO",
        "UID:${rule.id}@takalif",
        "DTSTAMP:$dtstamp",
        "SUMMARY:${escapeVText(rule.title)}",
        "DTSTART;VALUE=DATE:${toBasicDay(rule.dtstartDate)}",
        "RRULE:$rrule",
        "X-TAKALIF-CALENDAR:${rule.calendar.tag}",
        "X-TAKALIF-CREATED-DATE:${toBasicDay(rule.createdDate)}",
    )
    rule.description?.takeIf { it.isNotEmpty() }?.let { out.add("DESCRIPTION:${escapeVText(it)}") }
    rule.dueTime?.let { out.add("X-TAKALIF-DUE-TIME:$it") }
    rule.reminderTime?.let { out.add("X-TAKALIF-REMINDER-TIME:$it") }
    rule.category?.takeIf { it.isNotEmpty() }?.let { out.add("CATEGORIES:${escapeVText(it)}") }
    if (rule.trackStreak) out.add("X-TAKALIF-TRACK-STREAK:TRUE")
    if (!rule.active || rule.paused) out.add("STATUS:CANCELLED")
    toBasicDate(rule.createdAt)?.let { out.add("CREATED:$it") }
    toBasicDate(rule.updatedAt)?.let { out.add("LAST-MODIFIED:$it") }
    for (ex in exdates) out.add("EXDATE;VALUE=DATE:${toBasicDay(ex)}")
    out.add("END:VTODO")
    return out
}
