package app.takalif.core

import org.junit.Before
import org.junit.Test
import org.junit.Assert.*
import java.time.Instant
import java.time.LocalDate as JLocalDate
import java.util.TimeZone

/**
 * Ported golden cases from the TypeScript core test suite (tag `v0.1.0`).
 * NOW is fixed midday 2026-09-30 UTC, mirroring the TS helpers.
 */
class GeneratorTest {

    companion object {
        val NOW: Instant = Instant.parse("2026-09-30T12:00:00.000Z")
        const val TODAY = "2026-09-30"
    }

    private var counter = 0
    private fun newId(): String = "occ-${++counter}"

    @Before fun reset() { counter = 0 }

    private fun testSettings(
        timezone: String = "UTC",
        dayRollover: String = "04:00",
        lookbackDays: Int = 30,
        lookaheadDays: Int = 14,
        defaultCalendar: CalendarKind = CalendarKind.GREGORIAN,
    ) = Settings(
        timezone = timezone, dayRollover = dayRollover,
        lookbackDays = lookbackDays, lookaheadDays = lookaheadDays,
        defaultCalendar = defaultCalendar,
    )

    private fun testRule(
        id: String = "r1", title: String = "Workout", rrule: String = "FREQ=DAILY",
        dtstartDate: String = "2026-01-01", createdDate: String = "2026-01-01",
        active: Boolean = true, dueTime: String? = null,
        calendar: CalendarKind = CalendarKind.GREGORIAN,
    ) = Rule(
        id = id, title = title, rrule = rrule, dtstartDate = dtstartDate,
        dueTime = dueTime, calendar = calendar, createdDate = createdDate,
        active = active,
        createdAt = "2026-01-01T00:00:00.000Z", updatedAt = "2026-01-01T00:00:00.000Z",
    )

    private fun version(
        ruleId: String, n: Int, rrule: String, effectiveFrom: String,
        dtstartDate: String = "2026-01-01",
    ) = RuleVersion(
        id = "v$n", ruleId = ruleId, version = n, rrule = rrule,
        dtstartDate = dtstartDate, effectiveFrom = effectiveFrom,
        createdAt = "${effectiveFrom}T00:00:00.000Z",
    )

    private fun occurrence(
        id: String, ruleId: String = "r1", ruleVersion: Int = 1,
        scheduledDate: String, status: OccurrenceStatus = OccurrenceStatus.PENDING,
        completedAt: String? = null, dueTime: String? = null, note: String? = null,
    ) = Occurrence(
        id = id, ruleId = ruleId, ruleVersion = ruleVersion,
        scheduledDate = scheduledDate, status = status,
        completedAt = completedAt, dueTime = dueTime, note = note,
    )

    private fun skipPeriod(start: String, end: String) =
        SkipPeriod(id = "sp1", startDate = start, endDate = end, reason = "holiday")

    private fun plan(
        settings: Settings = testSettings(),
        rules: List<Rule> = emptyList(),
        versions: List<RuleVersion> = emptyList(),
        skipPeriods: List<SkipPeriod> = emptyList(),
        exceptions: List<RuleException> = emptyList(),
        occurrences: List<Occurrence> = emptyList(),
        now: Instant = NOW,
    ) = generatePlan(
        GeneratorInput(
            settings = settings, rules = rules, versions = versions,
            skipPeriods = skipPeriods, exceptions = exceptions,
            occurrences = occurrences, now = now,
        ),
    )

    private fun insertedDates(p: GeneratorPlan, ruleId: String): List<String> =
        p.toInsert.filter { it.ruleId == ruleId }.map { it.scheduledDate }.sorted()

    private val DAILY = listOf(version("r1", 1, "FREQ=DAILY", "2026-01-01"))

    // ---- recurrence expansion (golden cases) -------------------------------

    @Test fun expandsADailyRuleAcrossTheWholeWindow() {
        val dates = insertedDates(plan(rules = listOf(testRule()), versions = DAILY), "r1")
        // lookback 30 / lookahead 14 around 2026-09-30 => 2026-08-31 .. 2026-10-14
        assertEquals("2026-08-31", dates.first())
        assertEquals("2026-10-14", dates.last())
        assertEquals(45, dates.size)
    }

