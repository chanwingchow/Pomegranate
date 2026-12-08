package com.chow.pomegranate.ui.screen.exam

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.chow.pomegranate.Res
import com.chow.pomegranate.campus_canton
import com.chow.pomegranate.campus_foshan
import com.chow.pomegranate.course_code_value
import com.chow.pomegranate.dated_exam_count
import com.chow.pomegranate.ended
import com.chow.pomegranate.exam_count
import com.chow.pomegranate.exam_schedule
import com.chow.pomegranate.exam_upcoming
import com.chow.pomegranate.no_ended_exams
import com.chow.pomegranate.no_exam_schedule
import com.chow.pomegranate.no_upcoming_exams
import com.chow.pomegranate.notice_filter_all
import com.chow.pomegranate.original_classroom
import com.chow.pomegranate.refresh
import com.chow.pomegranate.retry
import com.chow.pomegranate.service.academic.affairs.model.CourseExam
import com.chow.pomegranate.service.foundation.Campus
import com.chow.pomegranate.ui.component.*
import com.chow.pomegranate.ui.navigation.LocalBackStack
import com.chow.pomegranate.ui.screen.feature.AcademicSemesterChip
import com.chow.pomegranate.ui.screen.campusmap.CampusMapLocationText
import com.chow.pomegranate.ui.screen.login.LoginRoute
import com.chow.pomegranate.utils.timeFormat
import kotlin.time.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

@Serializable
data object ExamRoute : NavKey

fun EntryProviderScope<NavKey>.examEntry() {
    entry<ExamRoute> { ExamScreen() }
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
    Scaffold(
        topBar = {
            PomTopAppBar(
                title = { Text(stringResource(Res.string.exam_schedule)) },
                navigationIcon = { BackIconButton(onClick = { backStack.removeLastOrNull() }) },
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
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        item {
                            AcademicSemesterChip(semester, savedSemesters) { selected ->
                                if (selected != semester) filter = 0
                                viewModel.selectSemester(selected)
                            }
                        }
                        items(3) { index ->
                            FilterChip(
                                selected = filter == index,
                                onClick = { filter = index },
                                label = {
                                    Text(
                                        listOf(
                                            stringResource(Res.string.notice_filter_all),
                                            stringResource(Res.string.exam_upcoming),
                                            stringResource(Res.string.ended)
                                        )[index]
                                    )
                                },
                                leadingIcon = if (filter == index) ({
                                    Icon(
                                        Icons.Rounded.Check,
                                        null,
                                        Modifier.size(18.dp)
                                    )
                                }) else null,
                            )
                        }
                    }
                    (state as? ExamUiState.Success)?.let { current ->
                        CachedAcademicTimestamp(
                            current.cachedAtMillis,
                            Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                        )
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
                    val now = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())
                    val exams = current.examSchedule.exams.filter {
                        when (filter) {
                            1 -> it.endTime > now; 2 -> it.endTime <= now; else -> true
                        }
                    }.sortedBy { it.startTime }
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
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                if (LocalDensity.current.fontScale > 1.3f) Column(
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        current.examSchedule.semester.toString(),
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        stringResource(Res.string.exam_count, exams.size),
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                } else Text(
                                    stringResource(
                                        Res.string.dated_exam_count,
                                        current.examSchedule.semester,
                                        exams.size
                                    ), style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            itemsIndexed(exams) { index, exam -> ExamCard(exam, index) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExamCard(exam: CourseExam, index: Int) {
    val largeText = LocalDensity.current.fontScale > 1.3f
    val time = "${timeFormat.format(exam.startTime.time)}–${timeFormat.format(exam.endTime.time)}"
    val room = classroomText(exam.classroom)
    val location = "${
        if (exam.campus == Campus.Canton) stringResource(Res.string.campus_canton) else stringResource(
            Res.string.campus_foshan
        )
    } · $room"
    val information: @Composable () -> Unit = {
        if (largeText) {
            Text(exam.startTime.date.toString(), style = MaterialTheme.typography.bodyLarge)
            Text(time, style = MaterialTheme.typography.bodyLarge)
        } else Text("${exam.startTime.date} · $time", style = MaterialTheme.typography.bodyLarge)
        CampusMapLocationText(
            text = location,
            location = exam.classroom,
            campus = exam.campus,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (room != exam.classroom) Text(
            stringResource(Res.string.original_classroom, exam.classroom),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            stringResource(Res.string.course_code_value, exam.courseId),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = androidx.compose.foundation.BorderStroke(
            .5.dp,
            MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Column(
            Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = if (largeText) Alignment.CenterVertically else Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ExpressiveIconBadge(
                    Icons.Rounded.Event,
                    index,
                    false,
                    Modifier.size(36.dp),
                    iconSize = 20.dp
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        courseNameText(exam.courseName),
                        style = MaterialTheme.typography.titleMedium
                    )
                    if (!largeText) information()
                }
            }
            if (largeText) information()
        }
    }
}
