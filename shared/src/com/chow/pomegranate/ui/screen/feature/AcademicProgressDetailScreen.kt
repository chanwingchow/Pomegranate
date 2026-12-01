package com.chow.pomegranate.ui.screen.feature

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import com.chow.pomegranate.Res
import com.chow.pomegranate.academic_progress
import com.chow.pomegranate.close_details
import com.chow.pomegranate.collapse_course_info
import com.chow.pomegranate.completed
import com.chow.pomegranate.completion_status
import com.chow.pomegranate.course_count
import com.chow.pomegranate.course_id
import com.chow.pomegranate.credit_fraction
import com.chow.pomegranate.credits
import com.chow.pomegranate.credits_remaining_summary
import com.chow.pomegranate.credits_unconfirmed
import com.chow.pomegranate.exemption_information
import com.chow.pomegranate.expand_course_info
import com.chow.pomegranate.incomplete
import com.chow.pomegranate.no_matching_courses
import com.chow.pomegranate.not_provided
import com.chow.pomegranate.notice_filter_all
import com.chow.pomegranate.pending_confirmation
import com.chow.pomegranate.recommended_semester
import com.chow.pomegranate.repository.credit
import com.chow.pomegranate.search_course_or_code
import com.chow.pomegranate.ui.component.*
import com.chow.pomegranate.ui.navigation.LocalBackStack
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

internal enum class ProgressCourseFilter(val label: StringResource) {
    All(Res.string.notice_filter_all), Incomplete(Res.string.incomplete), Complete(Res.string.completed), Unknown(
        Res.string.pending_confirmation
    ),
}

internal data class ProgressCourseRow(val key: String, val course: StudyProgressCourse)

/** 在原始快照上分配稳定键，搜索/筛选不会把某门课的展开状态移给另一门课。 */
internal fun StudyAcademicProgress.filteredCourses(
    query: String,
    filter: ProgressCourseFilter
): List<ProgressCourseRow> =
    courses.mapIndexed { index, course -> ProgressCourseRow("$index:${course.id}", course) }
        .filter { (_, course) ->
            (query.isBlank() || listOf(course.name, course.id, course.attribute).any {
                it.contains(
                    query.trim(),
                    true
                )
            }) &&
                    when (filter) {
                        ProgressCourseFilter.All -> true
                        ProgressCourseFilter.Incomplete -> course.completed == false
                        ProgressCourseFilter.Complete -> course.completed == true
                        ProgressCourseFilter.Unknown -> course.completed == null
                    }
        }

