package app.takalif.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import app.takalif.core.Dates
import app.takalif.core.Rule
import app.takalif.core.Settings
import app.takalif.core.SkipPeriod
import app.takalif.data.TakalifRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** App-shell state shared across screens, preloaded once and refreshed on mutation. */
data class AppUiState(
    val ready: Boolean = false,
    val settings: Settings? = null,
    val today: String? = null,
    val skipPeriods: List<SkipPeriod> = emptyList(),
    val rules: List<Rule> = emptyList(),
    val revision: Int = 0,
)

class TakalifViewModel(val repo: TakalifRepository) : ViewModel() {

    private val _state = MutableStateFlow(AppUiState())
    val state: StateFlow<AppUiState> = _state.asStateFlow()

    /** Cross-tab cache so pager page disposal does not reload data on every switch. */
    val screenCache = ScreenCache()

    private var started = false
    private var refreshJob: Job? = null

    /**
     * Ensures first-launch settings then preloads the state every screen needs.
     * Safe to call again after recomposition/configuration changes; the
     * ViewModel survives them and keeps the loaded state.
     */
    suspend fun start(deviceTimeZone: String, weekStartsOn: WeekStart = WeekStart.MONDAY) {
        if (started) return
        started = true
        try {
            repo.ensureFirstLaunchSettings(deviceTimeZone)
            val shared = loadShared()
            val weekFrom = weekStart(shared.today, weekStartsOn.firstDay)
            val weekTo = Dates.addDays(weekFrom, 6)
            val statsFrom = Dates.addDays(shared.today, -StatsRange.MONTH.spanDays)
            val (day, week, stats) = coroutineScope {
                val dayAsync = async { repo.day(shared.today) }
                val weekAsync = async { repo.occurrences(weekFrom, weekTo) }
                val statsAsync = async { repo.buildPeriodReport(statsFrom, shared.today) }
                Triple(dayAsync.await(), weekAsync.await(), statsAsync.await())
            }
            screenCache.setShared(
                revision = 0,
                settings = shared.settings,
                today = shared.today,
                rules = shared.rules,
                skipPeriods = shared.skipPeriods,
            )
            screenCache.todayCacheValid = true
            screenCache.todayRequestKey = null
            screenCache.todayLoadedRevision = 0
            screenCache.todaySnapshot = day
            screenCache.todaySettings = shared.settings
            screenCache.putOccurrences(weekFrom, weekTo, 0, week)
            screenCache.statsRevision = 0
            screenCache.statsRange = StatsRange.MONTH
            screenCache.statsToday = shared.today
            screenCache.statsReport = stats
            _state.update {
                it.copy(
                    ready = true,
                    settings = shared.settings,
                    today = shared.today,
                    skipPeriods = shared.skipPeriods,
                    rules = shared.rules,
                )
            }
        } catch (e: Exception) {
            started = false
            throw e
        }
    }

    /** Called once per mutation: bump revision immediately, refresh shared state off the caller. */
    fun onMutated() {
        _state.update { it.copy(revision = it.revision + 1) }
        val revision = _state.value.revision
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            runCatching { loadShared() }.onSuccess { shared ->
                screenCache.setShared(
                    revision = revision,
                    settings = shared.settings,
                    today = shared.today,
                    rules = shared.rules,
                    skipPeriods = shared.skipPeriods,
                )
                _state.update {
                    it.copy(
                        settings = shared.settings,
                        today = shared.today,
                        skipPeriods = shared.skipPeriods,
                        rules = shared.rules,
                    )
                }
            }
        }
    }

    private data class Shared(
        val settings: Settings,
        val today: String,
        val skipPeriods: List<SkipPeriod>,
        val rules: List<Rule>,
    )

    private suspend fun loadShared(): Shared = coroutineScope {
        val settings = async { repo.settings() }
        val today = async { repo.today() }
        val skipPeriods = async { repo.skipPeriods() }
        val rules = async { repo.rules(includeArchived = true) }
        Shared(settings.await(), today.await(), skipPeriods.await(), rules.await())
    }

    class Factory(private val repo: TakalifRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass.isAssignableFrom(TakalifViewModel::class.java)) {
                "Unknown ViewModel class: ${modelClass.name}"
            }
            return TakalifViewModel(repo) as T
        }
    }
}
