package com.chow.pomegranate.ui.screen.feature

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.chow.pomegranate.Res
import com.chow.pomegranate.course_schedule
import com.chow.pomegranate.days_of_week_abbr
import com.chow.pomegranate.no_registered_course_schedule
import com.chow.pomegranate.periods
import com.chow.pomegranate.repository.CourseWorkspaceState
import com.chow.pomegranate.data.local.PreferenceKeys
import com.chow.pomegranate.repository.AppPreferenceRepository
import com.chow.pomegranate.service.academic.affairs.model.SelectionTimetableEntry
import com.chow.pomegranate.service.academic.affairs.model.selectionTimetableEntries
import com.chow.pomegranate.service.foundation.Campus
import com.chow.pomegranate.retry
import com.chow.pomegranate.ui.component.*
import com.chow.pomegranate.ui.navigation.LocalBackStack
import com.chow.pomegranate.ui.screen.main.timetable.TimetableCardStyle
import com.chow.pomegranate.ui.screen.main.timetable.sectionTimeRanges
import com.chow.pomegranate.weekday_and_period
import org.koin.compose.koinInject
import org.jetbrains.compose.resources.stringArrayResource
import org.jetbrains.compose.resources.stringResource

/** 本轮全部已选课程共用一张周表，不按周过滤。小窗口保留最小格高，表头固定。 */
@Composable
internal fun CourseSelectionTimetableContent(
    value: CourseSelectionUiState.Success, work: CourseWorkspaceState,
    bottomPadding: Dp, onRetry: () -> Unit
) {
    val timetable = value.timetable
    when {
        value.loadingTimetable || timetable == null && value.timetableError == null -> LoadingContent()
        value.timetableError != null -> Column(
            Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            ErrorContent(value.timetableError, Modifier.weight(1f))
            TextButton(onClick = onRetry) { Text(stringResource(Res.string.retry)) }
        }

        timetable == null || timetable.rows.all { row -> row.days.all(String::isBlank) } -> EmptyContent(
            message = stringResource(Res.string.no_registered_course_schedule)
        )

        else -> BoxWithConstraints(
            Modifier.fillMaxSize().padding(start = 8.dp, end = 8.dp, bottom = bottomPadding + 8.dp),
        ) {
            val wide = maxWidth >= 700.dp
            val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
            val spacing = maxWidth.timetableSpacing(2.dp, 4.dp)
            val gutter = maxWidth.timetableSpacing(36.dp, 44.dp) * scale
            val header = 36.dp * scale
            val rowHeight = maxOf((maxHeight - header) / timetable.rows.size, 82.dp * scale)
            val preferences = koinInject<AppPreferenceRepository>()
            val savedCampus by remember(preferences) { preferences.observe(PreferenceKeys.CAMPUS) }
                .collectAsState(initial = null)
            val savedStyle by remember(preferences) { preferences.observe(PreferenceKeys.TIMETABLE_WEEK_CARD_STYLE) }
                .collectAsState(initial = null)
            val campus = Campus.entries.getOrNull(savedCampus?.toIntOrNull() ?: -1) ?: Campus.Canton
            val style = TimetableCardStyle.entries.firstOrNull { it.name == savedStyle } ?: TimetableCardStyle.Colorful
            val cells = remember(timetable, value.overview.selectedCourses) {
                timetable.rows.map { row ->
                    List(7) { day ->
                        selectionTimetableEntries(row.days.getOrNull(day).orEmpty(), value.overview.selectedCourses)
                    }
                }
            }
            val colors = MaterialTheme.colorScheme
            val courseColors = remember(cells, style, colors) {
                style.colorsForNames(cells.flatten().flatten().map { it.title }, colors)
            }
            val stack = LocalBackStack.current
            val selected = if (isStudyTwoPane()) stack.lastOrNull().studyDetailRoute()?.id else null
            val weekdays = stringArrayResource(Res.array.days_of_week_abbr)
            val scheduleLabel = stringResource(Res.string.course_schedule)
            Column(Modifier.fillMaxWidth()) {
                Row(
                    Modifier.fillMaxWidth().height(header),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing),
                ) {
                    Box(Modifier.width(gutter), contentAlignment = Alignment.Center) {
                        Text(
                            stringResource(Res.string.periods),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    weekdays.forEach { day ->
                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                            Text(day, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                    timetable.rows.forEachIndexed { rowIndex, row ->
                        Box(Modifier.fillMaxWidth().height(rowHeight)) {
                            if (rowIndex > 0) HorizontalDivider(
                                thickness = .5.dp, color = colors.outlineVariant.copy(alpha = .45f),
                            )
                            Row(
                                Modifier.fillMaxSize().padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(spacing),
                            ) {
                                SelectionPeriod(row.sections, campus, Modifier.width(gutter).fillMaxHeight())
                                cells[rowIndex].forEachIndexed slot@{ day, entries ->
                                    val first = entries.firstOrNull()
                                    if (first == null) {
                                        Spacer(Modifier.weight(1f))
                                        return@slot
                                    }
                                    val id = first.course?.let { "selected:${it.id}" } ?: "selected-table:$rowIndex:$day:0"
                                    val summary = stringResource(Res.string.weekday_and_period, weekdays[day], row.sections)
                                    TimetableCourseCard(
                                        first.title,
                                        first.supporting,
                                        Modifier.weight(1f).fillMaxHeight(),
                                        teacher = first.course?.teacher,
                                        wide = wide,
                                        selected = selected == id,
                                        compactWeek = !wide,
                                        count = entries.size,
                                        colorOverride = courseColors[first.title],
                                        onClick = {
                                            val details = entries.mapIndexed { position, entry ->
                                                entry.selectionDetail(
                                                    "selected-table:$rowIndex:$day:$position", summary,
                                                    scheduleLabel, work.key.takeUnless { work.expired },
                                                )
                                            }
                                            stack.openAdaptiveStudyDetail(details.first(), details.drop(1))
                                        },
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

@Composable
private fun SelectionPeriod(sections: String, campus: Campus, modifier: Modifier) {
    val times = remember(sections, campus) {
        val periods = sectionTimeRanges(campus)
        val numbers = Regex("[0-9]+").findAll(sections).mapNotNull { it.value.toIntOrNull() }.toList()
        val start = numbers.firstOrNull()?.let { periods.getOrNull(it - 1) }?.first
        val end = numbers.lastOrNull()?.let { periods.getOrNull(it - 1) }?.second
        if (start != null && end != null) listOf(start, end) else emptyList()
    }
    Column(
        modifier,
        verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(sections.replace('-', '–'), style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
        times.forEach { time ->
            Text(
                time, color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 13.sp, letterSpacing = 0.sp),
            )
        }
    }
}

internal fun SelectionTimetableEntry.selectionDetail(
    fallbackId: String,
    summary: String,
    scheduleLabel: String,
    ownerKey: String?,
): StudyDetailRoute {
    val detail = course?.record()?.detail
    if (detail != null) return detail.copy(action = ownerKey?.let { detail.action?.copy(ownerKey = it) })
    val schedule = StudyField(scheduleLabel, text, classroomSchedule = true)
    return StudyDetailRoute(fallbackId, title, summary, sections = listOf(StudySection("", listOf(schedule))))
}
