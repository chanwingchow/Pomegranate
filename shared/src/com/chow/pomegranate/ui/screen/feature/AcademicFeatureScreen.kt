package com.chow.pomegranate.ui.screen.feature

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.result.ResultEffect
import com.chow.pomegranate.Res
import com.chow.pomegranate.audit_batch_operations
import com.chow.pomegranate.academic_plan
import com.chow.pomegranate.academic_progress
import com.chow.pomegranate.all_instructors_shown
import com.chow.pomegranate.all_semesters
import com.chow.pomegranate.class_group
import com.chow.pomegranate.class_session_index
import com.chow.pomegranate.classroom
import com.chow.pomegranate.days_of_week_abbr
import com.chow.pomegranate.course_timetable
import com.chow.pomegranate.details
import com.chow.pomegranate.events
import com.chow.pomegranate.extracurricular
import com.chow.pomegranate.i18n.AppLanguage
import com.chow.pomegranate.i18n.LocalAppLanguage
import com.chow.pomegranate.instructor
import com.chow.pomegranate.load_failed_retry
import com.chow.pomegranate.manage_local_timetables
import com.chow.pomegranate.school_offline_hint
import com.chow.pomegranate.login
import com.chow.pomegranate.my_events
import com.chow.pomegranate.no_matching_records
import com.chow.pomegranate.no_matching_sessions
import com.chow.pomegranate.no_records
import com.chow.pomegranate.records
import com.chow.pomegranate.refresh
import com.chow.pomegranate.timetable_more_actions
import com.chow.pomegranate.repository.AcademicFeature
import com.chow.pomegranate.repository.SchoolTimetableText
import com.chow.pomegranate.repository.toStudyCatalog
import com.chow.pomegranate.retry
import com.chow.pomegranate.score
import com.chow.pomegranate.search
import com.chow.pomegranate.search_instructor_name
import com.chow.pomegranate.search_teaching_plan
import com.chow.pomegranate.session.SessionManager
import com.chow.pomegranate.switch_semester
import com.chow.pomegranate.teachers
import com.chow.pomegranate.time
import com.chow.pomegranate.timetable_session_count
import com.chow.pomegranate.weekday_and_period
import com.chow.pomegranate.ui.component.*
import com.chow.pomegranate.ui.navigation.AlertDialogSceneStrategy
import com.chow.pomegranate.ui.navigation.BottomSheetSceneStrategy
import com.chow.pomegranate.ui.navigation.DialogListDetailSceneStrategy
import com.chow.pomegranate.ui.navigation.FullWidthOverviewSceneStrategy
import com.chow.pomegranate.ui.navigation.LocalBackStack
import com.chow.pomegranate.ui.screen.login.LoginRoute
import com.chow.pomegranate.ui.screen.login.SecondClassLoginRoute
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.stringArrayResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

@Serializable
data object CourseSelectionRoute : NavKey

@Serializable
data object ExtracurricularRoute : NavKey

@Serializable
data object TeachersRoute : NavKey

@Serializable
data class TeacherSearchRoute(val query: String) : NavKey

@Serializable
data object CourseTimetableRoute : NavKey

@Serializable
data object AcademicPlanRoute : NavKey

@Serializable
data object AcademicProgressRoute : NavKey

