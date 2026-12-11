package com.chow.pomegranate.ui.screen.feature

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.staggeredgrid.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.result.ResultEffect
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.chow.pomegranate.Res
import com.chow.pomegranate.course_result_line
import com.chow.pomegranate.i18n.academicError
import com.chow.pomegranate.quota_remaining
import com.chow.pomegranate.confirm_drop_course
import com.chow.pomegranate.confirm_drop_multiple_courses
import com.chow.pomegranate.course_count
import com.chow.pomegranate.course_drop_history
import com.chow.pomegranate.course_selection
import com.chow.pomegranate.courses_load_failed
import com.chow.pomegranate.credits
import com.chow.pomegranate.cross_major_courses
import com.chow.pomegranate.cross_year_courses
import com.chow.pomegranate.date_range
import com.chow.pomegranate.drop_course
import com.chow.pomegranate.drop_courses_failed
import com.chow.pomegranate.drop_courses_warning
import com.chow.pomegranate.drop_selected_courses
import com.chow.pomegranate.dropping_courses
import com.chow.pomegranate.elective_courses
import com.chow.pomegranate.favorite_history
import com.chow.pomegranate.favorites
import com.chow.pomegranate.filter_courses
import com.chow.pomegranate.foundation_and_required_courses
import com.chow.pomegranate.general_education_courses
import com.chow.pomegranate.i18n.LocalAppLanguage
import com.chow.pomegranate.i18n.text
import com.chow.pomegranate.important_notes
import com.chow.pomegranate.keep_courses
import com.chow.pomegranate.load_again
import com.chow.pomegranate.lottery_round_hint
import com.chow.pomegranate.major_plan_courses
import com.chow.pomegranate.no_favorite_courses
import com.chow.pomegranate.no_matching_courses
import com.chow.pomegranate.no_matching_favorite_courses
import com.chow.pomegranate.no_matching_registered_courses
import com.chow.pomegranate.no_registered_courses
import com.chow.pomegranate.otp_deselect_all
import com.chow.pomegranate.otp_save_failed
import com.chow.pomegranate.otp_select_all
import com.chow.pomegranate.rank_course_preferences
import com.chow.pomegranate.refresh
import com.chow.pomegranate.register_selected_courses
import com.chow.pomegranate.registration_instructions
import com.chow.pomegranate.registration_open_time
import com.chow.pomegranate.registration_round
import com.chow.pomegranate.repository.*
import com.chow.pomegranate.repository.credit
import com.chow.pomegranate.repository.fields
import com.chow.pomegranate.retry
import com.chow.pomegranate.search_course_or_instructor
import com.chow.pomegranate.search_favorite_courses
import com.chow.pomegranate.search_registered_courses
import com.chow.pomegranate.search_name_or_instructor
import com.chow.pomegranate.select_course
import com.chow.pomegranate.select_courses_to_drop
import com.chow.pomegranate.select_courses_to_register
import com.chow.pomegranate.selected_course_count
import com.chow.pomegranate.selected_courses
import com.chow.pomegranate.semester
import com.chow.pomegranate.service.academic.affairs.model.*
import com.chow.pomegranate.service.foundation.Campus
import com.chow.pomegranate.set_selected_course_preferences
import com.chow.pomegranate.submit_preferences
import com.chow.pomegranate.submitting_courses_compact
import com.chow.pomegranate.timetable
import com.chow.pomegranate.ui.component.*
import com.chow.pomegranate.ui.navigation.LocalBackStack
import com.chow.pomegranate.ui.screen.login.LoginRoute
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@Serializable
enum class CourseOperation { Select, Drop }

@Serializable
data class CourseOperationRoute(
    val operation: CourseOperation, val courseId: String, val courseName: String,
    val category: String = CourseSelectCategory.General.name, val summary: String = "",
    val items: List<CourseCartItem> = emptyList(), val ownerKey: String = ""
) : NavKey

@Serializable
data class CourseInstructionsRoute(val section: StudySection) : NavKey

private enum class CourseSelectionTab(val label: StringResource) {
    Favorites(Res.string.favorites), Select(Res.string.select_course), Selected(Res.string.selected_courses),
    Timetable(Res.string.timetable), Credits(Res.string.credits), DropLogs(Res.string.course_drop_history)
}

internal val CourseSelectCategory.label: StringResource
    get() = when (this) {
        CourseSelectCategory.Basic -> Res.string.foundation_and_required_courses
        CourseSelectCategory.Optional -> Res.string.elective_courses
        CourseSelectCategory.General -> Res.string.general_education_courses
        CourseSelectCategory.Professional -> Res.string.major_plan_courses
        CourseSelectCategory.CrossGrade -> Res.string.cross_year_courses
        CourseSelectCategory.Interprofessional -> Res.string.cross_major_courses
    }

private val CourseSelectCategory.rawLabel: String
    get() = when (this) {
        CourseSelectCategory.Basic -> "基础与必修课"
        CourseSelectCategory.Optional -> "选修课"
        CourseSelectCategory.General -> "通识课"
        CourseSelectCategory.Professional -> "专业计划课"
        CourseSelectCategory.CrossGrade -> "跨年级"
        CourseSelectCategory.Interprofessional -> "跨专业"
    }

