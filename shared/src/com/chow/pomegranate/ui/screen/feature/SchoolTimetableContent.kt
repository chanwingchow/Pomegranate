package com.chow.pomegranate.ui.screen.feature

import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.chow.pomegranate.Res
import com.chow.pomegranate.audit_only_saved
import com.chow.pomegranate.audit_batch_operations
import com.chow.pomegranate.audit_batch_audited
import com.chow.pomegranate.audit_course_already_enrolled
import com.chow.pomegranate.audit_course_duplicate_hint
import com.chow.pomegranate.audit_course_no_periods
import com.chow.pomegranate.clear_timetable_filters
import com.chow.pomegranate.close_details
import com.chow.pomegranate.days_of_week_abbr
import com.chow.pomegranate.class_group
import com.chow.pomegranate.class_session_index
import com.chow.pomegranate.collapse
import com.chow.pomegranate.expand
import com.chow.pomegranate.timetable_session_count
import com.chow.pomegranate.classroom
import com.chow.pomegranate.instructor
import com.chow.pomegranate.service.academic.affairs.model.TimetableCourse
import com.chow.pomegranate.filter_university_timetable
import com.chow.pomegranate.repository.TimetableRepository
import com.chow.pomegranate.repository.matchesEnrolledMeeting
import com.chow.pomegranate.search_timetable
import com.chow.pomegranate.service.academic.affairs.model.CourseTimetable
import com.chow.pomegranate.session.LocalAccount
import com.chow.pomegranate.session.SessionManager
import com.chow.pomegranate.service.foundation.Semester
import com.chow.pomegranate.ui.component.*
import com.chow.pomegranate.ui.navigation.LocalBackStack
import com.chow.pomegranate.ui.screen.campusmap.CampusMapLocationText
import com.chow.pomegranate.ui.screen.main.timetable.AuditCourseButton
import com.chow.pomegranate.ui.screen.main.timetable.TIMETABLE_ROW_COUNT
import com.chow.pomegranate.weekday_and_period
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringArrayResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

@Composable
internal fun SchoolTimetableSearch(
    query: String,
    filters: SchoolTimetableFilters,
    inlineAuditFilter: Boolean,
    canAudit: Boolean,
    auditedOnly: Boolean,
    onToggleAudited: () -> Unit,
    source: CourseTimetable?,
    onQuery: (String) -> Unit,
    onClearFilters: () -> Unit,
) {
    val stack = LocalBackStack.current
    val openFilters = {
        if (source != null) {
            stack.add(SchoolTimetableFiltersRoute(filters, SchoolTimetableFilterOptions.from(source.courses)))
        }
    }
    val auditFilter: @Composable () -> Unit = {
        FilterChip(
            selected = auditedOnly,
            enabled = source != null,
            onClick = onToggleAudited,
            label = { Text(stringResource(Res.string.audit_only_saved)) },
            leadingIcon = if (auditedOnly) {
                { Icon(Icons.Rounded.Check, null, Modifier.size(FilterChipDefaults.IconSize)) }
            } else null,
        )
    }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val hasFilterRow = (canAudit && !inlineAuditFilter) || filters.isActive
        Column(
            Modifier.widthIn(max = 1100.dp).fillMaxWidth().padding(
                start = 16.dp, end = 16.dp, top = 8.dp,
                bottom = if (hasFilterRow) 0.dp else 8.dp,
            ),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                StudySearch(query, onQuery, stringResource(Res.string.search_timetable), Modifier.weight(1f))
                if (canAudit && inlineAuditFilter) auditFilter()
                FilledTonalIconButton(
                    onClick = openFilters, enabled = source != null,
                    colors = if (filters.isActive) IconButtonDefaults.filledIconButtonColors()
                    else IconButtonDefaults.filledTonalIconButtonColors(),
                ) {
                    Icon(Icons.Rounded.Tune, stringResource(Res.string.filter_university_timetable))
                }
            }
            if (hasFilterRow) Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (canAudit && !inlineAuditFilter) auditFilter()
                if (filters.isActive) {
                    TextButton(onClick = openFilters, modifier = Modifier.weight(1f)) {
                        Text(
                            filters.copy(classroom = classroomText(filters.classroom)).summary(),
                            Modifier.fillMaxWidth(), maxLines = 2, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(onClick = onClearFilters) {
                        Icon(Icons.Rounded.Close, stringResource(Res.string.clear_timetable_filters))
                    }
                }
            }
        }
    }
}

