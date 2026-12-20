package app.takalif.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.takalif.core.BackupDocument
import app.takalif.core.CalendarKind
import app.takalif.core.OccurrenceStatus
import app.takalif.core.Rule
import app.takalif.core.RuleVersion
import app.takalif.core.Settings
import app.takalif.core.backupToJson
import app.takalif.core.parseBackupDocument
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant

/**
 * Integration tests for backup export and restore against in-memory Room —
 * the Android counterpart of the server's restore tests. Fixed clock: midday
 * 2026-09-30 UTC, same as the TS golden suite.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BackupRestoreTest {

    private lateinit var db: TakalifDatabase
    private lateinit var repo: TakalifRepository
    private val now: Instant = Instant.parse("2026-09-30T12:00:00.000Z")

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, TakalifDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = TakalifRepository(db, clock = { now })
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun createRule(title: String = "Workout", createdDate: String = "2026-09-01") = runBlocking {
        repo.createRule(
            CreateRuleInput(
                title = title,
                description = "legs, back; arms",
                rrule = "FREQ=DAILY",
                dtstartDate = createdDate,
                dueTime = "18:00",
                reminderTime = "09:00",
                category = "health",
                createdDate = createdDate,
            ),
        )
    }

    @Test
    fun exportCapturesRulesVersionsLedgerSkipPeriodsAndSettings() = runBlocking {
        val rule = createRule()
        val today = repo.occurrencesOn("2026-09-30").first()
        repo.changeOccurrenceStatus(today.id, OccurrenceStatus.DONE)
        repo.createSkipPeriod("2026-09-20", "2026-09-22", "trip")
        repo.updateSettings(
            Settings(
                timezone = "Europe/Warsaw",
                dayRollover = "05:30",
                lookbackDays = 12,
                lookaheadDays = 7,
                defaultCalendar = CalendarKind.ISLAMIC_UMALQURA,
            ),
        )

        val doc = repo.exportBackup()

        assertEquals(1, doc.rules.size)
        assertEquals(rule.id, doc.rules.single().id)
        assertEquals(1, doc.ruleVersions.size)
        assertTrue(doc.occurrences.any { it.id == today.id && it.status == OccurrenceStatus.DONE })
        assertEquals("trip", doc.skipPeriods.single().reason)
        assertEquals("Europe/Warsaw", doc.settings.timezone)
        assertEquals("05:30", doc.settings.dayRollover)
        assertEquals(CalendarKind.ISLAMIC_UMALQURA, doc.settings.defaultCalendar)
        // Reminder bookkeeping is per-device, not ledger state.
        assertTrue(backupToJson(doc).isNotEmpty())
    }

    @Test
    fun restoreReplacesTheDatasetAndPreservesTerminalRows() = runBlocking {
        val original = createRule("Workout")
        val doneBefore = repo.occurrencesOn("2026-09-30").first()
        val done = (repo.changeOccurrenceStatus(doneBefore.id, OccurrenceStatus.DONE) as StatusChangeResult.Ok)
            .occurrence
        val exported = repo.exportBackup()

        // Diverge: another rule, a skip period and different settings.
        val other = createRule("Reading")
        repo.createSkipPeriod("2026-10-05", "2026-10-06", "break")
        repo.updateSettings(Settings(timezone = "Asia/Tokyo", lookaheadDays = 3))
        assertTrue(repo.rules(includeArchived = true).any { it.id == other.id })

        val counts = repo.restoreBackup(exported)

        assertEquals(1, counts.rules)
        assertEquals(1, counts.ruleVersions)
        assertEquals(exported.occurrences.size, counts.occurrences)
        assertEquals(0, counts.skipPeriods)
        val restoredRules = repo.rules(includeArchived = true)
        assertEquals(listOf(original.id), restoredRules.map { it.id })
        assertEquals("UTC", repo.settings().timezone)
        assertTrue(repo.skipPeriods().isEmpty())
        val restoredDone = repo.occurrence(done.id)
        assertNotNull(restoredDone)
        assertEquals(OccurrenceStatus.DONE, restoredDone?.status)
        assertEquals(done.completedAt, restoredDone?.completedAt)
        assertEquals(done.note, restoredDone?.note)
        assertEquals(exported.ruleVersions, repo.versions())
    }

    @Test
    fun restoreResetsReminderBookkeeping() = runBlocking {
        createRule()
        val today = repo.occurrencesOn("2026-09-30").first()
        repo.markReminded(listOf(today.id), now)
        assertNotNull(db.occurrenceDao().byId(today.id)?.remindedAt)
        val exported = repo.exportBackup()

        repo.restoreBackup(exported)

        assertNull(db.occurrenceDao().byId(today.id)?.remindedAt)
    }

    @Test
    fun restoreIsAtomicWhenADocumentViolatesConstraints() = runBlocking {
        val existing = createRule()
        val exported = repo.exportBackup()
        // Bypasses parseBackupDocument: duplicate ids make the insert fail
        // mid-transaction. The previous dataset must survive untouched.
        val broken = exported.copy(rules = exported.rules + exported.rules)

        val error = runCatching { repo.restoreBackup(broken) }.exceptionOrNull()

        assertTrue(error != null)
        assertEquals(listOf(existing.id), repo.rules(includeArchived = true).map { it.id })
        assertTrue(repo.occurrencesOn("2026-09-30").isNotEmpty())
    }

    @Test
    fun restoreMaterialisesTheCurrentWindowFromTheRestoredRules() = runBlocking {
        val settings = Settings(timezone = "UTC", lookbackDays = 0, lookaheadDays = 5)
        val rule = Rule(
            id = "imported",
            title = "Imported",
            rrule = "FREQ=DAILY",
            dtstartDate = "2026-09-01",
            createdDate = "2026-09-01",
            createdAt = "2026-09-01T00:00:00.000Z",
            updatedAt = "2026-09-01T00:00:00.000Z",
        )
        val doc = BackupDocument(
            exportedAt = "2026-09-30T12:00:00.000Z",
            settings = settings,
            rules = listOf(rule),
            ruleVersions = listOf(
                RuleVersion(
                    id = "imported-v1",
                    ruleId = "imported",
                    version = 1,
                    rrule = "FREQ=DAILY",
                    dtstartDate = "2026-09-01",
                    effectiveFrom = "2026-09-01",
                    createdAt = "2026-09-01T00:00:00.000Z",
                ),
            ),
            occurrences = emptyList(),
            skipPeriods = emptyList(),
            exceptions = emptyList(),
        )

        repo.restoreBackup(parseBackupDocument(backupToJson(doc)))

        // materialize() ran with the restored window: today .. today+5.
        val materialised = repo.occurrences("2026-09-29", "2026-10-06")
        assertEquals(
            listOf("2026-09-30", "2026-10-01", "2026-10-02", "2026-10-03", "2026-10-04", "2026-10-05"),
            materialised.map { it.scheduledDate },
        )
        assertTrue(materialised.all { it.status == OccurrenceStatus.PENDING })
    }

    @Test
    fun exportParseRestoreRoundTripIsStable() = runBlocking {
        val rule = createRule()
        val done = repo.occurrencesOn("2026-09-30").first()
        repo.changeOccurrenceStatus(done.id, OccurrenceStatus.DONE)
        repo.createSkipPeriod("2026-09-20", "2026-09-22", "trip")

        val first = repo.exportBackup()
        val parsed = parseBackupDocument(backupToJson(first))
        repo.restoreBackup(parsed)
        val second = repo.exportBackup()

        assertEquals(first.settings, second.settings)
        assertEquals(first.rules, second.rules)
        assertEquals(first.ruleVersions, second.ruleVersions)
        assertEquals(first.occurrences, second.occurrences)
        assertEquals(first.skipPeriods, second.skipPeriods)
        assertEquals(first.exceptions, second.exceptions)
        assertEquals(rule.id, second.rules.single().id)
    }
}