@Composable
internal fun CourseSelectionScreen(viewModel: CourseSelectionViewModel = koinViewModel()) {
    val language = LocalAppLanguage.current
    val backStack = LocalBackStack.current
    val state by viewModel.uiState.collectAsState()
    val refreshing by viewModel.isRefreshing.collectAsState()
    val operationNotice by viewModel.operationNotice.collectAsState()
    val snackbar = LocalSnackbarHostState.current
    val fallbackScope = rememberCoroutineScope()
    val feedbackScope = LocalAppCoroutineScope.current ?: fallbackScope
    val workspace = viewModel.workspace
    val work by workspace.state.collectAsState()
    val pager =
        rememberPagerState(initialPage = CourseSelectionTab.Select.ordinal) { CourseSelectionTab.entries.size }
    var favoriteQuery by rememberSaveable { mutableStateOf("") }
    var selectedQuery by rememberSaveable { mutableStateOf("") }
    var logQuery by rememberSaveable { mutableStateOf("") }
    var isSelecting by rememberSaveable { mutableStateOf(false) }
    val favoriteGridState = rememberLazyStaggeredGridState()
    val tab = CourseSelectionTab.entries[pager.currentPage]
    var query by rememberSaveable { mutableStateOf("") }
    val current = state as? CourseSelectionUiState.Success
    val categoryPager = rememberPagerState(
        initialPage = (current?.category ?: CourseSelectCategory.General).ordinal,
    ) { CourseSelectCategory.entries.size }
    // 分页会释放屏幕外的内容。列表位置跟随分类和有效查询，不能放在分页内容里。
    val categoryGrids = CourseSelectCategory.entries.map { category ->
        key(work.key, category, query, current?.filtersFor(category)) { rememberLazyStaggeredGridState() }
    }
    val tabAlpha = remember { Animatable(1f) }
    val categoryAlpha = remember { Animatable(1f) }
    fun selectPage(state: PagerState, index: Int, alpha: Animatable<Float, *>) {
        if (index == state.currentPage && !state.isScrollInProgress) return
        state.requestScrollToPage(index)
        fallbackScope.launch {
            alpha.snapTo(.55f)
            alpha.animateTo(1f, tween(180))
        }
    }

    val searchGridState = categoryGrids[categoryPager.currentPage]
    val selectedGridState = rememberLazyStaggeredGridState()
    val infoState = rememberLazyGridState()
    val logState = rememberLazyGridState()
    val drop = tab == CourseSelectionTab.Selected
    val batchEnabled = tab == CourseSelectionTab.Favorites || drop
    val pending = if (drop) work.pendingDrop else work.pendingSelect
    val batchItems = if (work.expired) emptyList() else when (tab) {
        CourseSelectionTab.Favorites -> work.favorites.filter { it.matches(favoriteQuery) }
            .map { (course, category) ->
                course.copy(
                    isSelected = work.selectionOverrides[course.id]
                        ?: (course.isSelected || course.id in work.selectedIds || work.submittedPreferences.containsKey(
                            "${course.courseId}:${course.id}"
                        ))
                )
                    .record(
                        CourseSelectCategory.valueOf(category),
                        work.preferenceMode
                    ).detail.let { detail -> detail.copy(action = detail.action?.copy(ownerKey = work.key)) }
            }.filter { it.action?.drop == false }.mapNotNull { it.cartItem() }

        CourseSelectionTab.Selected -> current?.overview?.selectedCourses.orEmpty()
            .filter { it.matches(selectedQuery) }
            .mapNotNull {
                it.record().detail.let { detail ->
                    detail.copy(
                        action = detail.action?.copy(
                            ownerKey = work.key
                        )
                    ).cartItem()
                }
            }

        else -> emptyList()
    }
    val allSelected =
        batchItems.isNotEmpty() && batchItems.all { c -> pending.any { it.id == c.id } }

    fun finishSelection() {
        if (work.running) return
        isSelecting = false
        workspace.clearPending(drop)
    }

    fun beginSelection(item: CourseCartItem? = null) {
        if (work.running || work.expired) return
        if (backStack.lastOrNull().studyDetailRoute() != null) backStack.removeLastOrNull()
        if (!isSelecting) workspace.clearPending(drop)
        isSelecting = true
        item?.let { workspace.togglePending(it, drop) }
    }
    NavigationBackHandler(
        state = rememberNavigationEventState(currentInfo = NavigationEventInfo.None),
        isBackEnabled = isSelecting && backStack.lastOrNull() == CourseSelectionRoute,
        onBackCompleted = { finishSelection() })
    var selectionPage by rememberSaveable { mutableIntStateOf(pager.settledPage) }
    var selectionOwner by rememberSaveable { mutableStateOf(work.key) }
    LaunchedEffect(pager.settledPage, work.key) {
        if (selectionPage != pager.settledPage || selectionOwner != work.key) {
            isSelecting = false
            workspace.clearPending(false)
            workspace.clearPending(true)
        }
        selectionPage = pager.settledPage
        selectionOwner = work.key
    }
    LaunchedEffect(work.report, work.running) {
        if (!work.running && work.report != null && pending.isEmpty()) isSelecting = false
    }
    ResultEffect<CourseFilterSelection> { selection ->
        val previous = viewModel.uiState.value as? CourseSelectionUiState.Success
        if (previous?.category == selection.category && previous.filters != selection.filters) {
            viewModel.search(query, selection.category, selection.filters)
            if (backStack.lastOrNull().studyDetailRoute() != null) backStack.removeLastOrNull()
        }
    }
    LaunchedEffect(categoryPager.settledPage, current != null, refreshing) {
        val category = CourseSelectCategory.entries[categoryPager.settledPage]
        if (current != null && !refreshing && category != current.category) {
            if (backStack.lastOrNull().studyDetailRoute() != null) backStack.removeLastOrNull()
            viewModel.search(query, category)
        }
    }
    LaunchedEffect(operationNotice, backStack.lastOrNull(), refreshing) {
        operationNotice?.let {
            if (backStack.lastOrNull() == CourseSelectionRoute && !refreshing) {
                viewModel.consumeOperationNotice()
                viewModel.refresh()

            }
        }
    }
    LaunchedEffect(work.key) {
        while (true) {
            workspace.refreshExpiry(); delay(60_000)
        }
    }
    LaunchedEffect(work.preferenceMode, work.key) {
        val value = viewModel.uiState.value as? CourseSelectionUiState.Success
        if (work.preferenceMode && value != null && value.filters.filterFull) viewModel.search(
            query,
            filters = value.filters.copy(filterFull = false)
        )
    }
    LaunchedEffect(query, current?.query, refreshing) {
        if (current == null || current.query == query || refreshing) return@LaunchedEffect
        delay(400)
        viewModel.search(query)
    }
    LaunchedEffect(
        query, current?.query, pager.settledPage, current?.searchResults?.size, current?.hasMore,
        searchGridState, categoryPager.isScrollInProgress, current?.category,
        current?.isSearching, current?.appendError, refreshing,
    ) {
        if (pager.settledPage != CourseSelectionTab.Select.ordinal || current?.query != query) return@LaunchedEffect
        if (categoryPager.isScrollInProgress || categoryPager.currentPage != current.category.ordinal) return@LaunchedEffect
        snapshotFlow {
            searchGridState.layoutInfo.let {
                (it.visibleItemsInfo.lastOrNull()?.index ?: -1) to it.totalItemsCount
            }
        }
            .collect { (last, total) ->
                val value = viewModel.uiState.value as? CourseSelectionUiState.Success
                if (total > 0 && last >= total - 5 && value?.hasMore == true && !value.isSearching && !value.appendError && !refreshing)
                    viewModel.search(query, append = true)
            }
    }
    var settledTab by rememberSaveable { mutableIntStateOf(pager.settledPage) }
    LaunchedEffect(pager.settledPage) {
        if (settledTab != pager.settledPage && backStack.lastOrNull()
                .studyDetailRoute() != null
        ) backStack.removeLastOrNull()
        settledTab = pager.settledPage
    }
    LaunchedEffect(
        pager.settledPage,
        current?.overview?.entrance?.id
    ) { if (pager.settledPage == CourseSelectionTab.DropLogs.ordinal) viewModel.loadLogs() }
    LaunchedEffect(pager.settledPage, current?.overview?.entrance?.id, current?.timetable == null) {
        if (pager.settledPage == CourseSelectionTab.Timetable.ordinal) viewModel.loadTimetable()
    }
    LaunchedEffect(current?.notice) {
        if (current?.notice != null) {
            viewModel.consumeNotice()
            feedbackScope.launch { snackbar.showSnackbar(language.text(Res.string.courses_load_failed)) }
        }
    }
    Scaffold(
        topBar = {
            PomTopAppBar(
                title = {
                    Text(
                        if (isSelecting) if (work.running) stringResource(
                            Res.string.submitting_courses_compact,
                            work.completed,
                            work.total
                        ) else stringResource(
                            Res.string.selected_course_count,
                            pending.size
                        ) else stringResource(Res.string.course_selection)
                    )
                },
                navigationIcon = { BackIconButton(onClick = { if (isSelecting) finishSelection() else backStack.removeLastOrNull() }) },
                actions = {
                    if (isSelecting) {
                        TextButton(
                            enabled = !work.running && batchItems.isNotEmpty(),
                            onClick = {
                                batchItems.forEach { item ->
                                    if (allSelected || pending.none { it.id == item.id }) workspace.togglePending(
                                        item,
                                        drop
                                    )
                                }
                            }) {
                            Text(
                                if (allSelected) stringResource(Res.string.otp_deselect_all) else stringResource(
                                    Res.string.otp_select_all
                                )
                            )
                        }
                        val pendingCount = stringResource(Res.string.course_count, pending.size)
                        IconButton(
                            enabled = pending.isNotEmpty() && !work.running && !work.expired,
                            onClick = {
                                if (drop) backStack.add(
                                    CourseOperationRoute(
                                        CourseOperation.Drop,
                                        "batch",
                                        pendingCount,
                                        items = pending,
                                        ownerKey = work.key
                                    )
                                )
                                else if (work.preferenceMode) backStack.add(
                                    CourseBasketRoute(
                                        false,
                                        work.key
                                    )
                                )
                                else submitCourseBasket(
                                    workspace,
                                    pending,
                                    feedbackScope,
                                    snackbar,
                                    language,
                                )
                            }) {
                            Icon(
                                if (drop) Icons.Rounded.Delete else Icons.Rounded.Done,
                                if (drop) stringResource(Res.string.drop_selected_courses) else if (work.preferenceMode) stringResource(
                                    Res.string.set_selected_course_preferences
                                ) else stringResource(Res.string.register_selected_courses),
                                tint = if (drop && pending.isNotEmpty()) MaterialTheme.colorScheme.error else LocalContentColor.current
                            )
                        }
                    } else {
                        if (batchEnabled) IconButton(
                            enabled = batchItems.isNotEmpty() && !work.running,
                            onClick = { beginSelection() }) {
                            Icon(
                                Icons.Rounded.Checklist,
                                if (drop) stringResource(Res.string.select_courses_to_drop) else stringResource(
                                    Res.string.select_courses_to_register
                                )
                            )
                        }
                        current?.let { value ->
                            val instructions = StudySection(
                                "", fields(
                                    stringResource(Res.string.registration_round) to value.overview.entrance.name,
                                    stringResource(Res.string.semester) to value.overview.entrance.semester.toString(),
                                    stringResource(Res.string.registration_open_time) to stringResource(
                                        Res.string.date_range,
                                        value.overview.entrance.startTime,
                                        value.overview.entrance.endTime
                                    ),
                                    stringResource(Res.string.important_notes) to value.overview.credits.note
                                )
                            )
                            IconButton(onClick = {
                                backStack.add(
                                    CourseInstructionsRoute(
                                        instructions
                                    )
                                )
                            }) {
                                Icon(
                                    Icons.Outlined.Info,
                                    stringResource(Res.string.registration_instructions)
                                )
                            }
                        }
                        IconButton(onClick = viewModel::refresh) {
                            Icon(
                                Icons.Rounded.Refresh,
                                stringResource(Res.string.refresh)
                            )
                        }
                    }
                },
                footer = {
                    if (current != null) {
                        CourseTabStrip(
                            count = CourseSelectionTab.entries.size,
                            selected = pager.currentPage,
                            modifier = Modifier.align(Alignment.CenterHorizontally).widthIn(max = 560.dp),
                        ) { index, active ->
                            Box(contentAlignment = Alignment.BottomCenter) {
                                Tab(
                                    selected = active,
                                    onClick = { selectPage(pager, index, tabAlpha) },
                                    modifier = Modifier.widthIn(min = 90.dp),
                                    selectedContentColor = MaterialTheme.colorScheme.primary,
                                    unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    text = {
                                        Text(
                                            stringResource(CourseSelectionTab.entries[index].label),
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                        )
                                    },
                                )
                                if (active) TabRowDefaults.PrimaryIndicator()
                            }
                        }
                        if (tab != CourseSelectionTab.Timetable && tab != CourseSelectionTab.Credits) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                        if (tab == CourseSelectionTab.Select) {
                            Column(
                                Modifier.padding(top = 10.dp)
                            ) {
                                Row(
                                    Modifier.padding(horizontal = 16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    StudySearch(
                                        query,
                                        { query = it },
                                        stringResource(Res.string.search_course_or_instructor),
                                        Modifier.weight(1f)
                                    )
                                    if (current.category.supportsCourseFilters) {
                                        FilledTonalIconButton(
                                            enabled = !refreshing && !categoryPager.isScrollInProgress,
                                            onClick = {
                                                backStack.add(CourseFiltersRoute(current.category, current.filters, work.preferenceMode))
                                            },
                                        ) {
                                            Icon(Icons.Rounded.Tune, stringResource(Res.string.filter_courses))
                                        }
                                    }
                                }
                                CourseTabStrip(
                                    count = CourseSelectCategory.entries.size,
                                    selected = categoryPager.currentPage,
                                    spacing = 8.dp,
                                ) { index, active ->
                                    FilterChip(
                                        selected = active,
                                        onClick = { selectPage(categoryPager, index, categoryAlpha) },
                                        label = { Text(stringResource(CourseSelectCategory.entries[index].label)) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                        ),
                                    )
                                }
                                val active = current.filters
                                if (active != CourseSearchFilters()) Text(
                                    active.summary(current.category),
                                    Modifier.padding(horizontal = 16.dp).padding(bottom = 6.dp),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        if (tab == CourseSelectionTab.Favorites) StudySearch(
                            favoriteQuery,
                            { favoriteQuery = it; favoriteGridState.requestScrollToItem(0) },
                            stringResource(Res.string.search_favorite_courses),
                            Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp)
                        )
                        if (tab == CourseSelectionTab.Selected) StudySearch(
                            selectedQuery,
                            { selectedQuery = it; selectedGridState.requestScrollToItem(0) },
                            stringResource(Res.string.search_registered_courses),
                            Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp)
                        )
                        if (tab == CourseSelectionTab.DropLogs) StudySearch(
                            logQuery,
                            { text ->
                                logQuery = text
                                logState.requestScrollToItem(0)
                                val detail = backStack.lastOrNull().studyDetailRoute()
                                if (detail?.id?.startsWith("course-drop:") == true) backStack.removeLastOrNull()
                            },
                            stringResource(Res.string.search_name_or_instructor),
                            Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp)
                        )
                    }
                },
            )
        },
        floatingActionButton = {
            when (tab) {
                CourseSelectionTab.Favorites -> BackToTopButton(favoriteGridState)
                CourseSelectionTab.Select -> BackToTopButton(searchGridState)
                CourseSelectionTab.Selected -> BackToTopButton(selectedGridState)
                CourseSelectionTab.Credits -> BackToTopButton(infoState)
                CourseSelectionTab.DropLogs -> BackToTopButton(logState)
                CourseSelectionTab.Timetable -> Unit
            }
        }) { padding ->
        PomPullToRefreshBox(
            refreshing && state is CourseSelectionUiState.Success,
            viewModel::refresh,
            contentPadding = padding,
            enabled = state is CourseSelectionUiState.Success && tab != CourseSelectionTab.Timetable
        ) {
            when (val value = state) {
                CourseSelectionUiState.Loading -> LoadingContent(contentPadding = padding)
                CourseSelectionUiState.NotLoggedIn -> NotLoggedInContent(onLogin = {
                    backStack.add(
                        LoginRoute
                    )
                }, contentPadding = padding)

                is CourseSelectionUiState.Error -> Column(
                    Modifier.fillMaxSize().padding(padding),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    ErrorContent(
                        value.throwable,
                        Modifier.weight(1f)
                    ); TextButton(onClick = viewModel::refresh) { Text(stringResource(Res.string.retry)) }
                }

                is CourseSelectionUiState.Success -> HorizontalPager(
                    pager,
                    Modifier.fillMaxSize().padding(padding.withoutBottom()).graphicsLayer { alpha = tabAlpha.value },
                    verticalAlignment = Alignment.Top
                ) { page ->
                    val tab = CourseSelectionTab.entries[page]
                    Column(Modifier.fillMaxSize()) {
                        if (tab == CourseSelectionTab.Timetable) {
                            CourseSelectionTimetableContent(
                                value,
                                work,
                                padding.calculateBottomPadding(),
                                viewModel::loadTimetable
                            )
                        } else if (tab == CourseSelectionTab.Credits) {
                            CourseCreditsContent(value, infoState, padding.calculateBottomPadding())
                        } else if (tab == CourseSelectionTab.DropLogs) {
                            CourseDropLogsContent(
                                value,
                                logState,
                                padding.calculateBottomPadding(),
                                query = logQuery,
                                onRetry = viewModel::loadLogs
                            )
                        } else {
                            val courseList: @Composable (CourseSelectionUiState.Success, LazyStaggeredGridState) -> Unit = { pageValue, gridState ->
                                val candidates =
                                    if (tab == CourseSelectionTab.Favorites) work.favorites.filter {
                                        it.matches(favoriteQuery)
                                    }.map { it.course to CourseSelectCategory.valueOf(it.category) }
                                    else pageValue.searchResults.map { it to pageValue.category }
                                val selectedCourses = if (tab == CourseSelectionTab.Selected) {
                                    pageValue.overview.selectedCourses.filter { it.matches(selectedQuery) }
                                } else null
                                val records =
                                    (selectedCourses?.map { it.record() } ?: candidates.map { (course, category) ->
                                        course.copy(
                                            isSelected = work.selectionOverrides[course.id]
                                                ?: (course.isSelected || course.id in work.selectedIds || work.submittedPreferences.containsKey(
                                                    "${course.courseId}:${course.id}"
                                                ))
                                        ).record(category, work.preferenceMode)
                                    }).map { record ->
                                        record.copy(
                                            detail = record.detail.copy(
                                                action = if (work.expired) null else record.detail.action?.copy(
                                                    ownerKey = work.key
                                                )
                                            )
                                        )
                                    }
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                                    if (tab == CourseSelectionTab.Select && (pageValue.query != query || records.isEmpty() && pageValue.isSearching)) LoadingContent()
                                    else if (tab == CourseSelectionTab.Select && records.isEmpty() && pageValue.appendError) {
                                        TextButton(onClick = { viewModel.search(query) }, modifier = Modifier.align(Alignment.Center)) {
                                            Text(stringResource(Res.string.load_again))
                                        }
                                    }
                                    else if (records.isEmpty() && !(tab == CourseSelectionTab.Favorites && work.archived.isNotEmpty())) EmptyContent(
                                        message = when {
                                            tab == CourseSelectionTab.Selected -> if (selectedQuery.isBlank()) stringResource(
                                                Res.string.no_registered_courses
                                            ) else stringResource(Res.string.no_matching_registered_courses)

                                            tab == CourseSelectionTab.Favorites -> if (favoriteQuery.isBlank()) stringResource(
                                                Res.string.no_favorite_courses
                                            ) else stringResource(Res.string.no_matching_favorite_courses)

                                            else -> stringResource(Res.string.no_matching_courses)
                                        }
                                    )
                                    else LazyVerticalStaggeredGrid(
                                        StaggeredGridCells.Adaptive(332.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)),
                                        modifier = Modifier.widthIn(max = 1100.dp).fillMaxSize(),
                                        state = gridState,
                                        contentPadding = PaddingValues(
                                            start = 16.dp,
                                            end = 16.dp,
                                            top = ToolbarContentSpacing,
                                            bottom = 16.dp + padding.calculateBottomPadding()
                                        ),
                                        verticalItemSpacing = 8.dp,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        if (tab == CourseSelectionTab.Favorites) item(span = StaggeredGridItemSpan.FullLine) { FavoriteScopeHeader(workspace) }
                                        itemsIndexed(
                                            records,
                                            key = { _, record -> record.id }) { index, record ->
                                            val source =
                                                if (tab == CourseSelectionTab.Selected) null else candidates[index]
                                            SelectionCourseCard(
                                                record,
                                                workspace,
                                                enabled = !refreshing && !work.running,
                                                course = source?.first,
                                                selectedCourse = selectedCourses?.get(index),
                                                selecting = isSelecting && batchEnabled,
                                                canSelect = tab == CourseSelectionTab.Favorites && record.detail.action?.drop == false || tab == CourseSelectionTab.Selected && record.detail.action != null,
                                                onStartSelection = {
                                                    record.detail.cartItem()?.let { beginSelection(it) }
                                                },
                                                onToggleSelection = {
                                                    record.detail.cartItem()
                                                        ?.let { workspace.togglePending(it, drop) }
                                                },
                                                onDetail = {
                                                    val favorite = source ?: work.favorites.firstOrNull {
                                                        it.course.id == selectedCourses?.get(index)?.id
                                                    }?.let { it.course to CourseSelectCategory.valueOf(it.category) }
                                                    val target = favorite?.takeUnless { work.expired }?.let { (course, category) ->
                                                        CourseFavoriteTarget(work.key, course, category)
                                                    }
                                                    backStack.openAdaptiveStudyDetail(record.detail, favoriteTarget = target)
                                                },
                                                onAction = {
                                                    performCourseAction(
                                                        record.detail,
                                                        workspace,
                                                        backStack,
                                                        feedbackScope,
                                                        snackbar,
                                                        language,
                                                    )
                                                })
                                        }
                                        if (tab == CourseSelectionTab.Favorites && work.archived.isNotEmpty()) {
                                            item(span = StaggeredGridItemSpan.FullLine) {
                                                Text(
                                                    stringResource(Res.string.favorite_history),
                                                    style = MaterialTheme.typography.titleSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            items(
                                                work.archived,
                                                key = { "${it.scope.key}:${it.favorite.course.id}" }) {
                                                ArchivedFavoriteCard(
                                                    it
                                                )
                                            }
                                        }
                                        if (tab == CourseSelectionTab.Select && pageValue.hasMore) item(span = StaggeredGridItemSpan.FullLine) {
                                            if (pageValue.appendError) TextButton(
                                                onClick = {
                                                    viewModel.search(
                                                        query,
                                                        append = true
                                                    )
                                                },
                                                modifier = Modifier.fillMaxWidth()
                                            ) { Text(stringResource(Res.string.load_again)) }
                                            else if (pageValue.isSearching) Box(
                                                Modifier.fillMaxWidth().padding(12.dp),
                                                contentAlignment = Alignment.Center
                                            ) { PomLoadingIndicator(size = InlineLoadingIndicatorSize) }
                                            else Spacer(Modifier.height(1.dp))
                                        }
                                    }
                                }
                            }
                            if (tab == CourseSelectionTab.Select) {
                                HorizontalPager(
                                    state = categoryPager,
                                    modifier = Modifier.fillMaxSize().graphicsLayer { alpha = categoryAlpha.value },
                                    key = { CourseSelectCategory.entries[it].name },
                                    verticalAlignment = Alignment.Top,
                                ) { index ->
                                    val category = CourseSelectCategory.entries[index]
                                    val pageValue = viewModel.categoryPage(value, category)
                                    if (pageValue == null) LoadingContent()
                                    else courseList(pageValue, categoryGrids[index])
                                }
                            } else {
                                courseList(value, if (tab == CourseSelectionTab.Selected) selectedGridState else favoriteGridState)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** 标签栏只补齐被裁掉的部分。自动居中的滚动动画会拦截连续点击的第二次按下。 */
@Composable
private fun CourseTabStrip(
    count: Int,
    selected: Int,
    modifier: Modifier = Modifier,
    spacing: Dp = 0.dp,
    content: @Composable (Int, Boolean) -> Unit,
) {
    val state = rememberLazyListState()
    val width by remember { derivedStateOf { state.layoutInfo.viewportSize.width } }
    LaunchedEffect(selected, width) {
        if (width == 0) return@LaunchedEffect
        val layout = state.layoutInfo
        val item = layout.visibleItemsInfo.firstOrNull { it.index == selected }
        if (item == null) {
            state.scrollToItem(selected)
        } else {
            val start = item.offset - layout.viewportStartOffset
            val end = item.offset + item.size - layout.viewportEndOffset
            if (start < 0) state.scrollBy(start.toFloat())
            else if (end > 0) state.scrollBy(end.toFloat())
        }
    }
    LazyRow(
        modifier = modifier.fillMaxWidth().selectableGroup(),
        state = state,
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(spacing, Alignment.CenterHorizontally),
    ) {
        items(count) { index -> content(index, selected == index) }
    }
}

@Composable
internal fun CourseInstructionsSheet(route: CourseInstructionsRoute) {
    val language = LocalAppLanguage.current
    val backStack = LocalBackStack.current
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            stringResource(Res.string.registration_instructions),
            style = MaterialTheme.typography.titleLarge
        )
        val workspace = org.koin.compose.koinInject<CourseSelectionWorkspace>()
        val work by workspace.state.collectAsState()
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            Row(
                Modifier.fillMaxWidth().padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        stringResource(Res.string.rank_course_preferences),
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        stringResource(Res.string.lottery_round_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                val scope = LocalAppCoroutineScope.current ?: rememberCoroutineScope()
                Switch(work.preferenceMode, { checked ->
                    scope.launch {
                        try {
                            workspace.setPreferenceMode(checked)
                        } catch (cancelled: kotlinx.coroutines.CancellationException) {
                            throw cancelled
                        } catch (failure: Exception) {
                            workspace.showError(
                                language.academicError(failure, Res.string.otp_save_failed)
                            )
                        }
                    }
                }, enabled = !work.running && work.key.isNotEmpty())
            }
        }
        work.error?.let {
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }
        StudySectionContent(route.section)
    }
}

@Composable
internal fun courseStatusText(status: String): String =
    if (status.startsWith("余 ")) stringResource(Res.string.quota_remaining, status.removePrefix("余 "))
    else studyLabel(status)

@Composable
private fun SelectionCourseCard(
    record: StudyRecord,
    workspace: CourseSelectionWorkspace,
    enabled: Boolean,
    course: SelectableCourse?,
    selectedCourse: SelectedCourse?,
    selecting: Boolean,
    canSelect: Boolean,
    onStartSelection: () -> Unit,
    onToggleSelection: () -> Unit,
    onDetail: () -> Unit,
    onAction: () -> Unit
) {
    val action = record.detail.action
    val selected = isStudyTwoPane() &&
        LocalBackStack.current.lastOrNull().studyDetailRoute()?.id == record.id
    val work by workspace.state.collectAsState()
    val item = record.detail.cartItem()
    val queued =
        item?.let { c -> (if (action?.drop == true) work.pendingDrop else work.pendingSelect).any { it.id == c.id } } == true
    ExpressiveActionCard(
        onClick = {
            if (selecting) {
                if (canSelect && enabled) onToggleSelection()
            } else onDetail()
        },
        onLongClick = if (canSelect && enabled) {
            { if (selecting) onToggleSelection() else onStartSelection() }
        } else null,
        modifier = Modifier.semantics { if (selecting) this.selected = queued },
        selected = if (selecting) queued else selected
    ) { _ ->
        val palette = MaterialTheme.colorScheme
        val favorite = work.favorites.any { it.course.id == (course?.id ?: selectedCourse?.id) }
        val classroom = course?.classroom ?: selectedCourse?.classroom
        val room = classroom?.takeUnless { it.isBlank() || it == "&nbsp;" }?.let { classroomText(it) }
        val status = record.value.takeIf { it.isNotBlank() }?.let { courseStatusText(it) }
        val credits = course?.credits ?: selectedCourse?.credits
        val teacher = course?.teacher ?: selectedCourse?.teacher.orEmpty()
        val actions: @Composable () -> Unit = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (selecting) Checkbox(
                    checked = queued, onCheckedChange = if (canSelect) {
                        { onToggleSelection() }
                    } else null, enabled = canSelect && enabled)
                if (!selecting && action != null) FilledTonalButton(
                    onClick = onAction,
                    enabled = enabled,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 7.dp),
                    colors = if (action.drop) ButtonDefaults.filledTonalButtonColors(
                        containerColor = palette.errorContainer,
                        contentColor = palette.onErrorContainer,
                    ) else ButtonDefaults.filledTonalButtonColors(),
                ) {
                    Text(stringResource(when {
                        action.drop -> Res.string.drop_course
                        work.preferenceMode -> Res.string.submit_preferences
                        else -> Res.string.select_course
                    }))
                }
            }
        }
        val badges: @Composable () -> Unit = {
            if (credits != null) CourseCreditBadge(credit(credits))
            if (status != null) Text(
                status, style = MaterialTheme.typography.labelMedium,
                color = when {
                    action?.drop == true -> palette.tertiary
                    action != null -> palette.primary
                    else -> palette.onSurfaceVariant
                },
            )
        }
        val title = courseNameText(record.title)
        val titleStyle = MaterialTheme.typography.titleMedium
        val measurer = rememberTextMeasurer(cacheSize = 1)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val density = LocalDensity.current
            val scale = density.fontScale.coerceAtLeast(1f)
            // 标题在按钮旁放不下时让它使用整行，底部让学分和操作并排。
            val inset = if (favorite) 23.dp else 14.dp
            val available = maxWidth - inset - 14.dp - 64.dp * scale
            val wrapActions = !selecting && (maxWidth < 280.dp * scale ||
                measurer.measure(title, titleStyle, softWrap = false).size.width > with(density) { available.roundToPx() })
            if (favorite) Icon(
                Icons.Rounded.Star, stringResource(Res.string.favorites),
                Modifier.align(Alignment.TopStart)
                    .background(palette.tertiary, RoundedCornerShape(bottomEnd = 10.dp))
                    .padding(start = 5.dp, top = 4.dp, end = 3.dp, bottom = 2.dp)
                    .size(12.dp),
                tint = palette.onTertiary,
            )
            Column(Modifier.padding(start = inset, end = 10.dp, top = 6.dp, bottom = 6.dp)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            itemVerticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(title, style = titleStyle)
                            if (!wrapActions) badges()
                        }
                        val time = record.supporting
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val metadata = MaterialTheme.typography.bodyMedium
                            if (teacher.isNotBlank()) Text(teacher, style = metadata, color = palette.onSurfaceVariant)
                            if (time.isNotBlank()) Text(time, style = metadata, color = palette.onSurfaceVariant)
                            if (room != null) Text(room, style = metadata, color = palette.onSurfaceVariant)
                        }
                    }
                    if (!wrapActions) actions()
                }
                course?.conflictDescription?.takeIf { it.isNotBlank() }?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = palette.error)
                }
                if (wrapActions) Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FlowRow(
                        Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) { badges() }
                    actions()
                }
            }
        }
    }
}

