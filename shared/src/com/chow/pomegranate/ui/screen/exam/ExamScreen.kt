package com.chow.pomegranate.ui.screen.exam

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.ViewModelStoreProvider
import androidx.lifecycle.viewmodel.compose.rememberViewModelStoreOwner
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.result.ResultEffect
import com.chow.pomegranate.Res
import com.chow.pomegranate.campus_canton
import com.chow.pomegranate.campus_foshan
import com.chow.pomegranate.close_details
import com.chow.pomegranate.course_code_value
import com.chow.pomegranate.days_of_week
import com.chow.pomegranate.ended
import com.chow.pomegranate.exam_add
import com.chow.pomegranate.delete
import com.chow.pomegranate.edit
import com.chow.pomegranate.exam_manual_badge
import com.chow.pomegranate.exam_classroom
import com.chow.pomegranate.exam_data_manage
import com.chow.pomegranate.exam_import
import com.chow.pomegranate.exam_import_badge
import com.chow.pomegranate.exam_import_done
import com.chow.pomegranate.exam_import_guest
import com.chow.pomegranate.academic_program_college
import com.chow.pomegranate.campus
import com.chow.pomegranate.repository.ExamOption
import com.chow.pomegranate.exam_list_search
import com.chow.pomegranate.exam_schedule
import com.chow.pomegranate.exam_school_schedule
import com.chow.pomegranate.exam_show_imports
import com.chow.pomegranate.timetable_more_actions
import com.chow.pomegranate.exam_time
import com.chow.pomegranate.exam_upcoming
import com.chow.pomegranate.i18n.LocalAppLanguage
import com.chow.pomegranate.i18n.text
import com.chow.pomegranate.login
import com.chow.pomegranate.no_ended_exams
import com.chow.pomegranate.no_exam_schedule
import com.chow.pomegranate.no_matching_records
import com.chow.pomegranate.no_upcoming_exams
import com.chow.pomegranate.notice_filter_all
import com.chow.pomegranate.original_classroom
import com.chow.pomegranate.original_name
import com.chow.pomegranate.refresh
import com.chow.pomegranate.retry
import com.chow.pomegranate.search
import com.chow.pomegranate.service.academic.affairs.model.CourseExam
import com.chow.pomegranate.service.foundation.Campus
import com.chow.pomegranate.ui.component.*
import com.chow.pomegranate.ui.navigation.BottomSheetSceneStrategy
import com.chow.pomegranate.ui.navigation.LocalBackStack
import com.chow.pomegranate.ui.screen.campusmap.CampusMapLocationText
import com.chow.pomegranate.ui.screen.login.LoginRoute
import com.chow.pomegranate.utils.timeFormat
import com.chow.pomegranate.view_details
import kotlin.time.Clock
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.stringArrayResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@Serializable
data object ExamRoute : NavKey

@Serializable
internal data class ExamDetailRoute(val exam: CourseExam) : NavKey

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
fun EntryProviderScope<NavKey>.examEntry(stores: ViewModelStoreProvider) {
    examOverlayEntries(stores)
    entry<ExamRoute>(
        clazzContentKey = { ExamStoreKey },
        metadata = ListDetailSceneStrategy.listPane(
            sceneKey = "exam",
            detailPlaceholder = { StudyDetailPlaceholder() },
        ),
    ) { ExamScreen() }
    entry<ExamDetailRoute>(
        metadata = ListDetailSceneStrategy.detailPane(sceneKey = "exam") +
            BottomSheetSceneStrategy.adaptiveDetail(scrollBottomInset = true),
    ) { route ->
        val exam = route.exam
        val local = if (exam.imported || exam.manualId != null) {
            val owner = rememberViewModelStoreOwner(ExamStoreKey, stores, savedStateRegistryOwner = null)
            val model = koinViewModel<ExamViewModel>(viewModelStoreOwner = owner)
            val local by model.imports.collectAsState()
            local
        } else null
        val edit = local?.takeIf { exam in it.manual }?.let { ExamEditRoute(it.ownerKey, it.term, exam.manualId) }
        val alias = if (edit != null) manualCourseNames(local)[exam.courseName] else null
        ExamDetail(exam, local?.options?.firstOrNull { it.exam == exam }, edit, alias)
    }
}