    @Test fun expandsEverySecondTuesday() {
        val rrule = "FREQ=WEEKLY;BYDAY=TU;INTERVAL=2"
        val p = plan(
            rules = listOf(testRule(rrule = rrule, dtstartDate = "2026-09-01", createdDate = "2026-09-01")),
            versions = listOf(version("r1", 1, rrule, "2026-09-01", "2026-09-01")),
        )
        assertEquals(listOf("2026-09-01", "2026-09-15", "2026-09-29", "2026-10-13"), insertedDates(p, "r1"))
    }

    @Test fun expandsTheFirstOfEveryMonth() {
        val p = plan(
            rules = listOf(testRule(rrule = "FREQ=MONTHLY;BYMONTHDAY=1")),
            versions = listOf(version("r1", 1, "FREQ=MONTHLY;BYMONTHDAY=1", "2026-01-01")),
        )
        assertEquals(listOf("2026-09-01", "2026-10-01"), insertedDates(p, "r1"))
    }

    @Test fun expandsTheLastFridayOfEveryMonth() {
        val rrule = "FREQ=MONTHLY;BYDAY=FR;BYSETPOS=-1"
        val p = plan(
            settings = testSettings(lookaheadDays = 45),
            rules = listOf(testRule(rrule = rrule)),
            versions = listOf(version("r1", 1, rrule, "2026-01-01")),
        )
        assertEquals(listOf("2026-09-25", "2026-10-30"), insertedDates(p, "r1"))
    }

    @Test fun skipsMonthsWithoutA31stRatherThanClamping() {
        val rrule = "FREQ=MONTHLY;BYMONTHDAY=31"
        val p = plan(
            settings = testSettings(lookbackDays = 200, lookaheadDays = 60),
            rules = listOf(testRule(rrule = rrule, dtstartDate = "2026-01-31", createdDate = "2026-01-31")),
            versions = listOf(version("r1", 1, rrule, "2026-01-31", "2026-01-31")),
        )
        val dates = insertedDates(p, "r1")
        assertEquals(listOf("2026-03-31", "2026-05-31", "2026-07-31", "2026-08-31", "2026-10-31"), dates)
        assertFalse(dates.any { it.startsWith("2026-02") })
    }

    @Test fun expandsWeekdaysOnly() {
        val rrule = "FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR"
        val p = plan(
            rules = listOf(testRule(rrule = rrule)),
            versions = listOf(version("r1", 1, rrule, "2026-01-01")),
        )
        val dates = insertedDates(p, "r1")
        assertTrue(dates.isNotEmpty())
        for (d in dates) {
            val dow = Dates.parseDate(d).dayOfWeek.value
            assertTrue(dow in 1..5)
        }
    }

    @Test fun honoursExdateAndExceptions() {
        val p = plan(
            rules = listOf(testRule(rrule = "FREQ=DAILY;EXDATE:20260915"), testRule(id = "r2")),
            versions = listOf(
                version("r1", 1, "FREQ=DAILY;EXDATE:20260915", "2026-01-01"),
                version("r2", 1, "FREQ=DAILY", "2026-01-01"),
            ),
            exceptions = listOf(RuleException(ruleId = "r2", date = "2026-09-16")),
        )
        assertFalse(insertedDates(p, "r1").contains("2026-09-15"))
        assertFalse(insertedDates(p, "r2").contains("2026-09-16"))
    }

    // ---- skip periods -------------------------------------------------------

    @Test fun materialisesSkipPeriodAsSkipped() {
        val p = plan(
            rules = listOf(testRule()), versions = DAILY,
            skipPeriods = listOf(skipPeriod("2026-09-10", "2026-09-12")),
        )
        val inSpan = p.toInsert.filter { it.scheduledDate in "2026-09-10".."2026-09-12" }
        assertEquals(3, inSpan.size)
        assertTrue(inSpan.all { it.status == OccurrenceStatus.SKIPPED })
    }

    @Test fun neverOverwritesACompletionMadeDuringASkipPeriod() {
        val doneOnHoliday = occurrence(
            id = "o-holiday", scheduledDate = "2026-09-11",
            status = OccurrenceStatus.DONE, completedAt = "2026-09-11T07:00:00.000Z",
        )
        val p = plan(
            rules = listOf(testRule()), versions = DAILY,
            skipPeriods = listOf(skipPeriod("2026-09-10", "2026-09-12")),
            occurrences = listOf(doneOnHoliday),
        )
        val touched = (p.toUpdate.map { it.id } + p.sweep.map { it.id })
        assertFalse(touched.contains("o-holiday"))
    }