private fun FavoriteCourse.matches(query: String) = query.isBlank() || listOf(
    course.name,
    course.teacher,
    course.courseId
).any { it.contains(query.trim(), true) }

private fun SelectedCourse.matches(query: String) =
    query.isBlank() || listOf(name, teacher, courseId).any { it.contains(query.trim(), true) }

internal fun SelectableCourse.record(
    category: CourseSelectCategory,
    preferenceMode: Boolean = false
): StudyRecord {
    val key = "select:$id"
    val status = when {
        isSelected -> if (preferenceMode) "已提交志愿" else "已选"
        isDeleted -> "暂未开放"
        remaining <= 0 -> "名额已满"
        else -> "余 $remaining / $capacity"
    }
    return StudyRecord(
        key, name, "$teacher · ${credit(credits)} 学分", schedule,
        value = if (isSelected && !preferenceMode) "" else status,
        detail = StudyDetailRoute(
            key, name, "$teacher · ${credit(credits)} 学分",
            listOf(
                StudySection(
                    "上课安排", fields(
                        "上课时间" to schedule, "教室" to classroom?.takeUnless { it == "&nbsp;" },
                        "校区" to when (campus) {
                            Campus.Canton -> "广州校区"
                            Campus.Foshan -> "佛山校区"
                            null -> campusId
                        }, "选课状态" to status,
                        "冲突说明" to conflictDescription
                    )
                ), StudySection(
                    "课程信息", fields(
                        "教师" to teacher, "学分" to credit(credits),
                        "课程编号" to courseId,
                        "课程分类" to category.rawLabel,
                        "开课学院" to department,
                        "总学时" to totalHours?.toString(),
                        "备注" to note
                    )
                )
            ),
            // sfkfxk 的含义随轮次可能不同。它和余量都不作为提交条件，最终以教务系统响应为准。
            action = if (isSelected || !isDeleted) StudyAction(
                id,
                name,
                category.name,
                drop = isSelected,
                courseCode = courseId,
                credits = credits,
                teacher = teacher
            ) else null
        )
    )
}

