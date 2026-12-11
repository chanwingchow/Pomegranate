package com.chow.pomegranate.ui.screen.feature

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.chow.pomegranate.Res
import com.chow.pomegranate.audit_course_already_enrolled
import com.chow.pomegranate.audit_course_local_hint
import com.chow.pomegranate.details
import com.chow.pomegranate.no_details_available
import com.chow.pomegranate.retry
import com.chow.pomegranate.repository.TimetableRepository
import com.chow.pomegranate.repository.matchesEnrolledMeeting
import com.chow.pomegranate.session.SessionManager
import com.chow.pomegranate.ui.component.*
import com.chow.pomegranate.ui.navigation.LocalBackStack
import com.chow.pomegranate.ui.screen.main.timetable.AuditCourseButton
import com.chow.pomegranate.ui.screen.main.timetable.TIMETABLE_ROW_COUNT
import kotlinx.coroutines.flow.combine
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

@Composable
internal fun StudyDetailScreen(
    route: StudyDetailRoute,
    viewModel: StudyDetailViewModel = koinViewModel()
) {
    if (route.academicProgress != null) {
        AcademicProgressDetailScreen(route)
        return
    }
    val backStack = LocalBackStack.current
    val state by viewModel.state.collectAsState()
    val sections =
        if (route.teacherId == null && route.eventId == null) route.sections else state.takeIf { it.route == route }?.sections
    val error = state.takeIf { it.route == route }?.error
    LaunchedEffect(route) { viewModel.load(route) }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val twoPane = isStudyTwoPane()
    val schoolTimetable = route.schoolTimetable
    val account = if (schoolTimetable != null) {
        val session = koinInject<SessionManager>()
        val activeAccount by remember(session) { session.localAccount }.collectAsState(initial = null)
        activeAccount
    } else null
    val timetableCourses = if (account != null && schoolTimetable != null) {
        val repository = koinInject<TimetableRepository>()
        key(account, schoolTimetable.semester) {
            val courses by remember(repository) {
                combine(
                    repository.observeAuditedCourses(account, schoolTimetable.semester),
                    repository.observeEnrolledCourses(account, schoolTimetable.semester),
                ) { audited, enrolled -> audited.toSet() to enrolled }
            }.collectAsState(initial = null)
            courses
        }
    } else null
    Scaffold(topBar = {
        PomTopAppBar(title = { Text(stringResource(Res.string.details)) }, navigationIcon = {
            if (!twoPane) BackIconButton(onClick = { backStack.removeLastOrNull() })
        })
    }, floatingActionButton = { BackToTopButton(listState) }, bottomBar = {
        if (route.action != null) Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
            StudyCourseActionButton(
                route,
                Modifier.navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp)
            )
        }
    }) { padding ->
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            when {
                error != null -> Column(
                    Modifier.fillMaxSize().padding(padding),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    ErrorContent(error, modifier = Modifier.weight(1f))
                    TextButton(onClick = { viewModel.load(route, force = true) }) {
                        Text(
                            stringResource(Res.string.retry)
                        )
                    }
                }

                sections == null -> LoadingContent(contentPadding = padding)
                sections.isEmpty() -> EmptyContent(
                    contentPadding = padding,
                    message = stringResource(Res.string.no_details_available)
                )

                else -> LazyColumn(
                    Modifier.widthIn(max = 800.dp).fillMaxSize(),
                    state = listState,
                    contentPadding = padding + PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp)
                ) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                studyTitleText(route),
                                style = MaterialTheme.typography.headlineSmall
                            )
                            if (route.summary.isNotBlank()) Text(
                                route.summary, style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (schoolTimetable != null) Text(
                                stringResource(Res.string.audit_course_local_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    if (schoolTimetable == null) {
                        items(sections.filter { it.fields.isNotEmpty() }) { StudySectionContent(it) }
                    } else {
                        itemsIndexed(sections) { index, section ->
                            val course = schoolTimetable.courses[index]
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                StudySectionContent(section)
                                if (account != null && timetableCourses != null &&
                                    course.sections.any { it in 1..TIMETABLE_ROW_COUNT * 2 }
                                ) {
                                    val (audited, enrolled) = timetableCourses
                                    val added = course.copy(isAudited = true) in audited
                                    val alreadyEnrolled = enrolled.any(course::matchesEnrolledMeeting)
                                    if (alreadyEnrolled) Text(
                                        stringResource(Res.string.audit_course_already_enrolled),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    if (added || !alreadyEnrolled) {
                                        AuditCourseButton(account, schoolTimetable.semester, course, added)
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