@Serializable
data class FeatureDetailRoute(val title: String, val details: Map<String, String>) : NavKey

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
fun EntryProviderScope<NavKey>.academicFeatureEntries() {
    val listMetadata =
        ListDetailSceneStrategy.listPane(detailPlaceholder = { StudyDetailPlaceholder() })
    entry<CourseSelectionRoute>(metadata = listMetadata + FullWidthOverviewSceneStrategy.metadata()) { CourseSelectionScreen() }
    entry<AuditBatchRoute>(metadata = AlertDialogSceneStrategy.alertDialog()) { AuditBatchDialog(it) }
    entry<CourseOperationRoute>(metadata = AlertDialogSceneStrategy.alertDialog()) {
        CourseOperationDialog(
            it
        )
    }
    entry<SchoolTimetableFiltersRoute>(metadata = BottomSheetSceneStrategy.bottomSheet()) {
        SchoolTimetableFiltersSheet(
            it
        )
    }
    entry<SchoolSemesterRoute>(metadata = BottomSheetSceneStrategy.bottomSheet()) {
        SchoolSemesterSheet(
            it
        )
    }
    entry<SchoolTimetableDataRoute>(metadata = BottomSheetSceneStrategy.bottomSheet()) { SchoolTimetableDataSheet() }
    entry<SchoolTimetableDeleteRoute>(metadata = AlertDialogSceneStrategy.alertDialog()) {
        SchoolTimetableDeleteDialog(
            it
        )
    }
    entry<CourseBasketRoute>(metadata = BottomSheetSceneStrategy.bottomSheet()) {
        CourseBasketSheet(
            it
        )
    }
    entry<CourseFiltersRoute>(metadata = BottomSheetSceneStrategy.bottomSheet()) {
        CourseFiltersSheet(
            it
        )
    }
    entry<CourseInstructionsRoute>(metadata = BottomSheetSceneStrategy.bottomSheet()) {
        CourseInstructionsSheet(
            it
        )
    }
    entry<ExtracurricularRoute>(metadata = listMetadata) {
        StudyCatalogScreen(
            stringResource(Res.string.extracurricular),
            AcademicFeature.Extracurricular
        )
    }
    entry<MyEventsRoute>(metadata = listMetadata) {
        StudyCatalogScreen(
            stringResource(Res.string.extracurricular),
            AcademicFeature.Extracurricular,
            initialTab = MY_EVENTS_TAB
        )
    }
    entry<TeacherSearchRoute>(metadata = listMetadata) {
        StudyCatalogScreen(
            stringResource(Res.string.teachers),
            AcademicFeature.Teachers,
            initialQuery = it.query
        )
    }
    entry<TeachersRoute>(metadata = listMetadata) {
        StudyCatalogScreen(
            stringResource(Res.string.teachers),
            AcademicFeature.Teachers
        )
    }
    entry<CourseTimetableRoute>(metadata = listMetadata) {
        StudyCatalogScreen(
            stringResource(Res.string.course_timetable),
            AcademicFeature.CourseTimetable
        )
    }
    entry<AcademicPlanRoute>(metadata = listMetadata) {
        StudyCatalogScreen(
            stringResource(Res.string.academic_plan),
            AcademicFeature.AcademicPlan
        )
    }
    entry<CampusCalendarRoute> { CampusCalendarScreen() }
    entry<NationalHolidayDetailRoute>(metadata = AlertDialogSceneStrategy.alertDialog()) {
        NationalHolidayDetailDialog(
            it
        )
    }
    entry<AcademicAlertRoute> { AcademicAlertScreen() }
    entry<GraduationAuditRoute> { GraduationAuditScreen() }
    entry<GraduationReportRoute> { GraduationReportScreen(it) }
    entry<ExemptionRoute> { ExemptionScreen() }
    entry<ExemptionDeleteRoute>(metadata = AlertDialogSceneStrategy.alertDialog()) {
        ExemptionDeleteDialog(it)
    }
    entry<AcademicProgressRoute>(metadata = listMetadata) {
        StudyCatalogScreen(
            stringResource(Res.string.academic_progress),
            AcademicFeature.AcademicProgress
        )
    }
    entry<AdaptiveStudyDetailRoute>(metadata = { route ->
        when {
            route.detail.eventId != null -> BottomSheetSceneStrategy.bottomSheet()
            route.detail.isSelectionCourse -> ListDetailSceneStrategy.detailPane() + BottomSheetSceneStrategy.adaptiveDetail()
            else -> ListDetailSceneStrategy.detailPane() + DialogListDetailSceneStrategy.metadata()
        }
    }) { route ->
        if (route.detail.isSelectionCourse) CourseSelectionDetail(route)
        else AdaptiveStudyDetailScreen(route)
    }
    entry<StudyDetailRoute>(metadata = { route ->
        if (route.schoolTimetable != null) ListDetailSceneStrategy.detailPane() + BottomSheetSceneStrategy.adaptiveDetail()
        else ListDetailSceneStrategy.detailPane()
    }) { route ->
        if (route.schoolTimetable != null) SchoolTimetableDetail(route, route.schoolTimetable)
        else StudyDetailScreen(route)
    }
    entry<FeatureDetailRoute>(metadata = ListDetailSceneStrategy.detailPane()) {
        StudyDetailScreen(
            StudyDetailRoute(
                "legacy:${it.title}", it.title,
                sections = listOf(
                    StudySection(
                        stringResource(Res.string.details),
                        it.details.map { (label, value) -> StudyField(label, value) })
                )
            )
        )
    }
}