    @Test fun appliesASkipPeriodCreatedAfterRowsMaterialised() {
        val p = plan(
            rules = listOf(testRule()), versions = DAILY,
            skipPeriods = listOf(skipPeriod("2026-09-19", "2026-09-21")),
            occurrences = listOf(occurrence(id = "o1", scheduledDate = "2026-09-20")),
        )
        assertTrue(p.toUpdate.contains(OccurrenceUpdate("o1", OccurrenceStatus.SKIPPED)))
    }

    // ---- sweeping and the day boundary --------------------------------------

    @Test fun marksElapsedUntouchedAsMissed() {
        val p = plan(
            rules = listOf(testRule()), versions = DAILY,
            occurrences = listOf(occurrence(id = "o1", scheduledDate = "2026-09-25")),
        )
        assertTrue(p.sweep.contains(SweepUpdate("o1", "r1", "2026-09-25", OccurrenceStatus.MISSED)))
    }

    @Test fun doesNotSweepTodaysOccurrence() {
        val p = plan(
            rules = listOf(testRule()), versions = DAILY,
            occurrences = listOf(occurrence(id = "o1", scheduledDate = TODAY)),
        )
        assertEquals(0, p.sweep.size)
    }

    @Test fun keepsLastNightOpenUntilRolloverNotMidnight() {
        val p = plan(
            rules = listOf(testRule()), versions = DAILY,
            occurrences = listOf(occurrence(id = "o1", scheduledDate = "2026-09-29")),
            now = Instant.parse("2026-09-30T02:00:00.000Z"),
        )
        assertEquals(0, p.sweep.size)
    }

    @Test fun sweepsYesterdayOnceRolloverPassed() {
        val p = plan(
            rules = listOf(testRule()), versions = DAILY,
            occurrences = listOf(occurrence(id = "o1", scheduledDate = "2026-09-29")),
            now = Instant.parse("2026-09-30T05:00:00.000Z"),
        )
        assertEquals(1, p.sweep.size)
    }

    @Test fun honoursANonDefaultRolloverTime() {
        val p = plan(
            settings = testSettings(dayRollover = "23:00"),
            rules = listOf(testRule()), versions = DAILY,
            occurrences = listOf(occurrence(id = "o1", scheduledDate = "2026-09-29")),
            now = Instant.parse("2026-09-29T23:30:00.000Z"),
        )
        assertEquals(0, p.sweep.size)
    }

    @Test fun materialisesAlreadyElapsedDirectlyAsMissed() {
        val p = plan(rules = listOf(testRule()), versions = DAILY)
        val past = p.toInsert.filter { it.scheduledDate < TODAY }
        assertTrue(past.isNotEmpty())
        assertTrue(past.all { it.status == OccurrenceStatus.MISSED })
    }

    // ---- invariants ----------------------------------------------------------

    @Test fun isIdempotent() {
        val rules = listOf(testRule())
        val stored = applyPlan(plan(rules = rules, versions = DAILY), emptyList(), ::newId)
        val second = plan(rules = rules, versions = DAILY, occurrences = stored)
        assertEquals(0, second.toInsert.size)
        assertEquals(0, second.toUpdate.size)
        assertEquals(0, second.toDelete.size)
        assertEquals(0, second.sweep.size)
    }

    @Test fun neverProposesRuleDateTwice() {
        val keys = plan(rules = listOf(testRule()), versions = DAILY)
            .toInsert.map { "${it.ruleId}|${it.scheduledDate}" }
        assertEquals(keys.size, keys.toSet().size)
    }

    @Test fun neverModifiesATerminalOccurrence() {
        val terminal = listOf(
            occurrence(id = "o0", scheduledDate = "2026-09-20", status = OccurrenceStatus.DONE, completedAt = "2026-09-20T07:00:00.000Z"),
            occurrence(id = "o1", scheduledDate = "2026-09-21", status = OccurrenceStatus.MISSED),
            occurrence(id = "o2", scheduledDate = "2026-09-22", status = OccurrenceStatus.SKIPPED),
        )
        val p = plan(rules = listOf(testRule()), versions = DAILY, occurrences = terminal)
        assertEquals(0, (p.toUpdate + p.sweep).size)
        assertEquals(0, p.toDelete.size)
    }

