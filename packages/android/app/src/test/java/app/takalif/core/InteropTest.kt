package app.takalif.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant

/**
 * Golden tests for backup / CSV / VTODO interop, ported table-for-table from
 * the TypeScript core test suite (tag `v0.1.0`). Robolectric supplies a real
 * `org.json` implementation; the production code itself is pure.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class InteropTest {

    private val settings = Settings(
        timezone = "Europe/Warsaw",
        dayRollover = "04:00",
        lookbackDays = 30,
        lookaheadDays = 14,
    )

    private val rule = Rule(
        id = "rule-1",
        title = "Workout",
        rrule = "FREQ=DAILY",
        dtstartDate = "2026-01-01",
        createdDate = "2026-01-01",
        createdAt = "2026-01-01T00:00:00.000Z",
        updatedAt = "2026-01-01T00:00:00.000Z",
    )

    private val occurrence = Occurrence(
        id = "occ-1",
        ruleId = "rule-1",
        ruleVersion = 1,
        scheduledDate = "2026-10-01",
        status = OccurrenceStatus.DONE,
        completedAt = "2026-10-01T18:00:00.000Z",
        createdAt = "2026-10-01T00:00:00.000Z",
        updatedAt = "2026-10-01T18:00:00.000Z",
    )

    private val backup = BackupDocument(
        version = BACKUP_VERSION,
        exportedAt = "2026-10-05T00:00:00.000Z",
        settings = settings,
        rules = listOf(rule),
        ruleVersions = listOf(
            RuleVersion(
                id = "v-1",
                ruleId = "rule-1",
                version = 1,
                rrule = "FREQ=DAILY",
                dtstartDate = "2026-01-01",
                effectiveFrom = "2026-01-01",
                createdAt = "2026-01-01T00:00:00.000Z",
            ),
        ),
        occurrences = listOf(occurrence),
        skipPeriods = emptyList(),
        exceptions = emptyList(),
    )

    private fun reparse(doc: BackupDocument): BackupDocument = parseBackupDocument(backupToJson(doc))

    private inline fun assertRejected(doc: BackupDocument, fragment: String) {
        val error = runCatching { reparse(doc) }.exceptionOrNull()
        assertTrue("expected failure containing '$fragment', got $error", error != null)
        assertTrue(
            "expected '$fragment' in '${error?.message}'",
            error?.message?.contains(fragment, ignoreCase = true) == true,
        )
    }

    // -----------------------------------------------------------------------
    // Backup envelope
    // -----------------------------------------------------------------------

    @Test
    fun buildsAVersionedEnvelopeAroundTheCurrentState() {
        val doc = buildBackup(
            BackupInput(
                settings = settings,
                rules = listOf(rule),
                ruleVersions = emptyList(),
                occurrences = emptyList(),
                skipPeriods = emptyList(),
                exceptions = emptyList(),
            ),
            now = Instant.parse("2026-10-05T12:00:00.000Z"),
        )
        assertEquals(1, doc.version)
        assertEquals("2026-10-05T12:00:00.000Z", doc.exportedAt)
        assertEquals(1, doc.rules.size)
    }

    @Test
    fun roundTripsACompleteDocument() {
        assertEquals(backup, reparse(backup))
    }

    @Test
    fun roundTripsPausedRules() {
        val doc = backup.copy(rules = listOf(rule.copy(paused = true, pausedFrom = "2026-09-30")))
        assertEquals(doc, reparse(doc))
    }

    @Test
    fun roundTripsNullableFieldsAndExceptionsWithoutIds() {
        val doc = backup.copy(
            rules = listOf(rule.copy(description = null, dueTime = "18:00", category = "health")),
            occurrences = listOf(occurrence.copy(note = null, dueTime = null)),
            skipPeriods = listOf(
                SkipPeriod(
                    id = "s-1",
                    startDate = "2026-09-01",
                    endDate = "2026-09-10",
                    reason = "holiday",
                    createdAt = null,
                ),
            ),
            exceptions = listOf(RuleException(ruleId = "rule-1", date = "2026-09-05")),
        )
        assertEquals(doc, reparse(doc))
    }

    @Test
    fun rejectsAVersionItDoesNotUnderstand() {
        assertRejected(backup.copy(version = 99), "version")
    }

    @Test
    fun rejectsAnOccurrenceThatReferencesAnUnknownRule() {
        assertRejected(
            backup.copy(occurrences = listOf(occurrence.copy(ruleId = "ghost"))),
            "unknown rule",
        )
    }

    @Test
    fun rejectsADuplicateRuleId() {
        assertRejected(backup.copy(rules = listOf(rule, rule.copy(title = "Other"))), "duplicate")
    }

    @Test
    fun rejectsADuplicateRuleIdAndScheduledDatePair() {
        assertRejected(
            backup.copy(occurrences = listOf(occurrence, occurrence.copy(id = "occ-2"))),
            "duplicate",
        )
    }

    @Test
    fun rejectsAnInvalidRRuleInsteadOfImportingARuleThatGeneratesNothing() {
        assertRejected(backup.copy(rules = listOf(rule.copy(rrule = "FREQ=NONSENSE"))), "RRULE")
    }

    @Test
    fun rejectsASkipPeriodWhoseEndPrecedesItsStart() {
        assertRejected(
            backup.copy(
                skipPeriods = listOf(
                    SkipPeriod(id = "s1", startDate = "2026-08-21", endDate = "2026-08-01"),
                ),
            ),
            "endDate",
        )
    }

    @Test
    fun rejectsADuplicateRuleIdAndVersionPair() {
        val version = backup.ruleVersions.single()
        assertRejected(
            backup.copy(ruleVersions = listOf(version, version.copy(id = "v-2"))),
            "duplicate",
        )
    }

    @Test
    fun rejectsAnOccurrenceDatedBeforeTheRuleWasCreated() {
        assertRejected(
            backup.copy(occurrences = listOf(occurrence.copy(id = "occ-2", scheduledDate = "2025-12-31"))),
            "createdDate",
        )
    }

    @Test
    fun rejectsAnOccurrencePointingAtAnUnknownRuleVersion() {
        assertRejected(
            backup.copy(occurrences = listOf(occurrence.copy(ruleVersion = 7))),
            "version",
        )
    }

    @Test
    fun rejectsSettingsTheInteractiveUiWouldReject() {
        assertRejected(
            backup.copy(settings = settings.copy(ntfyTopic = "has spaces!")),
            "ntfyTopic",
        )
    }

    @Test
    fun rejectsAnIdContainingALineBreak() {
        assertRejected(
            backup.copy(rules = listOf(rule.copy(id = "evil\nUID:inject"))),
            "line break",
        )
    }

    @Test
    fun rejectsTextThatIsNotAJsonObject() {
        val error = runCatching { parseBackupDocument("{not json") }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
        assertTrue(error?.message?.contains("JSON object") == true)
    }

    // -----------------------------------------------------------------------
    // CSV ledger
    // -----------------------------------------------------------------------

    private fun csvRow(
        ruleId: String = "r1",
        title: String = "Workout",
        scheduledDate: LocalDate = "2026-10-01",
        status: OccurrenceStatus = OccurrenceStatus.DONE,
        dueTime: String? = null,
        completedAt: String? = null,
        ruleVersion: Int = 1,
        calendar: CalendarKind = CalendarKind.GREGORIAN,
        category: String? = null,
    ) = LedgerCsvRow(
        ruleId = ruleId,
        ruleTitle = title,
        scheduledDate = scheduledDate,
        status = status,
        dueTime = dueTime,
        completedAt = completedAt,
        ruleVersion = ruleVersion,
        calendar = calendar,
        category = category,
    )

    @Test
    fun csvEmitsAHeaderPlusOneRowPerOccurrence() {
        val csv = ledgerToCsv(toLedgerCsvRows(backup.occurrences, backup.rules))
        val lines = csv.trim().split("\n")
        assertEquals(LEDGER_CSV_HEADER, lines[0])
        assertEquals(2, lines.size)
        assertTrue(lines[1].contains("rule-1,Workout,2026-10-01,done"))
        assertTrue(csv.endsWith("\n"))
    }

    @Test
    fun csvQuotesFieldsContainingCommasQuotesAndNewlines() {
        val csv = ledgerToCsv(listOf(csvRow(title = "Gym, \"legs\"\nand core")))
        assertTrue(csv.contains("\"Gym, \"\"legs\"\"\nand core\""))
    }

    @Test
    fun csvLabelsRowsWhoseRuleIsGoneAsArchived() {
        val rows = toLedgerCsvRows(backup.occurrences, emptyList())
        assertEquals("(archived)", rows.single().ruleTitle)
        assertTrue(ledgerToCsv(rows).contains("(archived)"))
    }

    @Test
    fun csvNeutralisesSpreadsheetFormulasInUserControlledFields() {
        val csv = ledgerToCsv(
            listOf(csvRow(title = "=SUM(A1:A10)", category = "@mention")),
        )
        assertTrue(csv.contains("'=SUM(A1:A10)"))
        assertTrue(csv.contains("'@mention"))
    }

    // -----------------------------------------------------------------------
    // VTODO export
    // -----------------------------------------------------------------------

    @Test
    fun vtodoExportsOneTaskPerRuleWithAStableUidAndTheRrule() {
        val ics = rulesToVCalendar(listOf(rule), Instant.parse("2026-10-05T12:00:00.000Z"))
        assertTrue(ics.contains("BEGIN:VCALENDAR"))
        assertTrue(ics.contains("BEGIN:VTODO"))
        assertTrue(ics.contains("UID:rule-1@takalif"))
        assertTrue(ics.contains("RRULE:FREQ=DAILY"))
        assertTrue(ics.contains("DTSTART;VALUE=DATE:20260101"))
        assertTrue(ics.contains("DTSTAMP:20261005T120000Z"))
        assertTrue(ics.contains("END:VCALENDAR"))
        assertTrue(ics.endsWith("\r\n"))
    }

    @Test
    fun vtodoEscapesTextFieldsAndMarksArchivedRulesCancelled() {
        val archived = rule.copy(id = "r2", title = "Rent; paid, done", active = false)
        val ics = rulesToVCalendar(listOf(archived))
        assertTrue(ics.contains("SUMMARY:Rent\\; paid\\, done"))
        assertTrue(ics.contains("STATUS:CANCELLED"))

        val paused = rule.copy(id = "r3", title = "Paused", paused = true)
        assertTrue(rulesToVCalendar(listOf(paused)).contains("STATUS:CANCELLED"))
    }

    @Test
    fun vtodoKeepsTheTakalifCalendarOutOfTheRruleAndInAnXProperty() {
        val hijri = rule.copy(
            id = "fast",
            rrule = "FREQ=MONTHLY;BYMONTHDAY=13,14,15;CALENDAR=ISLAMIC_UMALQURA",
            calendar = CalendarKind.ISLAMIC_UMALQURA,
        )
        val ics = rulesToVCalendar(listOf(hijri))
        assertTrue(ics.contains("X-TAKALIF-CALENDAR:islamic-umalqura"))
        assertFalse(ics.contains("CALENDAR="))
        assertTrue(ics.contains("RRULE:FREQ=MONTHLY;BYMONTHDAY=13,14,15"))
    }

    @Test
    fun vtodoLiftsEmbeddedExdatePartsIntoRealExdateProperties() {
        val withEx = rule.copy(rrule = "FREQ=DAILY;EXDATE:20261002")
        val ics = rulesToVCalendar(listOf(withEx))
        assertTrue(ics.contains("EXDATE;VALUE=DATE:20261002"))
        assertFalse(Regex("RRULE:.*EXDATE").containsMatchIn(ics))
    }

    @Test
    fun vtodoCarriesOptionalFields() {
        val full = rule.copy(
            description = "Legs, back; arms",
            dueTime = "18:00",
            reminderTime = "17:30",
            category = "health",
            trackStreak = true,
        )
        val ics = rulesToVCalendar(listOf(full))
        assertTrue(ics.contains("DESCRIPTION:Legs\\, back\\; arms"))
        assertTrue(ics.contains("X-TAKALIF-DUE-TIME:18:00"))
        assertTrue(ics.contains("X-TAKALIF-REMINDER-TIME:17:30"))
        assertTrue(ics.contains("CATEGORIES:health"))
        assertTrue(ics.contains("X-TAKALIF-TRACK-STREAK:TRUE"))
        assertTrue(ics.contains("CREATED:20260101T000000Z"))
        assertTrue(ics.contains("LAST-MODIFIED:20260101T000000Z"))
    }

    @Test
    fun escapeVTextHandlesTheFourSpecialSequences() {
        assertEquals("a\\\\b\\,c\\;d\\ne", escapeVText("a\\b,c;d\ne"))
    }

    @Test
    fun foldVLineKeepsEveryEmittedLineWithin75Octets() {
        val ics = rulesToVCalendar(listOf(rule.copy(title = "x".repeat(200))))
        for (line in ics.split("\r\n")) {
            if (line.isEmpty()) continue
            assertTrue("line too long: $line", line.toByteArray(Charsets.UTF_8).size <= 75)
        }
        assertEquals(' ', foldVLine("y".repeat(200)).split("\r\n")[1].first())
    }

    @Test
    fun foldVLineCountsOctetsNotCharactersAndNeverSplitsACodePoint() {
        val folded = foldVLine("é".repeat(50))
        for (line in folded.split("\r\n")) {
            assertTrue(line.removePrefix(" ").toByteArray(Charsets.UTF_8).size <= 75)
        }
        assertTrue(folded.contains("é"))

        // Four-byte emoji: a naive UTF-16 split would produce a replacement char.
        val emoji = foldVLine("🙂".repeat(40))
        assertFalse(emoji.contains('\uFFFD'))
        assertTrue(emoji.contains("🙂"))
    }
}