@Composable
internal fun AcademicProgressDetailScreen(route: StudyDetailRoute) {
    val progress = route.academicProgress ?: return
    val backStack = LocalBackStack.current
    val pane = isStudyTwoPane()
    var query by rememberSaveable(route.id) { mutableStateOf("") }
    var filter by rememberSaveable(route.id) { mutableIntStateOf(0) }
    var expanded by rememberSaveable(route.id) { mutableStateOf<String?>(null) }
    val rows = remember(progress, query, filter) {
        progress.filteredCourses(
            query,
            ProgressCourseFilter.entries[filter]
        )
    }
    val listState = rememberLazyListState()
    val layoutDirection = LocalLayoutDirection.current
    val summary =
        StudyAchievement(progress.earned, progress.required, stringResource(Res.string.credits))
    Scaffold(topBar = {
        PomTopAppBar(
            title = { Text(stringResource(Res.string.academic_progress)) },
            navigationIcon = {
                if (!pane) BackIconButton(onClick = { backStack.removeLastOrNull() })
            },
            actions = {
                if (pane) IconButton(onClick = { backStack.removeLastOrNull() }) {
                    Icon(
                        Icons.Rounded.Close,
                        stringResource(Res.string.close_details)
                    )
                }
            })
    }, floatingActionButton = { BackToTopButton(listState) }) { padding ->
        // Sticky headers pin to the scrolling viewport, so its top must sit below the app bar.
        Box(
            Modifier.fillMaxSize().padding(
                start = padding.calculateStartPadding(layoutDirection),
                top = padding.calculateTopPadding(),
                end = padding.calculateEndPadding(layoutDirection),
            ).consumeWindowInsets(padding), contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                Modifier.widthIn(max = 800.dp).fillMaxSize(), state = listState,
                contentPadding = PaddingValues(
                    start = 16.dp, top = 16.dp, end = 16.dp,
                    bottom = 16.dp + padding.calculateBottomPadding()
                ), verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item(key = "summary") {
                    Column(
                        Modifier.padding(bottom = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(route.title, style = MaterialTheme.typography.titleLarge)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            itemVerticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                stringResource(
                                    Res.string.credit_fraction,
                                    credit(progress.earned),
                                    credit(progress.required)
                                ), style = MaterialTheme.typography.titleMedium
                            )
                            AchievementStatus(summary)
                        }
                        Text(
                            buildString {
                                append(
                                    stringResource(
                                        Res.string.course_count,
                                        progress.courses.size
                                    )
                                )
                                if (summary.completed == false) append(
                                    stringResource(
                                        Res.string.credits_remaining_summary,
                                        credit(summary.remaining)
                                    )
                                )
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                stickyHeader(key = "filters") {
                    Surface(color = MaterialTheme.colorScheme.surface) {
                        Column(
                            Modifier.fillMaxWidth().padding(vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            StudySearch(
                                query,
                                { query = it; listState.requestScrollToItem(1) },
                                stringResource(Res.string.search_course_or_code)
                            )
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                ProgressCourseFilter.entries.filter { it != ProgressCourseFilter.Unknown || progress.courses.any { c -> c.completed == null } }
                                    .forEach { option ->
                                        FilterChip(
                                            selected = filter == option.ordinal,
                                            onClick = {
                                                filter =
                                                    option.ordinal; listState.requestScrollToItem(1)
                                            }, label = { Text(stringResource(option.label)) })
                                    }
                            }
                        }
                    }
                }
                if (rows.isEmpty()) item(key = "empty") {
                    EmptyContent(
                        Modifier.fillMaxWidth().height(240.dp),
                        message = stringResource(Res.string.no_matching_courses)
                    )
                }
                items(rows, key = { it.key }) { row ->
                    ProgressCourseItem(row.course, expanded == row.key) {
                        expanded = if (expanded == row.key) null else row.key
                    }
                }
            }
        }
    }
}

@Composable
private fun ProgressCourseItem(
    course: StudyProgressCourse,
    expanded: Boolean,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(Modifier.fillMaxWidth().padding(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    courseNameText(course.name),
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium
                )
                Icon(
                    if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    if (expanded) stringResource(Res.string.collapse_course_info) else stringResource(
                        Res.string.expand_course_info
                    ), Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            FlowRow(
                Modifier.fillMaxWidth().padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    listOf(course.id, course.attribute).filter { it.isNotBlank() }
                        .joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    stringResource(
                        Res.string.credit_fraction,
                        credit(course.earnedCredits),
                        credit(course.credits)
                    ), style = MaterialTheme.typography.labelLarge,
                    color = if (course.completed == true) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            AnimatedVisibility(expanded) {
                Column(
                    Modifier.fillMaxWidth().padding(top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    SelectionContainer {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            ProgressCourseField(
                                stringResource(Res.string.course_id),
                                course.id.ifBlank { stringResource(Res.string.not_provided) })
                            ProgressCourseField(
                                stringResource(Res.string.completion_status),
                                when (course.completed) {
                                    true -> stringResource(Res.string.completed); false -> stringResource(
                                    Res.string.incomplete
                                ); null -> stringResource(Res.string.credits_unconfirmed)
                                }
                            )
                            ProgressCourseField(
                                stringResource(Res.string.recommended_semester),
                                course.suggestedSemester.ifBlank { stringResource(Res.string.not_provided) })
                            ProgressCourseField(
                                stringResource(Res.string.exemption_information),
                                course.exemption?.takeIf { it.isNotBlank() }
                                    ?: stringResource(Res.string.not_provided))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProgressCourseField(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            label,
            Modifier.weight(1.2f),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(value, Modifier.weight(1.8f), style = MaterialTheme.typography.bodyMedium)
    }
}