    @Test fun doesNotDependOnHostTimezone() {
        val original = TimeZone.getDefault()
        fun run(): String {
            TimeZone.setDefault(TimeZone.getTimeZone("Pacific/Kiritimati"))
            val a = plan(rules = listOf(testRule()), versions = DAILY)
                .toInsert.map { it.scheduledDate }.joinToString(",")
            TimeZone.setDefault(TimeZone.getTimeZone("America/Anchorage"))
            val b = plan(rules = listOf(testRule()), versions = DAILY)
                .toInsert.map { it.scheduledDate }.joinToString(",")
            assertEquals(a, b)
            return a
        }
        try {
            run()
        } finally {
            TimeZone.setDefault(original)
        }
    }

    @Test fun resolvesTodayFromConfiguredZoneNotHostZone() {
        val late = Instant.parse("2026-09-30T23:30:00.000Z") // already Oct 1 in Warsaw
        assertEquals(
            "2026-10-01",
            plan(settings = testSettings(timezone = "Europe/Warsaw"), rules = listOf(testRule()), versions = DAILY, now = late).today,
        )
        assertEquals("2026-09-30", plan(rules = listOf(testRule()), versions = DAILY, now = late).today)
    }

    @Test fun isolatesOneMalformedRuleFromTheRest() {
        val p = plan(
            rules = listOf(testRule(id = "r1"), testRule(id = "bad", title = "Broken")),
            versions = listOf(
                version("r1", 1, "FREQ=DAILY", "2026-01-01"),
                version("bad", 1, "NOT-A-RRULE", "2026-01-01"),
            ),
        )
        assertTrue(insertedDates(p, "r1").isNotEmpty())
        assertEquals(1, p.failedRules.size)
        assertEquals("bad", p.failedRules[0].ruleId)
    }

    @Test fun ignoresArchivedRules() {
        assertEquals(0, plan(rules = listOf(testRule(active = false)), versions = DAILY).toInsert.size)
    }

    @Test fun ignoresPausedRules() {
        assertEquals(
            0,
            plan(rules = listOf(testRule().copy(paused = true)), versions = DAILY).toInsert.size,
        )
    }

    // ---- schedule versioning: history must survive edits ---------------------

    @Test fun moneyTestDoesNotReinterpretPastOccurrencesWhenLoosened() {
        // Settled rows Feb–Jun 2026, as if the user had been using it for months.
        val historical = mutableListOf<Occurrence>()
        var n = 0
        var d = JLocalDate.of(2026, 2, 1)
        while (!d.isAfter(JLocalDate.of(2026, 6, 30))) {
            n++
            val dateStr = d.toString()
            historical.add(
                occurrence(
                    id = "hist-$n", scheduledDate = dateStr,
                    status = if (n % 3 == 0) OccurrenceStatus.MISSED else OccurrenceStatus.DONE,
                    completedAt = if (n % 3 == 0) null else "${dateStr}T07:00:00.000Z",
                ),
            )
            d = d.plusDays(1)
        }

        val p = plan(
            settings = testSettings(lookbackDays = 400, lookaheadDays = 60),
            rules = listOf(testRule()),
            versions = listOf(
                version("r1", 1, "FREQ=DAILY", "2026-01-01"),
                version("r1", 2, "FREQ=MONTHLY;BYMONTHDAY=1", "2026-04-01"),
            ),
            occurrences = historical,
        )

        val touched = (p.toUpdate.map { it.id } + p.sweep.map { it.id }).toSet()
        val deleted = p.toDelete.map { it.id }.toSet()
        for (occ in historical) {
            assertFalse(occ.id, touched.contains(occ.id))
            assertFalse(occ.id, deleted.contains(occ.id))
        }
        val inserted = p.toInsert.filter { it.scheduledDate >= "2026-04-01" }
        assertTrue(inserted.isNotEmpty())
        assertTrue(inserted.all { it.ruleVersion == 2 })
    }