@Composable
private fun examTimeNow(): LocalDateTime {
    val owner = LocalLifecycleOwner.current
    return produceState(Clock.System.now().toLocalDateTime(examZone), owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val instant = Clock.System.now()
                value = instant.toLocalDateTime(examZone)
                delay(60_000L - instant.toEpochMilliseconds() % 60_000L)
            }
        }
    }.value
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ExamScreen(viewModel: ExamViewModel = koinViewModel()) {
    val state by viewModel.uiState.collectAsState()
    AcademicRefreshFeedback(viewModel.refreshFailures)
    val refreshing by viewModel.isRefreshing.collectAsState()
    val semester by viewModel.semester.collectAsState()
    val language = LocalAppLanguage.current
    val backStack = LocalBackStack.current
    var filter by rememberSaveable { mutableIntStateOf(1) }
    val gridState = rememberLazyGridState()
    val layoutDirection = LocalLayoutDirection.current
    val detail = backStack.lastOrNull() as? ExamDetailRoute
    val selectedExam = if (isStudyTwoPane()) detail?.exam else null
    fun dismissDetail() {
        if (backStack.lastOrNull() is ExamDetailRoute) backStack.removeLastOrNull()
    }
    fun changeFilter(index: Int) {
        if (filter != index) {
            dismissDetail()
            filter = index
            gridState.requestScrollToItem(0)
        }
    }
    LaunchedEffect(state, detail) {
        val current = state
        if (detail == null || backStack.lastOrNull() != detail) return@LaunchedEffect
        if (current is ExamUiState.NotLoggedIn ||
            current is ExamUiState.Success && detail.exam !in current.examSchedule.exams
        ) dismissDetail()
    }
    val local by viewModel.imports.collectAsState()
    val active = local?.takeIf { it.term == semester }
    val aliases = if (active != null && active.manual.isNotEmpty()) manualCourseNames(active) else emptyMap()
    val snackbar = LocalSnackbarHostState.current
    val scope = rememberCoroutineScope()
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    fun openImports() {
        if (active == null) return
        dismissDetail()
        if (backStack.lastOrNull() != ExamRoute) return
        backStack.add(ExamDataRoute(active.ownerKey))
    }
    ResultEffect<ExamSelection> { result ->
        if (result.imported) scope.launch {
            snackbar.showSnackbar(language.text(Res.string.exam_import_done, result.term.toString()))
        }
        query = ""
        searching = false
        gridState.requestScrollToItem(0)
        viewModel.selectSemester(result.term)
    }
    Scaffold(
        topBar = {
            PomTopAppBar(
                title = {
                    val browsing = (state as? ExamUiState.Success)?.browsingTable == true
                    Text(stringResource(if (browsing) Res.string.exam_school_schedule else Res.string.exam_schedule))
                },
                navigationIcon = {
                    BackIconButton(onClick = {
                        dismissDetail()
                        backStack.removeLastOrNull()
                    })
                },
                actions = {
                    if (state is ExamUiState.Success) IconButton(onClick = {
                        searching = !searching
                        query = ""
                        dismissDetail()
                    }) {
                        Icon(Icons.Rounded.Search, stringResource(Res.string.search))
                    }
                    IconButton(enabled = active != null, onClick = { openImports() }) {
                        Icon(Icons.Rounded.Storage, stringResource(Res.string.exam_data_manage))
                    }
                    Box {
                        var menu by remember { mutableStateOf(false) }
                        val showImports by viewModel.showImportsWithOfficial.collectAsState()
                        IconButton(onClick = { menu = true }) {
                            Icon(Icons.Rounded.MoreVert, stringResource(Res.string.timetable_more_actions))
                        }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            if (active?.owner != null) DropdownMenuItem(
                                text = { Text(stringResource(Res.string.refresh)) },
                                leadingIcon = { Icon(Icons.Rounded.Refresh, null) },
                                onClick = {
                                    menu = false
                                    viewModel.refresh()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(Res.string.exam_add)) },
                                leadingIcon = { Icon(Icons.Rounded.Add, null) },
                                enabled = active != null,
                                onClick = {
                                    menu = false
                                    dismissDetail()
                                    if (active != null && backStack.lastOrNull() == ExamRoute) {
                                        backStack.add(ExamEditRoute(active.ownerKey, active.term))
                                    }
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(Res.string.exam_show_imports)) },
                                leadingIcon = { Icon(Icons.Rounded.Visibility, null) },
                                trailingIcon = { Checkbox(showImports, onCheckedChange = null) },
                                modifier = Modifier.semantics {
                                    role = Role.Checkbox
                                    toggleableState = ToggleableState(showImports)
                                },
                                onClick = { viewModel.setShowImportsWithOfficial(!showImports) },
                            )
                        }
                    }
                },
                footer = {
                    val current = state as? ExamUiState.Success
                    val motion = MaterialTheme.motionScheme
                    AnimatedVisibility(
                        visible = searching && current != null,
                        enter = expandVertically(motion.fastSpatialSpec(), expandFrom = Alignment.Top) +
                            fadeIn(motion.fastEffectsSpec()),
                        exit = shrinkVertically(motion.fastSpatialSpec(), shrinkTowards = Alignment.Top) +
                            fadeOut(motion.fastEffectsSpec()),
                    ) {
                        StudySearch(
                            query, { query = it; gridState.requestScrollToItem(0) },
                            stringResource(Res.string.exam_list_search),
                            Modifier.padding(horizontal = 16.dp).padding(top = 8.dp),
                        )
                    }
                    if (current != null) LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val labels = listOf(Res.string.notice_filter_all, Res.string.exam_upcoming, Res.string.ended)
                        items(labels.size) { index ->
                            FilterChip(
                                selected = filter == index,
                                onClick = { changeFilter(index) },
                                label = { Text(stringResource(labels[index])) },
                            )
                        }
                    }
                    key(semester) {
                        CachedAcademicTimestamp(current?.cachedAtMillis, updating = current?.syncing == true, manualRefresh = refreshing)
                    }
                },
            )
        },
        floatingActionButton = { BackToTopButton(gridState) }) { padding ->
        PomPullToRefreshBox(
            refreshing && state is ExamUiState.Success,
            viewModel::refresh,
            contentPadding = padding,
            enabled = state is ExamUiState.Success && active?.owner != null
        ) {
            when (val current = state) {
                ExamUiState.Loading -> LoadingContent(contentPadding = padding)
                ExamUiState.NotLoggedIn -> Column(
                    Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        stringResource(Res.string.exam_import_guest),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    FilledTonalButton(enabled = active != null, onClick = { openImports() }) {
                        Icon(Icons.Rounded.FolderOpen, null, Modifier.size(ButtonDefaults.IconSize))
                        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                        Text(stringResource(Res.string.exam_import))
                    }
                    TextButton(onClick = { backStack.add(LoginRoute) }) { Text(stringResource(Res.string.login)) }
                }

                is ExamUiState.Error -> Column(
                    Modifier.fillMaxSize().padding(padding),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    ErrorContent(
                        current.throwable,
                        Modifier.weight(1f)
                    ); TextButton(onClick = viewModel::refresh) { Text(stringResource(Res.string.retry)) }
                }

                is ExamUiState.Success -> {
                    val now = examTimeNow()
                    val ordered = remember(current.examSchedule, filter) {
                        val byTime = compareBy<CourseExam> { it.startTime }
                        val order = if (filter == 2) byTime.reversed() else byTime
                        current.examSchedule.exams.sortedWith(
                            order.thenBy { it.imported }.thenBy { it.courseName }.thenBy { it.courseId },
                        )
                    }
                    val replacements = LocalCourseNameReplacements.current
                    val exams = remember(ordered, filter, now, query, replacements, aliases) {
                        when (filter) {
                            1 -> ordered.filter { it.endTime > now }
                            2 -> ordered.filter { it.endTime <= now }
                            else -> ordered
                        }.filter { exam ->
                            exam.matchesExamQuery(query) || replacements.matches(exam.courseName, query.trim()) ||
                                (exam.manualId != null && aliases[exam.courseName]?.contains(query.trim(), true) == true)
                        }
                    }
                    val next = if (current.browsingTable) -1 else exams.indexOfFirst { it.endTime > now }
                    Box(
                        Modifier.fillMaxSize().padding(
                            start = padding.calculateStartPadding(layoutDirection),
                            top = padding.calculateTopPadding(),
                            end = padding.calculateEndPadding(layoutDirection),
                        ).consumeWindowInsets(padding), contentAlignment = Alignment.TopCenter
                    ) {
                        if (exams.isEmpty()) EmptyContent(
                            contentPadding = PaddingValues(bottom = padding.calculateBottomPadding()),
                            message = if (query.isNotBlank()) stringResource(Res.string.no_matching_records) else when (filter) {
                                1 -> stringResource(Res.string.no_upcoming_exams); 2 -> stringResource(
                                    Res.string.no_ended_exams
                                ); else -> stringResource(Res.string.no_exam_schedule)
                            }
                        )
                        else LazyVerticalGrid(
                            GridCells.Adaptive(
                                300.dp * LocalDensity.current.fontScale.coerceAtLeast(
                                    1f
                                )
                            ),
                            Modifier.widthIn(max = 1100.dp).fillMaxSize(),
                            state = gridState,
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                top = ToolbarContentSpacing,
                                bottom = 16.dp + padding.calculateBottomPadding()
                            ),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            // Keep the visible position when a later batch inserts earlier exams above it.
                            itemsIndexed(
                                exams,
                                span = { index, _ -> GridItemSpan(if (index == next) maxLineSpan else 1) },
                            ) { index, exam ->
                                ExamCard(
                                    exam, now,
                                    alias = if (exam.manualId != null) aliases[exam.courseName] else null,
                                    featured = index == next,
                                    isSelected = exam == selectedExam,
                                    modifier = Modifier.animateItem(),
                                ) {
                                    if (current.browsingTable) {
                                        val option = active?.options?.firstOrNull { it.exam == exam }
                                        if (active != null && option != null && backStack.lastOrNull() == ExamRoute) {
                                            backStack.add(ExamClassesRoute(active.ownerKey, semester, option.row))
                                        }
                                        return@ExamCard
                                    }
                                    val route = ExamDetailRoute(exam)
                                    when (backStack.lastOrNull()) {
                                        route -> Unit
                                        is ExamDetailRoute -> backStack[backStack.lastIndex] = route
                                        ExamRoute -> backStack.add(route)
                                        else -> Unit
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
private fun ExamCard(
    exam: CourseExam,
    now: LocalDateTime,
    alias: String?,
    featured: Boolean,
    isSelected: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val accent = if (exam.endTime <= now) colors.onSurfaceVariant else colors.primary
    val date = exam.startTime.date
    val weekday = stringArrayResource(Res.array.days_of_week)[date.dayOfWeek.ordinal]
    val dateText = if (!featured && date.year == now.year) date.toString().substringAfter('-') else date.toString()
    val detailLabel = stringResource(Res.string.view_details)
    val background by animateColorAsState(
        if (featured) colors.tertiaryContainer else colors.surfaceContainerLow,
        label = "Exam highlight",
    )
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().semantics {
            selected = isSelected
            onClick(label = detailLabel, action = null)
        },
        border = if (isSelected) BorderStroke(2.dp, colors.primary) else null,
        shape = MaterialTheme.shapes.large,
        color = background,
        contentColor = if (featured) colors.onTertiaryContainer else colors.onSurface,
    ) {
        Box {
            val badge = exam.badge()
            val badgeSpace = if (badge == null) 0.dp else {
                val width = rememberTextMeasurer().measure(badge, typography.labelSmall).size.width
                with(LocalDensity.current) { width.toDp() + 12.dp }
            }
            Column(
                Modifier.fillMaxWidth().animateContentSize().padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (featured) {
                    FeaturedExam(exam, now, "$dateText · $weekday", badgeSpace, alias)
                } else {
                    FlowRow(
                        Modifier.fillMaxWidth().padding(end = badgeSpace),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        ExamTitle(exam, Modifier.padding(end = 10.dp), alias = alias)
                        Text(exam.timeRange(), color = accent, style = typography.titleSmall)
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text("$dateText · $weekday", style = typography.bodyMedium, color = colors.onSurfaceVariant)
                        val location = exam.locationText()
                        if (location.isNotBlank()) Text(location, style = typography.bodyMedium, color = colors.onSurfaceVariant)
                    }
                }
            }
            if (badge != null) Surface(
                modifier = Modifier.align(Alignment.TopEnd),
                shape = RoundedCornerShape(bottomStart = 12.dp),
                color = if (featured) colors.tertiary else colors.tertiaryContainer,
                contentColor = if (featured) colors.onTertiary else colors.onTertiaryContainer,
            ) {
                Text(badge, Modifier.padding(horizontal = 9.dp, vertical = 3.dp), style = typography.labelSmall)
            }
        }
    }
}

@Composable
private fun CourseExam.badge() = when {
    imported -> stringResource(Res.string.exam_import_badge)
    manualId != null -> stringResource(Res.string.exam_manual_badge)
    else -> null
}

@Composable
internal fun ExamTitle(
    exam: CourseExam,
    modifier: Modifier = Modifier,
    originalName: String? = null,
    alias: String? = null,
) {
    val colors = MaterialTheme.colorScheme
    val name = courseNameText(exam.courseName, alias)
    FlowRow(
        modifier, horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Text(name, style = if (originalName != null) MaterialTheme.typography.headlineSmall
            else MaterialTheme.typography.titleMedium)
        val badge = exam.badge()
        if (originalName != null && badge != null) Surface(
            color = colors.tertiaryContainer,
            contentColor = colors.onTertiaryContainer,
            shape = MaterialTheme.shapes.small,
        ) {
            Text(badge, Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                style = MaterialTheme.typography.labelSmall)
        }
    }
    if (originalName != null && name != originalName) Text(
        stringResource(Res.string.original_name, originalName),
        style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
    )
}

@Composable
private fun FeaturedExam(exam: CourseExam, now: LocalDateTime, date: String, badgeSpace: Dp, alias: String?) {
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    FlowRow(
        Modifier.fillMaxWidth().padding(end = badgeSpace),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        FlowRow(
            Modifier.padding(end = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            ExamTitle(exam, alias = alias)
            if (exam.courseId.isNotBlank()) {
                Text(
                    stringResource(Res.string.course_code_value, exam.courseId),
                    style = typography.bodySmall, color = colors.onSurfaceVariant,
                )
            }
        }
        Surface(shape = MaterialTheme.shapes.small, color = colors.tertiary, contentColor = colors.onTertiary) {
            ProvideTextStyle(typography.labelSmall) {
                ExamCountdown(exam, now, Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
            }
        }
    }
    FeaturedExamLine(Icons.Rounded.Schedule, exam.timeRange(), date)
    if (exam.imported) {
        if (exam.importedCampuses.isNotEmpty()) FeaturedExamLine(Icons.Rounded.LocationOn, exam.locationText(), "")
        return
    }
    val room = classroomText(exam.classroom)
    val campus = exam.campusText()
    if (room.isNotBlank() || campus.isNotBlank()) FeaturedExamLine(
        Icons.Rounded.LocationOn,
        room.ifBlank { campus },
        if (room.isNotBlank()) campus else "",
    )
}

@Composable
private fun FeaturedExamLine(icon: ImageVector, value: String, supporting: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(icon, contentDescription = null, modifier = Modifier.padding(top = 2.dp).size(20.dp))
        FlowRow(
            Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(value, style = MaterialTheme.typography.titleMedium, fontSize = 18.sp)
            if (supporting.isNotBlank()) {
                Text(supporting, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun ExamCountdown(exam: CourseExam, now: LocalDateTime, modifier: Modifier = Modifier) {
    val label = exam.countdownAt(now)?.let {
        stringResource(it.label, stringResource(it.duration, *it.values))
    } ?: stringResource(Res.string.ended)
    AnimatedContent(
        targetState = label,
        modifier = modifier,
        transitionSpec = {
            (fadeIn(tween(180, delayMillis = 60)) + slideInVertically(tween(240)) { it / 3 })
                .togetherWith(fadeOut(tween(120)) + slideOutVertically(tween(160)) { -it / 3 })
        },
        label = "Exam countdown",
    ) { text -> Text(text) }
}

internal fun CourseExam.timeRange(): String =
    "${timeFormat.format(startTime.time)}–${timeFormat.format(endTime.time)}"

@Composable
private fun CourseExam.campusText(): String =
    when (campus) {
        Campus.Canton -> stringResource(Res.string.campus_canton)
        Campus.Foshan -> stringResource(Res.string.campus_foshan)
        null -> ""
    }

@Composable
private fun CourseExam.locationText(room: String = classroomText(classroom)): String =
    if (imported) importedCampuses.joinToString("、")
    else listOf(campusText(), room).filter { it.isNotBlank() }.joinToString(" · ")

@Composable
private fun ExamLocationLink(exam: CourseExam) {
    val room = classroomText(exam.classroom)
    CampusMapLocationText(
        text = exam.locationText(room),
        location = exam.classroom,
        campus = exam.campus,
        style = MaterialTheme.typography.titleLarge,
    )
    if (room != exam.classroom && exam.classroom.isNotBlank()) {
        Text(
            stringResource(Res.string.original_classroom, exam.classroom),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// The sheet already handles the IME. Keep system bars inside the scrollable content.
@Composable
internal fun examBottomInset() = WindowInsets.systemBars.union(WindowInsets.displayCutout)
    .asPaddingValues().calculateBottomPadding()

@Composable
private fun ExamDetail(exam: CourseExam, option: ExamOption?, edit: ExamEditRoute?, alias: String?) {
    val stack = LocalBackStack.current
    val pane = isStudyTwoPane()
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val now = examTimeNow()
    val date = exam.startTime.date
    val weekday = stringArrayResource(Res.array.days_of_week)[date.dayOfWeek.ordinal]
    Box(
        if (pane) Modifier.fillMaxSize().windowInsetsPadding(
            WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
        ) else Modifier.fillMaxWidth(),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            Modifier.widthIn(max = 640.dp).fillMaxWidth(),
            contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = if (pane) 24.dp else 0.dp, bottom = 28.dp + examBottomInset()),
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            ExamTitle(exam, Modifier.semantics { heading() }, originalName = option?.originalName ?: exam.courseName, alias = alias)
                            if (exam.courseId.isNotBlank()) {
                                Text(
                                    stringResource(Res.string.course_code_value, exam.courseId),
                                    style = typography.bodyMedium, color = colors.onSurfaceVariant,
                                )
                            }
                        }
                        if (edit?.id != null) {
                            IconButton(onClick = {
                                if (stack.lastOrNull() == ExamDetailRoute(exam)) {
                                    stack.add(ExamRemoveRoute(edit.owner, edit.term, edit.id))
                                }
                            }) {
                                Icon(Icons.Rounded.DeleteOutline, stringResource(Res.string.delete), tint = colors.error)
                            }
                            IconButton(onClick = {
                                if (stack.lastOrNull() == ExamDetailRoute(exam)) stack.add(edit)
                            }) {
                                Icon(Icons.Rounded.Edit, stringResource(Res.string.edit))
                            }
                        }
                        if (pane) IconButton(onClick = {
                            if (stack.lastOrNull() == ExamDetailRoute(exam)) stack.removeLastOrNull()
                        }) {
                            Icon(Icons.Rounded.Close, stringResource(Res.string.close_details))
                        }
                    }
                    Surface(shape = MaterialTheme.shapes.large, color = colors.secondaryContainer) {
                        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            FlowRow(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(stringResource(Res.string.exam_time), Modifier.padding(end = 8.dp), style = typography.labelLarge)
                                ProvideTextStyle(typography.labelLarge) { ExamCountdown(exam, now) }
                            }
                            Text(exam.timeRange(), style = typography.headlineMedium)
                            Text("$date · $weekday", style = typography.bodyLarge)
                        }
                    }
                    if (exam.imported) {
                        Column(Modifier.padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            ExamInfoRow(stringResource(Res.string.academic_program_college), option?.departments.orEmpty())
                            ExamInfoRow(stringResource(Res.string.campus), exam.importedCampuses.toSet())
                        }
                    } else if (exam.locationText().isNotBlank()) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(stringResource(Res.string.exam_classroom), style = typography.labelLarge, color = colors.onSurfaceVariant)
                        ExamLocationLink(exam)
                    }
                }
            }
            if (option != null) examClassGroups(option)
        }
    }
}