@Composable
internal fun SchoolTimetableRow(
    record: StudyRecord,
    separator: String,
    auditSelection: SchoolAuditSelection?,
    captureAnchor: () -> SchoolCourseAnchor?,
    onClick: () -> Unit,
) {
    val timetable = record.detail.schoolTimetable ?: return
    val courses = timetable.courses
    val stack = LocalBackStack.current
    val selection = auditSelection?.takeIf { it.active }
    val eligible = selection?.eligible
    val available = remember(courses, eligible) {
        selection?.selectable(courses).orEmpty()
    }
    val first = courses.firstOrNull() ?: return
    val colors = MaterialTheme.colorScheme
    val focus = LocalFocusManager.current
    val selected = if (selection != null) available.any { it in selection.selected } else isStudyTwoPane() &&
        stack.lastOrNull().studyDetailRoute()?.id == record.id
    val sameTime = remember(courses) {
        courses.all { it.dayOfWeek == first.dayOfWeek && it.sections == first.sections }
    }
    val rooms = remember(courses) {
        courses.mapNotNull { it.classroom?.takeIf(String::isNotBlank) }.distinct()
    }
    val locations = rooms.take(2).map { classroomText(it) }.distinct().joinToString(separator) +
        if (rooms.size > 2) " …" else ""
    val schedule = if (sameTime) first.schoolTime() else record.supporting
    val unavailable = selection?.ready == true && available.isEmpty()
    val inTimetable = unavailable && courses.any { it.hasUsablePeriods() }
    val explain: (() -> Unit)? = if (unavailable) {
        val snackbar = LocalSnackbarHostState.current
        val scope = rememberCoroutineScope()
        val message = if (inTimetable) {
            stringResource(Res.string.audit_course_duplicate_hint, courseNameText(record.title))
        } else {
            stringResource(Res.string.audit_course_no_periods)
        }
        fun() {
            focus.clearFocus()
            if (snackbar.currentSnackbarData?.visuals?.message != message) {
                scope.launch { snackbar.showSnackbar(message) }
            }
        }
    } else null
    val longClick: (() -> Unit)? = when {
        explain != null -> explain
        auditSelection == null -> null
        else -> fun() {
            focus.clearFocus()
            if (auditSelection.active) {
                auditSelection.toggleAll(courses)
            } else {
                if (stack.lastOrNull().studyDetailRoute()?.schoolTimetable != null) stack.removeLastOrNull()
                auditSelection.begin(courses, captureAnchor())
            }
        }
    }
    Surface(
        shape = MaterialTheme.shapes.large,
        color = if (selected) colors.secondaryContainer else colors.surfaceContainerLow,
    ) {
        Row(
            Modifier.fillMaxWidth()
                .combinedClickable(
                    enabled = selection == null || selection.ready,
                    role = Role.Button,
                    onLongClickLabel = if (unavailable) null else stringResource(Res.string.audit_batch_operations),
                    onLongClick = longClick,
                    onClick = explain ?: {
                        focus.clearFocus()
                        if (selection == null) onClick()
                        else stack.openAuditBatch(
                            selection.account, timetable.semester, AuditBatchMode.Edit, available, selection.selected,
                        )
                    },
                )
                .padding(start = if (selection == null) 14.dp else 6.dp, end = 14.dp)
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (unavailable) {
                Box(Modifier.padding(end = 6.dp).size(48.dp), contentAlignment = Alignment.Center) {
                    Icon(
                        if (inTimetable) Icons.Rounded.EventAvailable else Icons.Rounded.EventBusy,
                        contentDescription = null,
                        tint = if (inTimetable) colors.tertiary else colors.onSurfaceVariant,
                    )
                }
            } else if (selection != null) SchoolAuditCheckbox(selection, available, record.title)
            BoxWithConstraints(Modifier.weight(1f)) {
                val width = maxWidth
                val density = LocalDensity.current
                val scale = density.fontScale.coerceAtLeast(1f)
                val labelStyle = MaterialTheme.typography.labelLarge
                val measurer = rememberTextMeasurer()
                val labelWidth = remember(measurer, schedule, labelStyle, density) {
                    with(density) { measurer.measure(schedule, labelStyle, softWrap = false).size.width.toDp() }
                }
                // 按实际文案给右侧课次留位，课名至少保留约六个汉字的宽度。
                val stacked = width < labelWidth + 10.dp + 96.dp * scale
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            courseNameText(record.title), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                            maxLines = 2, overflow = TextOverflow.Ellipsis,
                        )
                        if (!stacked) Text(schedule, style = labelStyle, color = colors.primary)
                    }
                    if (stacked) Text(schedule, style = labelStyle, color = colors.primary)
                    if (available.any { it.isAudited }) {
                        InTimetableBadge(label = stringResource(Res.string.audit_batch_audited, available.count { it.isAudited }))
                    } else if (inTimetable) {
                        InTimetableBadge()
                    } else if (unavailable) {
                        Text(stringResource(Res.string.audit_course_no_periods), style = labelStyle, color = colors.onSurfaceVariant)
                    }
                    if (record.subtitle.isNotBlank() || locations.isNotBlank()) {
                        val split = width >= 240.dp * scale
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            maxItemsInEachRow = if (split) 2 else 1,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            if (record.subtitle.isNotBlank()) SchoolTimetableInfo(
                                Icons.Rounded.PersonOutline, stringResource(Res.string.instructor),
                                record.subtitle, Modifier.weight(1f),
                            )
                            if (locations.isNotBlank()) SchoolTimetableInfo(
                                Icons.Outlined.LocationOn, stringResource(Res.string.classroom),
                                locations, Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SchoolTimetableInfo(icon: ImageVector, label: String, value: String, modifier: Modifier) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, label, Modifier.size(14.dp), tint = color)
        Text(
            value, style = MaterialTheme.typography.bodySmall, color = color,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 仅合并班级不同的课次。操作仍使用原始课次，避免把另一个班一起加入个人课表。 */
internal fun List<TimetableCourse>.schoolMeetingGroups(): List<List<TimetableCourse>> =
    groupBy { it.copy(clazz = null) }.values.toList()

@Composable
internal fun TimetableCourse.schoolTime(): String {
    val day = stringArrayResource(Res.array.days_of_week_abbr)[dayOfWeek.ordinal]
    return stringResource(Res.string.weekday_and_period, day, sections.schoolPeriods())
}

internal fun Set<Int>.schoolPeriods(): String {
    val periods = sorted()
    return if (periods.size > 1 && periods.last() - periods.first() + 1 == periods.size) {
        "${periods.first()}–${periods.last()}"
    } else periods.joinToString(", ")
}

@Composable
internal fun SchoolTimetableDetail(route: StudyDetailRoute, timetable: CourseTimetable) {
    val stack = LocalBackStack.current
    val pane = isStudyTwoPane()
    val session = koinInject<SessionManager>()
    val account by remember(session) { session.localAccount }.collectAsState(initial = null)
    val owner = account
    val repository = koinInject<TimetableRepository>()
    val semester = timetable.semester
    val personal = if (owner == null) null else key(owner, semester) {
        val courses by remember(repository) {
            combine(
                repository.observeAuditedCourses(owner, semester),
                repository.observeEnrolledCourses(owner, semester),
            ) { audited, enrolled -> audited.toSet() to enrolled }
        }.collectAsState(initial = null)
        courses
    }
    BoxWithConstraints(
        if (pane) Modifier.fillMaxSize().safeDrawingPadding() else Modifier.fillMaxWidth(),
        contentAlignment = Alignment.TopCenter,
    ) {
        val inset = if (maxWidth < 360.dp) 12.dp else 16.dp
        key(route) {
            val groups = remember(timetable) { timetable.courses.schoolMeetingGroups() }
            var expanded by rememberSaveable { mutableIntStateOf(-1) }
            Column(Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(horizontal = inset)) {
                Row(
                    Modifier.padding(horizontal = 6.dp).padding(top = if (pane) 20.dp else 4.dp, bottom = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(studyTitleText(route), Modifier.semantics { heading() },
                            style = MaterialTheme.typography.headlineSmall)
                        Text(route.summary, style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (owner != null && personal != null && timetable.courses.size > 1) {
                        key(owner) {
                            AuditBatchActions(owner, timetable, personal.first, personal.second)
                        }
                    }
                    if (pane) IconButton(onClick = { if (stack.lastOrNull() == route) stack.removeLastOrNull() }) {
                        Icon(Icons.Rounded.Close, stringResource(Res.string.close_details))
                    }
                }
                LazyColumn(
                    modifier = Modifier.weight(1f, fill = false),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    groups.forEachIndexed { groupIndex, group ->
                        val open = groupIndex == expanded
                        item(key = "meeting:$groupIndex") {
                            SchoolMeetingCard(
                                group, pane, open, owner, semester, personal,
                                onToggle = { expanded = if (open) -1 else groupIndex },
                            )
                        }
                        if (open) {
                            itemsIndexed(group, key = { index, _ -> "class:$groupIndex:$index" }) { index, course ->
                                SchoolClassRow(course, index, owner, semester, personal)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SchoolMeetingCard(
    group: List<TimetableCourse>,
    pane: Boolean,
    open: Boolean,
    account: LocalAccount?,
    semester: Semester,
    personal: Pair<Set<TimetableCourse>, List<TimetableCourse>>?,
    onToggle: () -> Unit,
) {
    val course = group.first()
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    val teacher = course.teacher?.takeIf(String::isNotBlank)
    val room = course.classroom?.takeIf(String::isNotBlank)
    Surface(
        shape = MaterialTheme.shapes.large,
        color = if (pane) colors.surfaceContainerLow else colors.surface,
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 14.dp, bottom = 6.dp)) {
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Text(course.schoolTime(), Modifier.padding(end = 8.dp), style = type.titleSmall)
                if (course.weeksString.isNotBlank()) {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = colors.secondaryContainer,
                        contentColor = colors.onSecondaryContainer,
                    ) {
                        Text(course.weeksString, Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            style = type.labelMedium)
                    }
                }
            }
            if (teacher != null || room != null) {
                FlowRow(
                    Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    if (teacher != null) StudyTeacherLinks(teacher, style = type.bodyMedium)
                    if (room != null) {
                        val display = classroomText(room)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            itemVerticalAlignment = Alignment.CenterVertically,
                        ) {
                            CampusMapLocationText(display, room, style = type.bodyMedium)
                            if (display != room) Text(room, style = type.bodySmall, color = colors.onSurfaceVariant)
                        }
                    }
                }
            }
            if (group.size > 1) {
                Row(
                    Modifier.fillMaxWidth().clickable(onClick = onToggle).heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Outlined.Groups, null, Modifier.size(18.dp), tint = colors.onSurfaceVariant)
                    Text(stringResource(Res.string.class_group), Modifier.weight(1f), style = type.titleSmall)
                    Text(stringResource(Res.string.timetable_session_count, group.size.toString()),
                        style = type.labelLarge, color = colors.onSurfaceVariant)
                    Icon(
                        if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        stringResource(if (open) Res.string.collapse else Res.string.expand),
                    )
                }
            } else {
                SchoolClassRow(course, null, account, semester, personal)
            }
        }
    }
}

internal fun TimetableCourse.hasUsablePeriods() = sections.any { it in 1..TIMETABLE_ROW_COUNT * 2 }

@Composable
private fun SchoolClassRow(
    course: TimetableCourse,
    index: Int?,
    account: LocalAccount?,
    semester: Semester,
    personal: Pair<Set<TimetableCourse>, List<TimetableCourse>>?,
) {
    val label = course.clazz?.takeIf(String::isNotBlank)
        ?: index?.let { stringResource(Res.string.class_session_index, (it + 1).toString()) }
    val colors = MaterialTheme.colorScheme
    FlowRow(
        modifier = if (index == null) Modifier.fillMaxWidth() else Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.End,
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        if (label != null) {
            Row(
                Modifier.padding(end = 8.dp, top = 6.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.Groups, stringResource(Res.string.class_group),
                    Modifier.size(18.dp), tint = colors.onSurfaceVariant)
                Text(label, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
            Spacer(Modifier.weight(1f))
        }
        if (account != null && personal != null && course.hasUsablePeriods()) {
            SchoolClassAction(course, account, semester, personal)
        }
    }
}

@Composable
private fun SchoolClassAction(
    course: TimetableCourse,
    account: LocalAccount,
    semester: Semester,
    personal: Pair<Set<TimetableCourse>, List<TimetableCourse>>,
) {
    val enrolled = personal.second.any(course::matchesEnrolledMeeting)
    val added = course.copy(isAudited = true) in personal.first
    if (enrolled && !added) InTimetableBadge(Modifier.padding(vertical = 6.dp)) else AuditCourseButton(account, semester, course, added)
}

@Composable
private fun InTimetableBadge(
    modifier: Modifier = Modifier,
    label: String = stringResource(Res.string.audit_course_already_enrolled),
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.small,
        color = colors.tertiaryContainer,
        contentColor = colors.onTertiaryContainer,
    ) {
        Text(
            label,
            Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelLarge,
        )
    }
}