    @Test fun attributesRowsBeforeAndAfterAnEditToTheirVersions() {
        val p = plan(
            rules = listOf(testRule()),
            versions = listOf(
                version("r1", 1, "FREQ=DAILY", "2026-01-01"),
                version("r1", 2, "FREQ=WEEKLY;BYDAY=MO", "2026-09-20"),
            ),
        )
        val before = p.toInsert.filter { it.scheduledDate < "2026-09-20" }
        val after = p.toInsert.filter { it.scheduledDate >= "2026-09-20" }
        assertTrue(before.isNotEmpty())
        assertTrue(before.all { it.ruleVersion == 1 })
        assertTrue(after.isNotEmpty())
        assertTrue(after.all { it.ruleVersion == 2 })
    }

    @Test fun dropsFutureRowsTheNewScheduleNoLongerIncludes() {
        val v1 = listOf(version("r1", 1, "FREQ=DAILY", "2026-01-01"))
        val stored = applyPlan(plan(rules = listOf(testRule()), versions = v1), emptyList(), ::newId)

        val p = plan(
            rules = listOf(testRule()),
            versions = listOf(
                version("r1", 1, "FREQ=DAILY", "2026-01-01"),
                version("r1", 2, "FREQ=WEEKLY;BYDAY=MO", TODAY),
            ),
            occurrences = stored,
        )
        val deleted = p.toDelete.map { it.scheduledDate }.toSet()
        assertTrue(deleted.isNotEmpty())
        for (dateStr in deleted) {
            assertTrue("$dateStr is in the future", dateStr > TODAY)
            assertNotEquals(1, Dates.parseDate(dateStr).dayOfWeek.value) // 1 = Monday
        }
        assertFalse(deleted.contains("2026-10-05"))
        assertFalse(deleted.contains("2026-10-12"))
    }

    @Test fun neutralisesPastPendingRowsTheNewScheduleDropped() {
        val p = plan(
            rules = listOf(testRule()),
            versions = listOf(
                version("r1", 1, "FREQ=DAILY", "2026-01-01"),
                version("r1", 2, "FREQ=MONTHLY;BYMONTHDAY=1", "2026-09-20"),
            ),
            occurrences = listOf(occurrence(id = "orphan", scheduledDate = "2026-09-25")),
        )
        assertTrue(
            p.toUpdate.contains(
                OccurrenceUpdate("orphan", OccurrenceStatus.SKIPPED, "schedule changed", notePresent = true),
            ),
        )
        assertEquals(0, p.toDelete.size)
    }

    // ---- recovery prompt ------------------------------------------------------

    @Test fun staysQuietForARuleCreatedToday() {
        val p = plan(rules = listOf(testRule(createdDate = TODAY)), versions = DAILY)
        assertNull(p.recoveryPrompt)
        assertEquals(listOf(TODAY), insertedDates(p, "r1").filter { it <= TODAY })
    }

    @Test fun doesNotFabricateHistoryBeforeCreation() {
        val p = plan(rules = listOf(testRule(createdDate = "2026-09-28")), versions = DAILY)
        val dates = insertedDates(p, "r1")
        assertEquals("2026-09-28", dates.first())
        assertEquals("2026-10-14", dates.last())
        assertFalse(dates.any { it < "2026-09-28" })
    }

    @Test fun offersAnOutAfterALongAbsence() {
        val p = plan(
            rules = listOf(testRule()), versions = DAILY,
            settings = testSettings(lookbackDays = 90),
        )
        assertNotNull(p.recoveryPrompt)
        assertTrue(p.recoveryPrompt!!.count >= 14)
        assertEquals("2026-07-02", p.recoveryPrompt!!.from)
        assertEquals("2026-09-29", p.recoveryPrompt!!.to)
    }

    // ---- window construction ---------------------------------------------------

    @Test fun honoursAsymmetricLookbackAndLookahead() {
        val p = plan(
            rules = listOf(testRule()), versions = DAILY,
            settings = testSettings(lookbackDays = 10, lookaheadDays = 5),
        )
        assertEquals("2026-09-20", p.window.from)
        assertEquals("2026-10-05", p.window.to)
        assertEquals(16, p.toInsert.size)
    }

    @Test fun toleratesAZeroLengthWindow() {
        val p = plan(
            rules = listOf(testRule()), versions = DAILY,
            settings = testSettings(lookbackDays = 0, lookaheadDays = 0),
        )
        assertEquals(listOf(TODAY), insertedDates(p, "r1"))
    }
}