private const val MY_EVENTS_TAB = 3

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun StudyCatalogScreen(
    title: String, feature: AcademicFeature, viewModel: StudyCatalogViewModel = koinViewModel(),
    initialQuery: String = "", initialTab: Int = 0,
) {
    val backStack = LocalBackStack.current
    val state by viewModel.state.collectAsState()
    val tabStates by viewModel.tabStates.collectAsState()
    val schoolFilters by viewModel.schoolTimetableFilters.collectAsState()
    var query by rememberSaveable { mutableStateOf(if (feature == AcademicFeature.CourseTimetable) state.query else initialQuery) }
    var initialTermSelected by rememberSaveable { mutableStateOf(false) }
    val remoteSearch = feature == AcademicFeature.Teachers
    LaunchedEffect(query) {
        if (remoteSearch) {
            delay(400)
            if (query.trim() != viewModel.state.value.query) viewModel.load(
                feature,
                query = query.trim()
            )
        }
    }
    val classroomRules = LocalClassroomReplacements.current
    val courseNames = LocalCourseNameReplacements.current
    val schoolText = if (feature == AcademicFeature.CourseTimetable) SchoolTimetableText(
        instructor = stringResource(Res.string.instructor),
        time = stringResource(Res.string.time),
        classroom = stringResource(Res.string.classroom),
        classGroup = stringResource(Res.string.class_group),
        session = stringResource(Res.string.class_session_index),
        count = stringResource(Res.string.timetable_session_count),
        weekdayAndPeriod = stringResource(Res.string.weekday_and_period),
        weekdays = stringArrayResource(Res.array.days_of_week_abbr),
        separator = if (LocalAppLanguage.current == AppLanguage.English) ", " else "、",
    ) else null
    val session = koinInject<SessionManager>()
    val account by remember(session) { session.localAccount }.collectAsState(initial = null)
    val auditSelection = remember(account, state.catalog?.schoolTimetable) {
        val owner = account
        val source = state.catalog?.schoolTimetable
        if (owner != null && source != null) viewModel.auditSelectionFor(owner, source) else null
    }
    var auditedOnly by rememberSaveable(account, state.semester) { mutableStateOf(false) }
    val auditCourses = if (auditedOnly) auditSelection?.savedAudits.orEmpty() else auditSelection?.extraAudits.orEmpty()
    val schoolCatalog = remember(state.catalog, query, schoolFilters, classroomRules, courseNames, schoolText, auditedOnly, auditCourses) {
        val source = state.catalog?.schoolTimetable
        if (source != null && schoolText != null) {
            val courses = when {
                auditedOnly -> auditCourses
                auditCourses.isEmpty() -> source.courses
                else -> source.courses + auditCourses
            }
            source.toStudyCatalog(
                courses.filterSchoolTimetable(query, schoolFilters, classroomRules, courseNames),
                text = schoolText,
            )
        } else null
    }
    val groups = (schoolCatalog ?: state.catalog)?.groups.orEmpty()
    val hasAllPlanSemesters = feature == AcademicFeature.AcademicPlan && groups.size > 1
    val labels = if (feature == AcademicFeature.Extracurricular) listOf(
        stringResource(Res.string.score),
        stringResource(Res.string.events),
        stringResource(Res.string.records),
        stringResource(Res.string.my_events)
    ) else if (hasAllPlanSemesters) listOf(stringResource(Res.string.all_semesters)) + groups.map { it.title }
    else groups.map { it.title }
    val pager = rememberPagerState(initialPage = initialTab) { labels.size.coerceAtLeast(1) }
    val secondClassroom = feature == AcademicFeature.Extracurricular
    val loginState by (if (secondClassroom) session.secondClassroomState else session.state).collectAsState()
    val settledPage = pager.settledPage.takeIf { secondClassroom } ?: 0
    LaunchedEffect(feature, account, loginState, settledPage) {
        val tab = if (settledPage == MY_EVENTS_TAB) viewModel.state.value.tab else settledPage
        viewModel.ensureLoaded(feature, initialQuery, tab, account)
    }
    val isMyEventsPage =
        feature == AcademicFeature.Extracurricular && pager.currentPage == MY_EVENTS_TAB
    val myEventsCacheStatus = remember(account) { mutableStateOf(QueryCacheStatus()) }
    var myEventsRefresh by remember { mutableIntStateOf(0) }
    val refreshMyEvents: () -> Unit = { myEventsRefresh++ }
    val scope = rememberCoroutineScope()
    // Map 仅供回顶按钮引用当前页面；实际位置交给各页的 rememberLazyGridState 保存。
    val gridStates = remember { mutableStateMapOf<Int, LazyGridState>() }
    val gridState = gridStates[pager.currentPage]
    fun finishAuditSelection() {
        auditSelection?.finish(gridState?.courseAnchor())
    }
    if (feature == AcademicFeature.CourseTimetable) ResultEffect<AuditBatchResult> { result ->
        val selection = auditSelection ?: return@ResultEffect
        if (result.account != selection.account || result.semester != selection.source.semester) return@ResultEffect
        selection.replace(result.visible, result.chosen)
        if (result.saved && selection.selected.isEmpty()) finishAuditSelection()
    }
    if (feature == AcademicFeature.CourseTimetable) ResultEffect<SchoolTimetableFilterResult> { result ->
        if (schoolFilters != result.filters) {
            viewModel.setSchoolTimetableFilters(result.filters)
            gridStates[0]?.requestScrollToItem(0)
        }
    }
    if (feature == AcademicFeature.CourseTimetable) ResultEffect<SchoolSemesterSelection> { result ->
        if (result.imported || result.semester != state.semester.toString()) {
            if (result.imported) {
                query = ""
                auditedOnly = false
                viewModel.setSchoolTimetableFilters(SchoolTimetableFilters())
            }
            if (backStack.lastOrNull()
                    .studyDetailRoute()?.id?.startsWith("timetable:") == true
            ) backStack.removeLastOrNull()
            gridStates[0]?.requestScrollToItem(0)
            viewModel.load(
                feature,
                semester = com.chow.pomegranate.service.foundation.Semester.parse(result.semester),
                query = query,
                account = account,
                imported = result.imported,
            )
        }
    }
    var previousExtracurricularPage by rememberSaveable { mutableIntStateOf(pager.settledPage) }
    LaunchedEffect(pager.settledPage) {
        if (feature == AcademicFeature.Extracurricular) {
            if (previousExtracurricularPage != pager.settledPage &&
                backStack.lastOrNull()
                    .studyDetailRoute()?.id?.startsWith("extracurricular:") == true
            ) {
                backStack.removeLastOrNull()
            }
            previousExtracurricularPage = pager.settledPage
        }
    }
    LaunchedEffect(
        gridState,
        remoteSearch,
        state.catalog,
        state.loading,
        state.refreshing,
        state.loadingMore,
        state.error
    ) {
        if (gridState == null || !remoteSearch || state.loading || state.refreshing || state.loadingMore || state.error != null || state.catalog?.hasMore != true) return@LaunchedEffect
        snapshotFlow {
            gridState.layoutInfo.let {
                (it.visibleItemsInfo.lastOrNull()?.index ?: -1) to it.totalItemsCount
            }
        }
            .collect { (last, total) -> if (total > 0 && last >= total - 5) viewModel.loadMore() }
    }
    LaunchedEffect(groups.map { it.title }) {
        if (feature == AcademicFeature.AcademicPlan && !initialTermSelected && groups.isNotEmpty()) {
            val currentTermPage = labels.indexOf(state.semester.toString()).coerceAtLeast(0)
            pager.scrollToPage(currentTermPage)
            initialTermSelected = true
        }
    }
    val icon = when (feature) {
        AcademicFeature.Teachers -> Icons.Rounded.Badge
        AcademicFeature.CourseTimetable -> Icons.Rounded.CalendarMonth
        AcademicFeature.AcademicPlan -> Icons.Rounded.RocketLaunch
        AcademicFeature.AcademicProgress -> Icons.AutoMirrored.Rounded.TrendingUp
        else -> Icons.Rounded.Groups
    }
    val showSearch = feature != AcademicFeature.AcademicProgress && (!secondClassroom || pager.currentPage == 1 || isMyEventsPage)
    var personalQuery by rememberSaveable { mutableStateOf("") }
    Scaffold(topBar = {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val compact = if (feature == AcademicFeature.CourseTimetable) {
                val size = rememberTextMeasurer().measure(title, MaterialTheme.typography.titleLarge, maxLines = 1).size
                // 返回键、四个操作按钮及标题边距，按当前语言和字号预留空间。
                maxWidth < 272.dp + with(LocalDensity.current) { size.width.toDp() }
            } else false
            val inlineAuditFilter = maxWidth >= 260.dp + 160.dp * LocalDensity.current.fontScale
            PomTopAppBar(
                title = {
                    if (feature == AcademicFeature.CourseTimetable) Text(
                        if (auditSelection?.active == true) stringResource(Res.string.audit_batch_operations) else title,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    else Text(title)
                },
                navigationIcon = {
                    BackIconButton(onClick = {
                        if (auditSelection?.active == true) finishAuditSelection() else backStack.removeLastOrNull()
                    })
                },
                actions = {
                    if (auditSelection != null) SchoolAuditToolbar(auditSelection, auditedOnly, ::finishAuditSelection)
                    if (feature == AcademicFeature.CourseTimetable) {
                        if (auditSelection?.active != true) {
                            SchoolTimetableActions(
                                compact = compact,
                                onSemester = {
                                    backStack.add(SchoolSemesterRoute(state.semester.toString(), manageTimetables = true))
                                },
                                onManage = { backStack.add(SchoolTimetableDataRoute) },
                                onRefresh = viewModel::refresh,
                            )
                        }
                    } else AcademicRefreshAction(if (isMyEventsPage) refreshMyEvents else viewModel::refresh)
                },
                footer = {
                    if (labels.size > 1) {
                        StudyTabs(
                            labels,
                            pager.currentPage,
                            scrollable = feature == AcademicFeature.AcademicPlan || feature == AcademicFeature.Extracurricular,
                            showDivider = showSearch,
                        ) { i ->
                            scope.launch { pager.animateScrollToPage(i) }
                        }
                    }
                    if (feature == AcademicFeature.CourseTimetable) {
                        SchoolTimetableSearch(
                            query = query,
                            filters = schoolFilters,
                            inlineAuditFilter = inlineAuditFilter,
                            canAudit = account != null,
                            auditedOnly = auditedOnly,
                            onToggleAudited = {
                                auditedOnly = !auditedOnly
                                gridStates[0]?.requestScrollToItem(0)
                                if (backStack.lastOrNull().studyDetailRoute()?.schoolTimetable != null) backStack.removeLastOrNull()
                            },
                            source = state.catalog?.schoolTimetable,
                            onQuery = {
                                query = it
                                viewModel.setLocalQuery(it)
                                gridStates[0]?.requestScrollToItem(0)
                                if (backStack.lastOrNull().studyDetailRoute()?.schoolTimetable != null) backStack.removeLastOrNull()
                            },
                            onClearFilters = {
                                viewModel.setSchoolTimetableFilters(SchoolTimetableFilters())
                                gridStates[0]?.requestScrollToItem(0)
                                if (backStack.lastOrNull().studyDetailRoute()?.schoolTimetable != null) backStack.removeLastOrNull()
                            },
                        )
                        if (auditSelection != null) {
                            val motion = MaterialTheme.motionScheme
                            AnimatedVisibility(
                                visibleState = auditSelection.summaryVisibility,
                                enter = expandVertically(motion.fastSpatialSpec(), expandFrom = Alignment.Top) +
                                    fadeIn(motion.fastEffectsSpec()),
                                exit = shrinkVertically(motion.fastSpatialSpec(), shrinkTowards = Alignment.Top) +
                                    fadeOut(motion.fastEffectsSpec()),
                            ) {
                                SchoolAuditSummary(auditSelection, groups.firstOrNull()?.records.orEmpty())
                            }
                        }
                    } else if (showSearch) {
                        StudySearch(
                            if (isMyEventsPage) personalQuery else query, { newQuery ->
                                if (isMyEventsPage) personalQuery = newQuery else query = newQuery
                                if (secondClassroom) gridState?.requestScrollToItem(0)
                                if (feature == AcademicFeature.AcademicPlan) {
                                    gridState?.requestScrollToItem(0)
                                }
                            }, when (feature) {
                                AcademicFeature.Extracurricular -> stringResource(Res.string.search)
                                AcademicFeature.Teachers -> stringResource(Res.string.search_instructor_name)
                                else -> stringResource(Res.string.search_teaching_plan)
                            },
                            Modifier.padding(
                                start = 16.dp,
                                top = 16.dp,
                                end = 16.dp,
                                bottom = 8.dp
                            )
                        )
                    }
                    key(account, if (secondClassroom) pager.currentPage else null) {
                        if (isMyEventsPage) {
                            val status = myEventsCacheStatus.value
                            CachedAcademicTimestamp(status.timestamp, status.updating)
                        } else {
                            val pageState = if (secondClassroom) tabStates[pager.currentPage] else state
                            CachedAcademicTimestamp(
                                pageState?.cachedAtMillis,
                                updating = pageState?.updating == true,
                                manualRefresh = pageState?.refreshing == true,
                            )
                        }
                    }
                },
            )
        }
    }, floatingActionButton = { gridState?.let { BackToTopButton(it) } }) { padding ->
        PomPullToRefreshBox(
            state.refreshing && !isMyEventsPage,
            viewModel::refresh,
            contentPadding = padding,
            enabled = state.catalog != null && !isMyEventsPage
        ) {
            Column(Modifier.fillMaxSize().padding(padding.withoutBottom())) {
                HorizontalPager(
                    pager,
                    Modifier.weight(1f).fillMaxWidth(),
                    verticalAlignment = Alignment.Top
                ) { page ->
                    val pageState = if (feature == AcademicFeature.Extracurricular) tabStates[page]
                        ?: StudyCatalogState(tab = page) else state
                    val pageGroups =
                        (if (feature == AcademicFeature.CourseTimetable) schoolCatalog else pageState.catalog)?.groups.orEmpty()
                    val pageGridState = rememberLazyGridState()
                    DisposableEffect(page, pageGridState) {
                        gridStates[page] = pageGridState
                        onDispose { if (gridStates[page] === pageGridState) gridStates.remove(page) }
                    }
                    if (feature == AcademicFeature.Extracurricular && page == MY_EVENTS_TAB) {
                        MyEventsContent(
                            pageGridState,
                            myEventsRefresh,
                            personalQuery,
                            refreshMyEvents,
                            padding.calculateBottomPadding(),
                            myEventsCacheStatus,
                        )
                        return@HorizontalPager
                    }
                    when {
                        pageState.notLoggedIn && feature == AcademicFeature.CourseTimetable -> Column(
                            Modifier.fillMaxSize().padding(horizontal = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text(stringResource(Res.string.school_offline_hint))
                            Spacer(Modifier.height(16.dp))
                            Button(onClick = { backStack.add(SchoolTimetableDataRoute) }) {
                                Text(stringResource(Res.string.manage_local_timetables))
                            }
                            TextButton(onClick = { backStack.add(LoginRoute) }) { Text(stringResource(Res.string.login)) }
                        }
                        pageState.notLoggedIn -> NotLoggedInContent(onLogin = { backStack.add(if (feature == AcademicFeature.Extracurricular) SecondClassLoginRoute else LoginRoute) })
                        pageState.loading -> LoadingContent()
                        pageState.catalog == null && pageState.error != null -> Column(Modifier.fillMaxSize()) {
                            ErrorContent(pageState.error, modifier = Modifier.weight(1f))
                            TextButton(
                                onClick = { viewModel.load(feature, tab = page) },
                                modifier = Modifier.align(Alignment.CenterHorizontally)
                            ) { Text(stringResource(Res.string.retry)) }
                        }

                        else -> {
                            val records = remember(pageGroups, page, feature, query, classroomRules, courseNames) {
                                val pageRecords = when (feature) {
                                    AcademicFeature.AcademicPlan -> pageGroups.academicPlanRecords(page)
                                    AcademicFeature.Extracurricular -> pageGroups.firstOrNull()?.records.orEmpty()
                                    else -> pageGroups.getOrNull(page)?.records.orEmpty()
                                }
                                val keyword = if (secondClassroom && page != 1) "" else query.trim()
                                if (remoteSearch || feature == AcademicFeature.CourseTimetable || keyword.isEmpty()) pageRecords
                                else pageRecords.filter { record ->
                                    record.matchesStudyKeyword(keyword, classroomRules) ||
                                        feature == AcademicFeature.AcademicPlan && courseNames.matches(record.title, keyword)
                                }
                            }
                            if (auditSelection != null) {
                                KeepCoursePosition(auditSelection, pageGridState, records)
                            }
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                                val moreEvents = secondClassroom && page == 1 && pageState.catalog?.hasMore == true
                                if (records.isEmpty() && pageState.error == null && !moreEvents) EmptyContent(
                                    message = if (feature == AcademicFeature.CourseTimetable && (auditedOnly || schoolFilters.isActive || query.isNotBlank())) stringResource(
                                        Res.string.no_matching_sessions
                                    ) else if (query.isNotBlank()) stringResource(Res.string.no_matching_records) else stringResource(
                                        Res.string.no_records
                                    )
                                )
                                else LazyVerticalGrid(
                                    columns = GridCells.Adaptive(
                                        300.dp * LocalDensity.current.fontScale.coerceAtLeast(
                                            1f
                                        )
                                    ),
                                    modifier = Modifier.widthIn(max = 1100.dp).fillMaxSize(),
                                    state = pageGridState,
                                    contentPadding = PaddingValues(
                                        start = 16.dp,
                                        end = 16.dp,
                                        top = ToolbarContentSpacing,
                                        bottom = 16.dp + padding.calculateBottomPadding()
                                    ),
                                    verticalArrangement = Arrangement.spacedBy(if (feature == AcademicFeature.CourseTimetable) 8.dp else 10.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    itemsIndexed(
                                        records,
                                        key = { _, record -> record.id }) { index, record ->
                                        if (schoolText != null) {
                                            SchoolTimetableRow(
                                                record, schoolText.separator, auditSelection,
                                                captureAnchor = { pageGridState.courseAnchor(record.id) },
                                            ) {
                                                backStack.openStudyDetail(record.detail)
                                            }
                                            return@itemsIndexed
                                        }
                                        val categoryIcon = if (feature == AcademicFeature.Extracurricular) {
                                            record.secondClassroomCategoryIcon()
                                        } else null
                                        val recordIcon = categoryIcon ?: if (record.achievement != null) when {
                                            "思想" in record.title || "道德" in record.title -> Icons.Rounded.Verified
                                            "创新" in record.title -> Icons.Rounded.Lightbulb
                                            "志愿" in record.title || "社会" in record.title -> Icons.Rounded.VolunteerActivism
                                            "协作" in record.title || "交流" in record.title -> Icons.Rounded.Forum
                                            "艺术" in record.title || "文化" in record.title -> Icons.Rounded.Palette
                                            "健康" in record.title || "体育" in record.title -> Icons.Rounded.FitnessCenter
                                            "职业" in record.title -> Icons.Rounded.Work
                                            else -> icon
                                        } else icon
                                        StudyRecordCard(
                                            record, recordIcon, index,
                                            interactive = feature != AcademicFeature.Extracurricular || page != 0
                                        ) {
                                            if (feature == AcademicFeature.AcademicPlan || feature == AcademicFeature.Extracurricular) backStack.openAdaptiveStudyDetail(
                                                record.detail
                                            )
                                            else backStack.openStudyDetail(record.detail)
                                        }
                                    }
                                    if (pageState.error != null) item(span = {
                                        GridItemSpan(
                                            maxLineSpan
                                        )
                                    }) {
                                        TextButton(
                                            onClick = { if (pageState.catalog?.hasMore == true) viewModel.loadMore() else viewModel.refresh() },
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(stringResource(Res.string.load_failed_retry))
                                        }
                                    } else if (moreEvents) item(span = { GridItemSpan(maxLineSpan) }) {
                                        Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                                            PomLoadingIndicator(size = InlineLoadingIndicatorSize)
                                        }
                                        if (settledPage == page && state.tab == page && !pageState.loadingMore && !pageState.refreshing) {
                                            LaunchedEffect(pageState.page, query) {
                                                if (query.isNotBlank()) delay(350)
                                                viewModel.loadMore()
                                            }
                                        }
                                    } else if (remoteSearch) item(span = { GridItemSpan(maxLineSpan) }) {
                                        Box(
                                            Modifier.fillMaxWidth().padding(16.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (pageState.loadingMore) PomLoadingIndicator(size = InlineLoadingIndicatorSize)
                                            else if (pageState.catalog?.hasMore == false && records.isNotEmpty()) Text(
                                                stringResource(
                                                    Res.string.all_instructors_shown,
                                                    records.size
                                                ),
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SchoolTimetableActions(
    compact: Boolean,
    onSemester: () -> Unit,
    onManage: () -> Unit,
    onRefresh: () -> Unit,
) {
    val semester = stringResource(Res.string.switch_semester)
    val manage = stringResource(Res.string.manage_local_timetables)
    if (!compact) {
        IconButton(onClick = onSemester) { Icon(Icons.Rounded.CalendarMonth, semester) }
        IconButton(onClick = onManage) { Icon(Icons.Rounded.Storage, manage) }
        AcademicRefreshAction(onRefresh)
        return
    }
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }) {
            Icon(Icons.Rounded.MoreVert, stringResource(Res.string.timetable_more_actions))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text(semester) },
                leadingIcon = { Icon(Icons.Rounded.CalendarMonth, null) },
                onClick = { expanded = false; onSemester() },
            )
            DropdownMenuItem(
                text = { Text(manage) },
                leadingIcon = { Icon(Icons.Rounded.Storage, null) },
                onClick = { expanded = false; onManage() },
            )
            DropdownMenuItem(
                text = { Text(stringResource(Res.string.refresh)) },
                leadingIcon = { Icon(Icons.Rounded.Refresh, null) },
                onClick = { expanded = false; onRefresh() },
            )
        }
    }
}
