package app.takalif.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteItem
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.takalif.R
import app.takalif.core.CalendarKind
import app.takalif.core.Rule
import app.takalif.notifications.ReminderScheduler
import app.takalif.widget.TodayWidget
import androidx.glance.appwidget.updateAll
import androidx.annotation.StringRes
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Tab(@param:StringRes val labelRes: Int, val icon: ImageVector) {
    TODAY(R.string.tab_today, Icons.Default.Check),
    CALENDAR(R.string.tab_calendar, Icons.Default.DateRange),
    TASKS(R.string.tab_tasks, Icons.AutoMirrored.Filled.List),
    STATS(R.string.tab_stats, Icons.Default.Star),
    SETTINGS(R.string.tab_settings, Icons.Default.Settings),
}

/**
 * The whole app: five swipeable pages over the on-device repository, wrapped
 * in an adaptive Material navigation suite (bottom bar on phones, rail on
 * wide screens). At >=840dp Stats becomes a list-detail layout instead of a
 * full-screen detail overlay. A task form opens as a full-screen overlay
 * directly from Today or Tasks.
 */
@Composable
fun TakalifApp(
    viewModel: TakalifViewModel,
    deviceTimeZone: String = ZoneId.systemDefault().id,
    initialDate: String? = null,
    onDateConsumed: () -> Unit = {},
    dynamicColor: Boolean = false,
    onDynamicColorChange: (Boolean) -> Unit = {},
    weekStartsOn: WeekStart = WeekStart.MONDAY,
    onWeekStartsOnChange: (WeekStart) -> Unit = {},
    language: AppLanguage = AppLanguage.SYSTEM,
    onLanguageChange: (AppLanguage) -> Unit = {},
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current.applicationContext

    LaunchedEffect(Unit) {
        viewModel.start(deviceTimeZone, weekStartsOn)
    }

    val loaded = state.ready && state.settings != null && state.today != null
    if (!loaded) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    val scope = rememberCoroutineScope()
    val pagerState = rememberPagerState(pageCount = { Tab.entries.size })
    var selectedTab by remember { mutableIntStateOf(0) }
    val saveableStateHolder = rememberSaveableStateHolder()
    val snackbarHostState = remember { SnackbarHostState() }
    val view = LocalView.current
    var todayDate by rememberSaveable { mutableStateOf<String?>(null) }

    // One haptic per settled tab change: nav taps fire it immediately and
    // remember their target so the settle effect does not repeat it; swipes
    // fire it once when the pager settles (a cancelled drag fires none).
    val hapticGate = remember(view) {
        TabHapticGate(initialPage = pagerState.settledPage) { view.performTickHaptic() }
    }
    val pagerJob = remember { arrayOfNulls<Job>(1) }
    val goToTab: (Int) -> Unit = { index ->
        if (pagerState.settledPage != index || pagerState.isScrollInProgress) {
            hapticGate.tickForNavigation(index)
            selectedTab = index
            pagerJob[0]?.cancel()
            pagerJob[0] = scope.launch {
                pagerState.animateScrollToPage(
                    page = index,
                    animationSpec = tween(
                        durationMillis = 240,
                        easing = FastOutSlowInEasing,
                    ),
                )
            }
        }
    }
    LaunchedEffect(pagerState.settledPage) {
        val page = pagerState.settledPage
        selectedTab = page
        hapticGate.onSettled(page)
    }

    // Full-screen task form destination (New, template or Edit), shared by Today and Tasks.
    var formOpen by rememberSaveable { mutableStateOf(false) }
    var editingRuleId by rememberSaveable { mutableStateOf<String?>(null) }
    var templateId by rememberSaveable { mutableStateOf<String?>(null) }
    var detailRuleId by rememberSaveable { mutableStateOf<String?>(null) }
    val editingRule: Rule? = editingRuleId?.let { id -> state.rules.firstOrNull { it.id == id } }
    val formTemplate: QuickTaskTemplate? = templateId?.let { id ->
        QUICK_TASK_TEMPLATES.firstOrNull { it.id == id }
    }
    val openNewTask: () -> Unit = {
        editingRuleId = null
        templateId = null
        formOpen = true
    }
    val openTemplateTask: (QuickTaskTemplate) -> Unit = { template ->
        editingRuleId = null
        templateId = template.id
        formOpen = true
    }
    val openEditTask: (Rule) -> Unit = { rule ->
        templateId = null
        editingRuleId = rule.id
        formOpen = true
    }
    val closeForm: () -> Unit = {
        formOpen = false
        editingRuleId = null
        templateId = null
    }
    val detailRule: Rule? = detailRuleId?.let { id -> state.rules.firstOrNull { it.id == id } }

    // If the rule being viewed disappeared (e.g. restore replaced the dataset),
    // close the detail screen instead of leaving a stale overlay.
    LaunchedEffect(detailRuleId, state.rules, detailRule) {
        if (detailRuleId != null && detailRule == null) {
            detailRuleId = null
        }
    }

    // If the rule being edited disappeared (e.g. restore replaced the dataset),
    // close the stale form instead of opening a blank create form.
    LaunchedEffect(formOpen, editingRuleId, state.rules) {
        if (formOpen && editingRuleId != null && editingRule == null) {
            closeForm()
        }
    }

    // A reminder notification tap deep-links to that occurrence's day on Today.
    LaunchedEffect(initialDate) {
        if (initialDate != null) {
            todayDate = initialDate
            pagerJob[0]?.cancel()
            selectedTab = Tab.TODAY.ordinal
            hapticGate.onSettled(Tab.TODAY.ordinal)
            pagerState.scrollToPage(Tab.TODAY.ordinal)
            onDateConsumed()
        }
    }

    // Reschedule local reminder alarms and refresh the home-screen widget on
    // start and after any mutation. Alarm scheduling and Room reads stay off
    // the main thread so tab content stays responsive.
    LaunchedEffect(state.ready, state.revision) {
        if (state.ready) {
            withContext(Dispatchers.IO) {
                runCatching { ReminderScheduler.refresh(context, viewModel.repo) }
            }
            runCatching { TodayWidget().updateAll(context) }
        }
    }

    // System back from a secondary page returns to Today before leaving.
    BackHandler(
        enabled = !formOpen && detailRuleId == null && selectedTab != Tab.TODAY.ordinal,
    ) {
        goToTab(Tab.TODAY.ordinal)
    }

    val onMutated: () -> Unit = { viewModel.onMutated() }
    val revision = state.revision

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val expanded = maxWidth >= 840.dp
        val layoutType = when {
            maxWidth >= 840.dp -> NavigationSuiteType.WideNavigationRailExpanded
            maxWidth >= 600.dp -> NavigationSuiteType.WideNavigationRailCollapsed
            else -> NavigationSuiteType.ShortNavigationBarCompact
        }
        val showNavigation = !formOpen && !(detailRuleId != null && !expanded)
        val navigationType = if (showNavigation) layoutType else NavigationSuiteType.None

        NavigationSuiteScaffold(
            navigationSuiteType = navigationType,
            navigationItems = {
                if (showNavigation) {
                    Tab.entries.forEachIndexed { index, item ->
                        NavigationSuiteItem(
                            selected = selectedTab == index,
                            onClick = {
                                if (index != Tab.STATS.ordinal) detailRuleId = null
                                goToTab(index)
                            },
                            icon = { Icon(item.icon, contentDescription = null) },
                            label = { Text(stringResource(item.labelRes)) },
                            navigationSuiteType = navigationType,
                            modifier = Modifier.testTag("nav-${item.name.lowercase()}"),
                        )
                    }
                }
            },
            modifier = Modifier.fillMaxSize(),
        ) {
            Scaffold(
                modifier = Modifier.fillMaxSize(),
                snackbarHost = { SnackbarHost(snackbarHostState) },
                floatingActionButton = {
                    if (
                        !formOpen &&
                        detailRuleId == null &&
                        selectedTab == Tab.TODAY.ordinal
                    ) {
                        FloatingActionButton(onClick = openNewTask) {
                            Icon(
                                Icons.Default.Add,
                                contentDescription = stringResource(R.string.today_new_task),
                            )
                        }
                    }
                },
            ) { padding ->
                Box(Modifier.fillMaxSize().padding(padding)) {
                    Row(Modifier.fillMaxSize()) {
                        Box(Modifier.weight(1f).fillMaxHeight()) {
                            HorizontalPager(
                                state = pagerState,
                                modifier = Modifier.fillMaxSize(),
                                userScrollEnabled = !formOpen && detailRuleId == null,
                                beyondViewportPageCount = 1,
                            ) { page ->
                                saveableStateHolder.SaveableStateProvider(Tab.entries[page].name) {
                                    when (Tab.entries[page]) {
                                        Tab.TODAY -> TodayScreen(
                                            repo = viewModel.repo,
                                            refreshToken = revision,
                                            date = todayDate,
                                            onDateChange = { todayDate = it },
                                            onMutated = onMutated,
                                            onNewTask = openNewTask,
                                            onCreateFromTemplate = openTemplateTask,
                                            snackbarHostState = snackbarHostState,
                                            weekStartsOn = weekStartsOn,
                                            defaultCalendar = state.settings?.defaultCalendar ?: CalendarKind.GREGORIAN,
                                            cache = viewModel.screenCache,
                                        )
                                        Tab.CALENDAR -> CalendarScreen(
                                            repo = viewModel.repo,
                                            refreshToken = revision,
                                            onSelectDate = { date ->
                                                todayDate = date
                                                goToTab(Tab.TODAY.ordinal)
                                            },
                                            weekStartsOn = weekStartsOn,
                                            cache = viewModel.screenCache,
                                        )
                                        Tab.TASKS -> TasksScreen(
                                            repo = viewModel.repo,
                                            refreshToken = revision,
                                            onMutated = onMutated,
                                            onNewTask = openNewTask,
                                            onEditRule = openEditTask,
                                            defaultCalendar = state.settings?.defaultCalendar ?: CalendarKind.GREGORIAN,
                                            cache = viewModel.screenCache,
                                        )
                                        Tab.STATS -> StatsScreen(
                                            repo = viewModel.repo,
                                            refreshToken = revision,
                                            onOpenRule = { detailRuleId = it },
                                            cache = viewModel.screenCache,
                                        )
                                        Tab.SETTINGS -> SettingsScreen(
                                            repo = viewModel.repo,
                                            refreshToken = revision,
                                            onMutated = onMutated,
                                            initialSettings = state.settings,
                                            initialSkipPeriods = state.skipPeriods,
                                            onLeave = {
                                                goToTab(Tab.TODAY.ordinal)
                                            },
                                            dynamicColor = dynamicColor,
                                            onDynamicColorChange = onDynamicColorChange,
                                            weekStartsOn = weekStartsOn,
                                            onWeekStartsOnChange = onWeekStartsOnChange,
                                            language = language,
                                            onLanguageChange = onLanguageChange,
                                        )
                                    }
                                }
                            }
                        }
                        if (expanded && detailRuleId != null) {
                            Surface(Modifier.weight(1.15f).fillMaxHeight()) {
                                RuleDetailScreen(
                                    repo = viewModel.repo,
                                    ruleId = detailRuleId!!,
                                    refreshToken = revision,
                                    onBack = { detailRuleId = null },
                                    showBackButton = false,
                                    weekStartsOn = weekStartsOn,
                                )
                            }
                        }
                    }

                    if (formOpen) {
                        // Covers the pager and blocks touches/drags from reaching the
                        // page underneath while the focused task form is open.
                        Surface(Modifier.fillMaxSize()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .pointerInput(Unit) {
                                        awaitPointerEventScope {
                                            while (true) {
                                                awaitPointerEvent()
                                            }
                                        }
                                    },
                            ) {
                                TaskFormScreen(
                                    repo = viewModel.repo,
                                    rule = editingRule,
                                    today = state.today.orEmpty(),
                                    defaultCalendar = state.settings?.defaultCalendar ?: CalendarKind.GREGORIAN,
                                    template = formTemplate,
                                    onSaved = {
                                        closeForm()
                                        viewModel.onMutated()
                                        scope.launch {
                                            snackbarHostState.showSnackbar(context.getString(R.string.task_saved))
                                        }
                                    },
                                    onCancel = closeForm,
                                )
                            }
                        }
                    } else if (!expanded && detailRuleId != null) {
                        Surface(Modifier.fillMaxSize()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .pointerInput(Unit) {
                                        awaitPointerEventScope {
                                            while (true) {
                                                awaitPointerEvent()
                                            }
                                        }
                                    },
                            ) {
                                RuleDetailScreen(
                                    repo = viewModel.repo,
                                    ruleId = detailRuleId!!,
                                    refreshToken = revision,
                                    onBack = { detailRuleId = null },
                                    weekStartsOn = weekStartsOn,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
