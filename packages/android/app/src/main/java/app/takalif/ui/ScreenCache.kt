package app.takalif.ui

import app.takalif.core.Occurrence
import app.takalif.core.PeriodReport
import app.takalif.core.Rule
import app.takalif.core.Settings
import app.takalif.core.SkipPeriod
import app.takalif.data.DaySnapshot

data class CachedOccurrences(
    val revision: Int,
    val occurrences: List<Occurrence>,
)

/**
 * In-memory screen cache owned by [TakalifViewModel]. The pager disposes pages
 * outside the viewport; keeping the last loaded rows here lets a screen render
 * its content immediately when revisited instead of flashing a spinner and
 * re-querying Room on every tab switch. Entries carry the ledger revision so
 * mutations refresh them in the background.
 */
class ScreenCache {
    var appRevision: Int = -1
    var appSettings: Settings? = null
    var appToday: String? = null
    var appRules: List<Rule>? = null
    var appSkipPeriods: List<SkipPeriod>? = null

    var todayCacheValid: Boolean = false
    var todayRequestKey: String? = null
    var todayLoadedRevision: Int = -1
    var todaySnapshot: DaySnapshot? = null
    var todaySettings: Settings? = null

    private val occurrencesByRange =
        object : LinkedHashMap<String, CachedOccurrences>(8, 0.75f, true) {
            override fun removeEldestEntry(
                eldest: MutableMap.MutableEntry<String, CachedOccurrences>?,
            ): Boolean = size > 8
        }

    private fun rangeKey(from: String, to: String): String = "$from|$to"

    fun cachedOccurrences(from: String, to: String, revision: Int): List<Occurrence>? =
        occurrencesByRange[rangeKey(from, to)]
            ?.takeIf { it.revision == revision }
            ?.occurrences

    /** Last known rows for a range, even from an older revision, for instant paints. */
    fun lastOccurrences(from: String, to: String): List<Occurrence>? =
        occurrencesByRange[rangeKey(from, to)]?.occurrences

    fun putOccurrences(from: String, to: String, revision: Int, occurrences: List<Occurrence>) {
        occurrencesByRange[rangeKey(from, to)] = CachedOccurrences(revision, occurrences)
    }

    var statsRevision: Int = -1
    var statsRange: StatsRange? = null
    var statsToday: String? = null
    var statsReport: PeriodReport? = null

    fun setShared(
        revision: Int,
        settings: Settings,
        today: String,
        rules: List<Rule>,
        skipPeriods: List<SkipPeriod>,
    ) {
        appRevision = revision
        appSettings = settings
        appToday = today
        appRules = rules
        appSkipPeriods = skipPeriods
    }
}
