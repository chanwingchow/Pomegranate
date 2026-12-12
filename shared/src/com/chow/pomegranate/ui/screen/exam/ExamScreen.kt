package com.chow.pomegranate.ui.screen.exam

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.chow.pomegranate.Res
import com.chow.pomegranate.campus_canton
import com.chow.pomegranate.campus_foshan
import com.chow.pomegranate.close_details
import com.chow.pomegranate.course_code_value
import com.chow.pomegranate.days_of_week
import com.chow.pomegranate.ended
import com.chow.pomegranate.exam_classroom
import com.chow.pomegranate.exam_schedule
import com.chow.pomegranate.exam_time
import com.chow.pomegranate.exam_upcoming
import com.chow.pomegranate.no_ended_exams
import com.chow.pomegranate.no_exam_schedule
import com.chow.pomegranate.no_upcoming_exams
import com.chow.pomegranate.notice_filter_all
import com.chow.pomegranate.original_classroom
import com.chow.pomegranate.refresh
import com.chow.pomegranate.login
import com.chow.pomegranate.updating
import com.chow.pomegranate.sync_completed
import com.chow.pomegranate.retry
import com.chow.pomegranate.service.academic.affairs.model.CourseExam
import com.chow.pomegranate.service.foundation.Campus
import com.chow.pomegranate.ui.component.*
import com.chow.pomegranate.ui.navigation.BottomSheetSceneStrategy
import com.chow.pomegranate.ui.navigation.LocalBackStack
import com.chow.pomegranate.ui.screen.campusmap.CampusMapLocationText
import com.chow.pomegranate.ui.screen.feature.AcademicSemesterChip
import com.chow.pomegranate.ui.screen.login.LoginRoute
import com.chow.pomegranate.utils.timeFormat
import com.chow.pomegranate.view_details
import kotlin.time.Clock
import kotlinx.coroutines.delay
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
fun EntryProviderScope<NavKey>.examEntry() {
    entry<ExamRoute>(
        metadata = ListDetailSceneStrategy.listPane(
            sceneKey = "exam",
            detailPlaceholder = { StudyDetailPlaceholder() },
        ),
    ) { ExamScreen() }
    entry<ExamDetailRoute>(
        metadata = ListDetailSceneStrategy.detailPane(sceneKey = "exam") +
            BottomSheetSceneStrategy.adaptiveDetail(),
    ) { ExamDetail(it.exam) }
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

@Composable
private fun ExamScreen(viewModel: ExamViewModel = koinViewModel()) {
    val state by viewModel.uiState.collectAsState()
    AcademicRefreshFeedback(viewModel.refreshFailures)
    val refreshing by viewModel.isRefreshing.collectAsState()
    val semester by viewModel.semester.collectAsState()
    val savedSemesters by viewModel.savedSemesters.collectAsState()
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
    Scaffold(
        topBar = {
            PomTopAppBar(
                title = { Text(stringResource(Res.string.exam_schedule)) },
                navigationIcon = {
                    BackIconButton(onClick = {
                        dismissDetail()
                        backStack.removeLastOrNull()
                    })
                },
                actions = {
                    IconButton(onClick = viewModel::refresh) {
                        Icon(
                            Icons.Rounded.Refresh,
                            stringResource(Res.string.refresh)
                        )
                    }
                },
                footer = {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        item {
                            AcademicSemesterChip(semester, savedSemesters) { selected ->
                                if (selected != semester) {
                                    dismissDetail()
                                    filter = 0
                                    gridState.requestScrollToItem(0)
                                }
                                viewModel.selectSemester(selected)
                            }
                        }
                        val labels = listOf(Res.string.notice_filter_all, Res.string.exam_upcoming, Res.string.ended)
                        items(labels.size) { index ->
                            FilterChip(
                                selected = filter == index,
                                onClick = { changeFilter(index) },
                                label = { Text(stringResource(labels[index])) },
                            )
                        }
                    }
                    (state as? ExamUiState.Success)?.let { current ->
                        Row(
                            Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (current.cachedAtMillis != null) {
                                CachedAcademicTimestamp(current.cachedAtMillis, Modifier.weight(1f, fill = false))
                            }
                            when {
                                current.loginRequired -> TextButton(onClick = { backStack.add(LoginRoute) }) {
                                    Text(stringResource(Res.string.login))
                                }
                                current.syncing -> Text(
                                    stringResource(Res.string.updating), style = MaterialTheme.typography.labelMedium,
                                )
                                current.cachedAtMillis == null -> Text(
                                    stringResource(Res.string.sync_completed), style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                },
            )
        },
        floatingActionButton = { BackToTopButton(gridState) }) { padding ->
        PomPullToRefreshBox(
            refreshing && state is ExamUiState.Success,
            viewModel::refresh,
            contentPadding = padding,
            enabled = state is ExamUiState.Success
        ) {
            when (val current = state) {
                ExamUiState.Loading -> LoadingContent(contentPadding = padding)
                ExamUiState.NotLoggedIn -> NotLoggedInContent(
                    onLogin = { backStack.add(LoginRoute) },
                    contentPadding = padding
                )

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
                    val ordered = remember(current.examSchedule) {
                        current.examSchedule.exams.withIndex().sortedBy { it.value.startTime }
                    }
                    val exams = remember(ordered, filter, now) {
                        when (filter) {
                            1 -> ordered.filter { it.value.endTime > now }
                            2 -> ordered.filter { it.value.endTime <= now }.asReversed()
                            else -> ordered
                        }
                    }
                    val next = exams.indexOfFirst { it.value.endTime > now }
                    Box(
                        Modifier.fillMaxSize().padding(
                            start = padding.calculateStartPadding(layoutDirection),
                            top = padding.calculateTopPadding(),
                            end = padding.calculateEndPadding(layoutDirection),
                        ).consumeWindowInsets(padding), contentAlignment = Alignment.TopCenter
                    ) {
                        if (exams.isEmpty()) EmptyContent(
                            contentPadding = PaddingValues(bottom = padding.calculateBottomPadding()),
                            message = when (filter) {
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
                            itemsIndexed(
                                exams,
                                key = { _, item -> item.index },
                                span = { index, _ -> GridItemSpan(if (index == next) maxLineSpan else 1) },
                            ) { index, item ->
                                val exam = item.value
                                ExamCard(
                                    exam, now,
                                    featured = index == next,
                                    isSelected = exam == selectedExam,
                                    modifier = Modifier.animateItem(),
                                ) {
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
        Column(
            Modifier.fillMaxWidth().animateContentSize().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (featured) {
                FeaturedExam(exam, now, "$dateText · $weekday")
            } else {
                FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        courseNameText(exam.courseName), Modifier.padding(end = 10.dp),
                        style = typography.titleMedium,
                    )
                    Text(exam.timeRange(), color = accent, style = typography.titleSmall)
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text("$dateText · $weekday", style = typography.bodyMedium, color = colors.onSurfaceVariant)
                    Text(exam.locationText(), style = typography.bodyMedium, color = colors.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun FeaturedExam(exam: CourseExam, now: LocalDateTime, date: String) {
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        FlowRow(
            Modifier.padding(end = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(courseNameText(exam.courseName), style = typography.titleMedium)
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
    val room = classroomText(exam.classroom)
    val original = exam.classroom.takeIf { it.isNotBlank() && it != room }
    val campus = exam.campusText()
    FeaturedExamLine(
        Icons.Rounded.LocationOn,
        room.ifBlank { campus },
        listOfNotNull(campus.takeIf { room.isNotBlank() }, original).joinToString(" · "),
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

private fun CourseExam.timeRange(): String =
    "${timeFormat.format(startTime.time)}–${timeFormat.format(endTime.time)}"

@Composable
private fun CourseExam.campusText(): String =
    stringResource(if (campus == Campus.Canton) Res.string.campus_canton else Res.string.campus_foshan)

@Composable
private fun CourseExam.locationText(room: String = classroomText(classroom)): String =
    listOf(campusText(), room).filter { it.isNotBlank() }.joinToString(" · ")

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

@Composable
private fun ExamDetail(exam: CourseExam) {
    val stack = LocalBackStack.current
    val pane = isStudyTwoPane()
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val now = examTimeNow()
    val date = exam.startTime.date
    val weekday = stringArrayResource(Res.array.days_of_week)[date.dayOfWeek.ordinal]
    Box(
        if (pane) Modifier.fillMaxSize().safeDrawingPadding() else Modifier.fillMaxWidth(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            Modifier.widthIn(max = 640.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp).padding(top = if (pane) 24.dp else 0.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        courseNameText(exam.courseName),
                        Modifier.semantics { heading() },
                        style = typography.headlineSmall,
                    )
                    if (exam.courseId.isNotBlank()) {
                        Text(
                            stringResource(Res.string.course_code_value, exam.courseId),
                            style = typography.bodyMedium, color = colors.onSurfaceVariant,
                        )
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
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(Res.string.exam_classroom), style = typography.labelLarge, color = colors.onSurfaceVariant)
                ExamLocationLink(exam)
            }
        }
    }
}