internal fun SelectedCourse.record(): StudyRecord {
    val key = "selected:$id"
    return StudyRecord(
        key,
        name,
        "$teacher · ${credit(credits)} 学分",
        timeString.orEmpty(),
        detail = StudyDetailRoute(
            key, name, "$teacher · ${credit(credits)} 学分",
            listOf(
                StudySection(
                    "已选课程",
                    fields(
                        "教师" to teacher, "学分" to credit(credits),
                        "课程编号" to courseId,
                        "上课时间" to timeString,
                        "教室" to classroom?.takeUnless { it == "&nbsp;" },
                        "课程属性" to attribute
                    )
                )
            ),
            action = StudyAction(
                id,
                name,
                CourseSelectCategory.General.name,
                drop = true,
                courseCode = courseId,
                credits = credits,
                teacher = teacher
            )
        )
    )
}

@Composable
internal fun CourseOperationDialog(route: CourseOperationRoute) {
    val language = LocalAppLanguage.current
    val restoredStack = LocalBackStack.current
    // 旧版本保存的选课确认页或缺少账号作用域的操作不能作为退课执行。
    if (route.operation != CourseOperation.Drop || route.ownerKey.isEmpty()) {
        LaunchedEffect(route) { if (restoredStack.lastOrNull() == route) restoredStack.finishCourseOperation() }
        return
    }
    val workspace = org.koin.compose.koinInject<CourseSelectionWorkspace>()
    val work by workspace.state.collectAsState()
    val backStack = LocalBackStack.current
    val scope = LocalAppCoroutineScope.current ?: rememberCoroutineScope()
    val snackbar = LocalSnackbarHostState.current
    var error by remember { mutableStateOf<String?>(null) }
    val items = route.items.ifEmpty {
        listOf(
            CourseCartItem(
                route.courseId, route.courseId, route.courseName, "", 0.0, route.category,
                StudyDetailRoute(route.courseId, route.courseName, route.summary)
            )
        )
    }
    CourseRemovalDialog(
        title = if (items.size > 1) stringResource(Res.string.confirm_drop_multiple_courses, items.size)
            else stringResource(Res.string.confirm_drop_course),
        message = stringResource(Res.string.drop_courses_warning),
        confirmLabel = if (work.running) stringResource(Res.string.dropping_courses, work.completed, work.total)
            else stringResource(Res.string.confirm_drop_course),
        dismissLabel = stringResource(Res.string.keep_courses),
        busy = work.running,
        enabled = work.key.isNotEmpty(),
        error = error,
        onDismiss = { if (backStack.lastOrNull() == route) backStack.removeLastOrNull() },
        onConfirm = {
            error = null
            scope.launch {
                try {
                    val report =
                        workspace.submit(items, true, route.ownerKey.ifEmpty { work.key })
                            ?: return@launch
                    if (report.successCount > 0) {
                        backStack.finishCourseOperation()
                        snackbar.currentSnackbarData?.dismiss()
                        snackbar.showSnackbar(report.summaryText(language))
                    } else {
                        error = report.results.map {
                            language.text(Res.string.course_result_line, it.item.name, it.resultText(language))
                        }.joinToString("\n")
                    }
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (failure: Exception) {
                    error = language.academicError(failure, Res.string.drop_courses_failed)
                }
            }
        },
    ) {
        items.forEach { item ->
            val fields = item.detail.sections.flatMap { it.fields }
            val room = fields.firstOrNull { it.label == "教室" }?.value?.takeUnless { it == "&nbsp;" }
            CourseRemovalCard(
                name = courseNameText(item.name),
                schedule = fields.firstOrNull { it.label == "上课时间" }?.value,
                teacher = if (item.detail.action == null) item.detail.summary else item.teacher,
                room = room?.let { classroomText(it) },
                credits = item.detail.action?.let { credit(item.credits) },
            )
        }
    }
}
