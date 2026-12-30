package app.takalif.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.takalif.core.CalendarKind
import app.takalif.core.DEFAULT_SETTINGS
import app.takalif.core.MAX_WINDOW_DAYS
import app.takalif.core.OccurrenceStatus
import app.takalif.core.Settings
import app.takalif.core.Timezones
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant

/**
 * Integration tests against an in-memory Room SQLite database under
 * Robolectric — the counterpart of the v0.1.0 server's repo integration
 * tests. Fixed clock: midday 2026-09-30 UTC, same as the golden suite.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TakalifRepositoryTest {

    private lateinit var db: TakalifDatabase
    private lateinit var repo: TakalifRepository
    private var now: Instant = Instant.parse("2026-09-30T12:00:00.000Z")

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

    private fun createDaily(createdDate: String = "2026-09-01") = runBlocking {
        repo.createRule(
            CreateRuleInput(
                title = "Workout",
                rrule = "FREQ=DAILY",
                dtstartDate = createdDate,
                createdDate = createdDate,
            ),
        )
    }

    private fun createWithReminder() = runBlocking {
        repo.createRule(
            CreateRuleInput(
                title = "Meditate",
                rrule = "FREQ=DAILY",
                dtstartDate = "2026-09-01",
                reminderTime = "09:00",
                createdDate = "2026-09-01",
            ),
        )
    }

    // ---- settings ---------------------------------------------------------

    @Test
    fun defaultsToDefaultSettings() = runBlocking {
        assertEquals(DEFAULT_SETTINGS, repo.settings())
    }

    @Test
    fun updateSettingsPersistsAndClampsWindowDays() = runBlocking {
        val saved = repo.updateSettings(
            Settings(
                timezone = "Europe/Warsaw",
                dayRollover = "05:30",
                lookbackDays = 12,
                lookaheadDays = 99999,
                defaultCalendar = CalendarKind.ISLAMIC_UMALQURA,
            ),
        )
        assertEquals("Europe/Warsaw", saved.timezone)
        assertEquals("05:30", saved.dayRollover)
        assertEquals(12, saved.lookbackDays)
        assertEquals(MAX_WINDOW_DAYS, saved.lookaheadDays)
        assertEquals(CalendarKind.ISLAMIC_UMALQURA, saved.defaultCalendar)
        assertEquals(saved, repo.settings())
    }

    @Test
    fun updateSettingsRejectsBadTimezoneAndRollover() = runBlocking {
        var threw = false
        try {
            repo.updateSettings(Settings(timezone = "Not/AZone"))
        } catch (e: IllegalArgumentException) {
            threw = true
        }
        assertTrue(threw)

        threw = false
        try {
            repo.updateSettings(Settings(timezone = "UTC", dayRollover = "25:00"))
        } catch (e: IllegalArgumentException) {
            threw = true
        }
        assertTrue(threw)
    }

    // ---- rule creation + materialisation ----------------------------------

    @Test
    fun createRuleMaterialisesTheWindowWithCreatedDateFloor() = runBlocking {
        val rule = createDaily(createdDate = "2026-09-01")
        assertEquals("Workout", rule.title)
        assertEquals(1, repo.versions().size)

        val occs = repo.allOccurrences().filter { it.ruleId == rule.id }
        // Window is 2026-08-31..2026-10-14, but nothing before createdDate.
        assertEquals("2026-09-01", occs.first().scheduledDate)
        assertEquals("2026-10-14", occs.last().scheduledDate)
        assertEquals(44, occs.size)
        // Past dates are born missed; today and future are pending.
        val past = occs.filter { it.scheduledDate < "2026-09-30" }
        val today = occs.filter { it.scheduledDate == "2026-09-30" }
        val future = occs.filter { it.scheduledDate > "2026-09-30" }
        assertTrue(past.isNotEmpty() && past.all { it.status == OccurrenceStatus.MISSED })
        assertEquals(1, today.size)
        assertEquals(OccurrenceStatus.PENDING, today.single().status)
        assertTrue(future.isNotEmpty() && future.all { it.status == OccurrenceStatus.PENDING })
    }

    @Test
    fun materializeIsIdempotent() = runBlocking {
        createDaily()
        val second = repo.materialize()
        assertEquals(0, second.toInsert.size)
        assertEquals(0, second.toUpdate.size)
        assertEquals(0, second.toDelete.size)
        assertEquals(0, second.sweep.size)
    }

    @Test
    fun invalidRuleInputIsRejected() = runBlocking {
        suspend fun rejects(block: suspend () -> Unit): Boolean = try {
            block()
            false
        } catch (e: IllegalArgumentException) {
            true
        }

        assertTrue(rejects { repo.createRule(CreateRuleInput(title = "  ", rrule = "FREQ=DAILY", dtstartDate = "2026-09-01", createdDate = "2026-09-01")) })
        assertTrue(rejects { repo.createRule(CreateRuleInput(title = "x".repeat(501), rrule = "FREQ=DAILY", dtstartDate = "2026-09-01", createdDate = "2026-09-01")) })
        assertTrue(rejects { repo.createRule(CreateRuleInput(title = "ok", rrule = "FREQ=NONSENSE", dtstartDate = "2026-09-01", createdDate = "2026-09-01")) })
        assertTrue(rejects { repo.createRule(CreateRuleInput(title = "ok", rrule = "FREQ=DAILY", dtstartDate = "2026-02-31", createdDate = "2026-09-01")) })
        assertTrue(rejects { repo.createRule(CreateRuleInput(title = "ok", rrule = "FREQ=DAILY", dtstartDate = "2026-09-01", dueTime = "25:99", createdDate = "2026-09-01")) })
    }

    // ---- skip periods ------------------------------------------------------

    @Test
    fun skipPeriodTurnsPendingRowsSkippedAndLeavesSettledRowsFrozen() = runBlocking {
        val rule = createDaily()

        // Future pending rows covered by a new skip period become skipped.
        val period = repo.createSkipPeriod("2026-10-01", "2026-10-02", "Holiday")
        assertEquals("2026-10-01", period.startDate)
        val later = repo.occurrences("2026-10-01", "2026-10-02").filter { it.ruleId == rule.id }
        assertEquals(2, later.size)
        assertTrue(later.all { it.status == OccurrenceStatus.SKIPPED })

        // A skip period over settled past days must never rewrite terminal history.
        repo.createSkipPeriod("2026-09-20", "2026-09-22")
        val past = repo.occurrences("2026-09-20", "2026-09-22").filter { it.ruleId == rule.id }
        assertEquals(3, past.size)
        assertTrue(past.all { it.status == OccurrenceStatus.MISSED })

        // Rows newly materialised inside an existing skip period are born skipped.
        val rule2 = repo.createRule(
            CreateRuleInput(
                title = "Read",
                rrule = "FREQ=DAILY",
                dtstartDate = "2026-10-01",
                createdDate = "2026-10-01",
            ),
        )
        val born = repo.occurrences("2026-10-01", "2026-10-02").filter { it.ruleId == rule2.id }
        assertEquals(2, born.size)
        assertTrue(born.all { it.status == OccurrenceStatus.SKIPPED })
    }

    @Test
    fun deleteSkipPeriodRemovesIt() = runBlocking {
        val p = repo.createSkipPeriod("2026-10-01", "2026-10-02")
        assertTrue(repo.deleteSkipPeriod(p.id))
        assertFalse(repo.deleteSkipPeriod(p.id))
        assertEquals(0, repo.skipPeriods().size)
    }

    // ---- status lifecycle ---------------------------------------------------

    @Test
    fun changeStatusOnOpenDayMarksDoneAndThenMissed() = runBlocking {
        val rule = createDaily()
        val today = repo.occurrencesOn("2026-09-30").filter { it.ruleId == rule.id }.single()
        assertEquals(OccurrenceStatus.PENDING, today.status)

        val done = repo.changeOccurrenceStatus(today.id, OccurrenceStatus.DONE)
        assertTrue(done is StatusChangeResult.Ok)
        val doneOcc = (done as StatusChangeResult.Ok).occurrence
        assertEquals(OccurrenceStatus.DONE, doneOcc.status)
        assertEquals(now.toString(), doneOcc.completedAt)

        val missed = repo.changeOccurrenceStatus(today.id, OccurrenceStatus.MISSED)
        assertTrue(missed is StatusChangeResult.Ok)
        assertEquals(OccurrenceStatus.MISSED, (missed as StatusChangeResult.Ok).occurrence.status)
        assertNull(missed.occurrence.completedAt)
    }

    @Test
    fun changeStatusRefusesOnceTheDayHasClosed() = runBlocking {
        val rule = createDaily()
        val yesterday = repo.occurrencesOn("2026-09-29").filter { it.ruleId == rule.id }.single()
        assertEquals(OccurrenceStatus.MISSED, yesterday.status)
        assertEquals(StatusChangeResult.Elapsed, repo.changeOccurrenceStatus(yesterday.id, OccurrenceStatus.DONE))
        assertEquals(StatusChangeResult.NotFound, repo.changeOccurrenceStatus("missing", OccurrenceStatus.DONE))
    }

    @Test
    fun resetReturnsToPendingOnOpenDayAndRefusesAfterClose() = runBlocking {
        val rule = createDaily()
        val today = repo.occurrencesOn("2026-09-30").filter { it.ruleId == rule.id }.single()
        repo.changeOccurrenceStatus(today.id, OccurrenceStatus.DONE)
        val reset = repo.resetOccurrence(today.id)
        assertTrue(reset is StatusChangeResult.Ok)
        assertEquals(OccurrenceStatus.PENDING, (reset as StatusChangeResult.Ok).occurrence.status)
        assertNull(reset.occurrence.completedAt)

        val yesterday = repo.occurrencesOn("2026-09-29").filter { it.ruleId == rule.id }.single()
        assertEquals(StatusChangeResult.Elapsed, repo.resetOccurrence(yesterday.id))
    }

    @Test
    fun excuseMovesMissedToSkippedAndRefusesDone() = runBlocking {
        val rule = createDaily()
        val yesterday = repo.occurrencesOn("2026-09-29").filter { it.ruleId == rule.id }.single()
        val excused = repo.excuseOccurrence(yesterday.id)
        assertTrue(excused is ExcuseResult.Ok)
        assertEquals(OccurrenceStatus.SKIPPED, (excused as ExcuseResult.Ok).occurrence.status)

        val today = repo.occurrencesOn("2026-09-30").filter { it.ruleId == rule.id }.single()
        repo.changeOccurrenceStatus(today.id, OccurrenceStatus.DONE)
        assertEquals(ExcuseResult.AlreadyDone, repo.excuseOccurrence(today.id))
        assertEquals(ExcuseResult.NotFound, repo.excuseOccurrence("missing"))
    }

    @Test
    fun bulkExcuseMovesUnloggedRowsButNeverDone() = runBlocking {
        val rule = createDaily()
        // Mark one past day as done first (need to do it while open: use today, then move clock back? Simpler:
        // mark today done, then bulk-excuse the whole window — today is done and must stay done).
        val today = repo.occurrencesOn("2026-09-30").filter { it.ruleId == rule.id }.single()
        repo.changeOccurrenceStatus(today.id, OccurrenceStatus.DONE)

        val count = repo.bulkExcuse("2026-09-01", "2026-10-14")
        assertTrue(count > 0)
        val occs = repo.occurrences("2026-09-01", "2026-10-14").filter { it.ruleId == rule.id }
        assertEquals(OccurrenceStatus.DONE, occs.first { it.id == today.id }.status)
        assertTrue(occs.filter { it.id != today.id }.all { it.status == OccurrenceStatus.SKIPPED })
    }

    @Test
    fun noteCanBeSetAndClearedEvenOnTerminalRows() = runBlocking {
        val rule = createDaily()
        val yesterday = repo.occurrencesOn("2026-09-29").filter { it.ruleId == rule.id }.single()
        assertEquals(OccurrenceStatus.MISSED, yesterday.status)

        val withNote = repo.setOccurrenceNote(yesterday.id, "  sick  ")
        assertNotNull(withNote)
        assertEquals("sick", withNote!!.note)

        val cleared = repo.setOccurrenceNote(yesterday.id, "   ")
        assertNotNull(cleared)
        assertNull(cleared!!.note)

        assertNull(repo.setOccurrenceNote("missing", "x"))

        var threw = false
        try {
            repo.setOccurrenceNote(yesterday.id, "x".repeat(501))
        } catch (e: IllegalArgumentException) {
            threw = true
        }
        assertTrue(threw)
    }

    // ---- schedule versioning -------------------------------------------------

    @Test
    fun updateRuleOpensNewVersionAndKeepsHistory() = runBlocking {
        val rule = createDaily()
        val beforeSettled = repo.allOccurrences().filter { it.ruleId == rule.id && it.status == OccurrenceStatus.MISSED }

        val updated = repo.updateRule(
            rule.id,
            UpdateRuleInput(
                title = "Workout",
                description = null,
                rrule = "FREQ=WEEKLY;BYDAY=MO",
                dtstartDate = "2026-09-01",
                dueTime = null,
                reminderTime = null,
                calendar = CalendarKind.GREGORIAN,
                trackStreak = false,
                category = null,
                effectiveFrom = "2026-09-30",
            ),
        )!!
        assertEquals(2, repo.versions().count { it.ruleId == rule.id })
        assertEquals("FREQ=WEEKLY;BYDAY=MO", updated.rrule)

        // Settled past rows are untouched.
        val after = repo.allOccurrences().associateBy { it.id }
        for (occ in beforeSettled) {
            assertEquals(occ.status, after[occ.id]!!.status)
            assertEquals(occ.ruleVersion, after[occ.id]!!.ruleVersion)
        }
        // Future rows are Mondays only; rows that already existed keep the
        // version that produced them (1), while newly materialised rows past
        // the old window are attributed to version 2.
        val future = axisOccurrences(rule.id).filter { it.scheduledDate >= "2026-10-01" }
        assertTrue(future.isNotEmpty())
        assertTrue(future.all { java.time.LocalDate.parse(it.scheduledDate).dayOfWeek.value == 1 })
        assertTrue(future.any { it.scheduledDate >= "2026-10-05" })

        // Widen the lookahead so the new version materialises fresh dates.
        repo.updateSettings(repo.settings().copy(lookaheadDays = 40))
        repo.materialize()
        val extended = axisOccurrences(rule.id).filter { it.scheduledDate > "2026-10-14" }
        assertTrue(extended.isNotEmpty())
        assertTrue(extended.all { it.ruleVersion == 2 })
        assertTrue(extended.all { java.time.LocalDate.parse(it.scheduledDate).dayOfWeek.value == 1 })
    }

    private suspend fun axisOccurrences(ruleId: String) =
        repo.allOccurrences().filter { it.ruleId == ruleId }

    @Test
    fun previewRuleEditDoesNotMutateAndReportsChanges() = runBlocking {
        val rule = createDaily()
        val beforeVersions = repo.versions().size
        val beforeOccurrences = repo.allOccurrences().size

        val preview = repo.previewRuleEdit(
            ruleId = rule.id,
            rrule = "FREQ=WEEKLY;BYDAY=MO",
            dtstartDate = "2026-09-01",
            calendar = CalendarKind.GREGORIAN,
            effectiveFrom = "2026-09-30",
        )
        assertTrue(preview.changed)
        assertTrue(preview.withdrawn.isNotEmpty())
        assertEquals(beforeVersions, repo.versions().size)
        assertEquals(beforeOccurrences, repo.allOccurrences().size)

        // No-op preview returns empty.
        val same = repo.previewRuleEdit(rule.id, "FREQ=DAILY", "2026-09-01", CalendarKind.GREGORIAN, "2026-09-30")
        assertFalse(same.changed)
    }

    @Test
    fun archiveRuleSoftDeletesAndWithdrawsFuturePendingOnly() = runBlocking {
        val rule = createDaily()
        val pastCount = repo.allOccurrences().count { it.ruleId == rule.id && it.scheduledDate <= "2026-09-30" }

        assertTrue(repo.archiveRule(rule.id))
        assertFalse(repo.archiveRule("missing"))

        val all = repo.rules(includeArchived = true)
        assertEquals(1, all.size)
        assertFalse(all.single().active)
        assertTrue(repo.rules(includeArchived = false).isEmpty())

        val remaining = repo.allOccurrences().filter { it.ruleId == rule.id }
        assertEquals(pastCount, remaining.size)
        assertTrue(remaining.none { it.scheduledDate > "2026-09-30" })
    }

    @Test
    fun setRulePausedStopsGenerationAndResumeRestoresIt() = runBlocking {
        val rule = createDaily()
        val futureBefore = repo.allOccurrences()
            .filter { it.ruleId == rule.id && it.scheduledDate > "2026-09-30" }
        assertTrue(futureBefore.isNotEmpty())

        assertTrue(repo.setRulePaused(rule.id, true))
        val pausedRule = repo.rules(includeArchived = true).single { it.id == rule.id }
        assertTrue(pausedRule.active)
        assertTrue(pausedRule.paused)
        val whilePaused = repo.allOccurrences().filter { it.ruleId == rule.id }
        assertTrue(whilePaused.none { it.scheduledDate > "2026-09-30" })
        assertTrue(whilePaused.any { it.scheduledDate == "2026-09-30" })

        assertTrue(repo.setRulePaused(rule.id, false))
        val resumedRule = repo.rules(includeArchived = true).single { it.id == rule.id }
        assertFalse(resumedRule.paused)
        val afterResume = repo.allOccurrences()
            .filter { it.ruleId == rule.id && it.scheduledDate > "2026-09-30" }
        assertTrue(afterResume.isNotEmpty())
        assertFalse(repo.setRulePaused("missing", true))

        // Archived rules cannot be paused; archive also clears the paused flag.
        assertTrue(repo.setRulePaused(rule.id, true))
        assertTrue(repo.archiveRule(rule.id))
        assertFalse(repo.setRulePaused(rule.id, false))
        assertFalse(repo.rules(includeArchived = true).single { it.id == rule.id }.paused)
    }

    @Test
    fun resumingAfterDaysPausedDoesNotBackfillMissedDays() = runBlocking {
        val rule = createDaily()
        assertTrue(repo.setRulePaused(rule.id, true))
        assertEquals(
            "2026-09-30",
            repo.rules(includeArchived = true).single { it.id == rule.id }.pausedFrom,
        )

        // Five days pass while paused; nothing should be generated for the gap.
        now = Instant.parse("2026-10-05T12:00:00.000Z")
        repo.day("2026-10-05")
        val whilePaused = repo.allOccurrences().filter { it.ruleId == rule.id }
        assertTrue(whilePaused.none { it.scheduledDate in "2026-10-01".."2026-10-05" })

        assertTrue(repo.setRulePaused(rule.id, false))
        val resumedRule = repo.rules(includeArchived = true).single { it.id == rule.id }
        assertFalse(resumedRule.paused)
        assertNull(resumedRule.pausedFrom)
        val after = repo.allOccurrences().filter { it.ruleId == rule.id }
        assertTrue(after.none { it.scheduledDate in "2026-10-01".."2026-10-04" })
        assertTrue(after.any { it.scheduledDate == "2026-10-05" })
        // The paused gap is stored as rule exceptions, not ledger failures.
        assertTrue(
            repo.exceptions()
                .filter { it.ruleId == rule.id }
                .map { it.date }
                .containsAll(listOf("2026-10-01", "2026-10-02", "2026-10-03", "2026-10-04")),
        )
    }

    @Test
    fun duplicateRuleStartsFreshHistoryToday() = runBlocking {
        val rule = createDaily()
        val originalCount = repo.allOccurrences().count { it.ruleId == rule.id }

        val copy = repo.duplicateRule(rule.id)!!
        assertNotEquals(rule.id, copy.id)
        assertEquals("Copy of Workout", copy.title)
        assertTrue(copy.active)
        assertFalse(copy.paused)
        assertEquals(rule.rrule, copy.rrule)
        assertEquals(rule.dtstartDate, copy.dtstartDate)
        assertEquals("2026-09-30", copy.createdDate)

        val versions = repo.versions().filter { it.ruleId == copy.id }
        assertEquals(1, versions.size)
        assertEquals(1, versions.single().version)
        assertEquals("2026-09-30", versions.single().effectiveFrom)

        val copiedOccurrences = repo.allOccurrences().filter { it.ruleId == copy.id }
        assertTrue(copiedOccurrences.isNotEmpty())
        assertTrue(copiedOccurrences.all { it.scheduledDate >= "2026-09-30" })
        assertTrue(copiedOccurrences.size < originalCount)
        assertNull(repo.duplicateRule("missing"))
    }

    @Test
    fun restoreRuleReactivatesArchivedRuleWithoutBackfillingTheGap() = runBlocking {
        val rule = createDaily()
        assertTrue(repo.archiveRule(rule.id))
        val archived = repo.rules(includeArchived = true).single { it.id == rule.id }
        assertFalse(archived.active)

        now = Instant.parse("2026-10-05T12:00:00.000Z")
        repo.day("2026-10-05")
        // Restoring on Oct 5 skips Oct 1-4 instead of recording four misses.
        assertTrue(repo.restoreRule(rule.id))
        val restored = repo.rules(includeArchived = true).single { it.id == rule.id }
        assertTrue(restored.active)
        assertFalse(restored.paused)
        val after = repo.allOccurrences().filter { it.ruleId == rule.id }
        assertTrue(after.any { it.scheduledDate == "2026-10-05" })
        assertTrue(after.none { it.scheduledDate in "2026-10-01".."2026-10-04" })
        assertFalse(repo.restoreRule(rule.id))
        assertFalse(repo.restoreRule("missing"))
    }

    // ---- reports -------------------------------------------------------------

    @Test
    fun buildPeriodReportScopesToRange() = runBlocking {
        val rule = createDaily()
        // Everything past is missed except today; mark today done.
        val today = repo.occurrencesOn("2026-09-30").filter { it.ruleId == rule.id }.single()
        repo.changeOccurrenceStatus(today.id, OccurrenceStatus.DONE)

        val report = repo.buildPeriodReport("2026-09-01", "2026-09-30")
        assertEquals(30, report.overall.counts.total)
        assertEquals(1, report.overall.counts.done)
        assertEquals(29, report.overall.counts.missed)
        assertEquals(1.0 / 30.0, report.overall.adherence!!, 1e-6)
        assertEquals(listOf(rule.id), report.perRule.map { it.ruleId })
        assertEquals(5, report.trend.size)
    }

    @Test
    fun buildRuleReportReturnsRowsSummaryAndOptInStreak() = runBlocking {
        val rule = repo.createRule(
            CreateRuleInput(
                title = "Workout",
                rrule = "FREQ=DAILY",
                dtstartDate = "2026-09-30",
                createdDate = "2026-09-30",
                trackStreak = true,
            ),
        )
        val today = repo.occurrencesOn("2026-09-30").single()
        repo.changeOccurrenceStatus(today.id, OccurrenceStatus.DONE)

        val report = repo.buildRuleReport(rule.id, "2026-09-01", "2026-09-30")!!
        assertEquals("Workout", report.rule.title)
        assertEquals(listOf("2026-09-30"), report.occurrences.map { it.scheduledDate })
        assertEquals(1, report.summary.counts.done)
        assertEquals(1.0, report.summary.adherence!!, 0.0)
        assertEquals(1, report.streak!!.current)

        val noStreak = repo.createRule(
            CreateRuleInput(
                title = "Reading",
                rrule = "FREQ=DAILY",
                dtstartDate = "2026-09-30",
                createdDate = "2026-09-30",
            ),
        )
        assertNull(repo.buildRuleReport(noStreak.id, "2026-09-01", "2026-09-30")!!.streak)
        assertNull(repo.buildRuleReport("missing", "2026-09-01", "2026-09-30"))
    }

    // ---- reminders -----------------------------------------------------------

    @Test
    fun findDueRemindersRespectsReminderTimeAndMarkReminded() = runBlocking {
        createWithReminder()
        // 08:59 UTC — reminder at 09:00 not due yet.
        assertEquals(0, repo.findDueReminders(Instant.parse("2026-09-30T08:59:00Z")).size)
        // 09:00 UTC — due.
        val due = repo.findDueReminders(Instant.parse("2026-09-30T09:00:00Z"))
        assertEquals(1, due.size)
        assertEquals("Meditate", due.single().ruleTitle)
        assertEquals("09:00", due.single().reminderTime)

        repo.markReminded(due.map { it.occurrenceId }, Instant.parse("2026-09-30T09:00:00Z"))
        // Once reminded, it does not fire again.
        assertEquals(0, repo.findDueReminders(Instant.parse("2026-09-30T09:05:00Z")).size)
    }

    @Test
    fun recoveryPromptSurfacesWhenWideningTheLookbackWindow() = runBlocking {
        // Created in January so older dates are eligible for materialisation.
        val rule = repo.createRule(
            CreateRuleInput(
                title = "Workout",
                rrule = "FREQ=DAILY",
                dtstartDate = "2026-01-01",
                createdDate = "2026-01-01",
            ),
        )
        // Widening the window recovers a wall of older closed days in one pass;
        // the plan that performed the recovery carries the prompt.
        repo.updateSettings(repo.settings().copy(lookbackDays = 90))
        val plan = repo.materialize()
        val prompt = plan.recoveryPrompt
        assertNotNull(prompt)
        assertEquals("2026-07-02", prompt!!.from)
        assertEquals("2026-08-30", prompt.to)
        assertTrue(prompt.ruleIds.contains(rule.id))
    }

    @Test
    fun isOccurrenceElapsedHonoursRolloverTimezone() {
        val settings = Settings(timezone = "Europe/Warsaw", dayRollover = "04:00")
        // 2026-09-29 closes at 2026-09-30 04:00 Warsaw = 02:00 UTC.
        assertFalse(isOccurrenceElapsed("2026-09-29", settings, Instant.parse("2026-09-30T01:59:00Z")))
        assertTrue(isOccurrenceElapsed("2026-09-29", settings, Instant.parse("2026-09-30T02:00:00Z")))
        // And the configured timezone is used, not the host's.
        assertEquals("2026-10-01", Timezones.todayInTimeZone("Europe/Warsaw", Instant.parse("2026-09-30T23:30:00Z")))
    }

    @Test
    fun ensureFirstLaunchSettingsDetectsTimezoneOnceAndKeepsLaterChoice() = runBlocking {
        val first = repo.ensureFirstLaunchSettings("Europe/Warsaw")
        assertEquals("Europe/Warsaw", first.timezone)
        assertEquals("Europe/Warsaw", repo.settings().timezone)

        // A manual change afterwards survives a subsequent launch.
        repo.updateSettings(repo.settings().copy(timezone = "Asia/Tokyo"))
        val next = repo.ensureFirstLaunchSettings("Europe/Warsaw")
        assertEquals("Asia/Tokyo", next.timezone)

        // A junk device zone falls back to UTC instead of failing launch.
        val freshDb = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(),
            TakalifDatabase::class.java,
        ).allowMainThreadQueries().build()
        try {
            val freshRepo = TakalifRepository(freshDb, clock = { now })
            assertEquals("UTC", freshRepo.ensureFirstLaunchSettings("Not/AZone").timezone)
        } finally {
            freshDb.close()
        }
    }

    @Test
    fun daySnapshotReturnsMaterialisedDayRulesAndPrompt() = runBlocking {
        val rule = createDaily()
        val snap = repo.day("2026-09-30")
        assertEquals("2026-09-30", snap.date)
        assertEquals("2026-09-30", snap.today)
        assertEquals(1, snap.occurrences.size)
        assertEquals("Workout", snap.rules[rule.id]?.title)
        assertNull(snap.recoveryPrompt)
        assertTrue(snap.failedRules.isEmpty())

        // Omitted date defaults to today; an invalid date is rejected.
        assertEquals("2026-09-30", repo.day().date)
        var threw = false
        try {
            repo.day("not-a-date")
        } catch (e: IllegalArgumentException) {
            threw = true
        }
        assertTrue(threw)
    }

    @Test
    fun materializeIsMemoisedUntilStateChanges() = runBlocking {
        createDaily()
        val first = repo.materialize()
        assertTrue(first.toInsert.isEmpty())
        val cached = repo.materialize()
        assertSame(first, cached)

        // A rule mutation invalidates the cache; the next read recomputes once.
        repo.createSkipPeriod("2026-09-20", "2026-09-22", "trip")
        val afterSkip = repo.materialize()
        assertNotSame(first, afterSkip)
        assertSame(afterSkip, repo.materialize())

        // A settings change invalidates it too.
        repo.updateSettings(
            Settings(timezone = "Europe/Warsaw", dayRollover = "05:30", lookbackDays = 12, lookaheadDays = 7),
        )
        val afterSettings = repo.materialize()
        assertNotSame(afterSkip, afterSettings)
        assertSame(afterSettings, repo.materialize())
    }

    @Test
    fun materializeRecomputesWhenTheRolloverClosesADay() = runBlocking {
        now = Instant.parse("2026-09-30T03:00:00Z")
        createDaily("2026-09-29")

        val before = repo.occurrencesOn("2026-09-29").single()
        assertEquals(OccurrenceStatus.PENDING, before.status)

        // Same calendar date, but 04:00 UTC crosses the rollover boundary.
        now = Instant.parse("2026-09-30T04:00:00Z")
        repo.materialize()
        assertEquals(OccurrenceStatus.MISSED, repo.occurrence(before.id)?.status)
    }
}
