package com.chow.pomegranate.ui.screen.feature

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.result.LocalResultEventBus
import com.chow.pomegranate.Res
import com.chow.pomegranate.add
import com.chow.pomegranate.audit_batch_review
import com.chow.pomegranate.audit_batch_add
import com.chow.pomegranate.audit_batch_saved
import com.chow.pomegranate.audit_batch_deselect_all
import com.chow.pomegranate.audit_batch_remove
import com.chow.pomegranate.audit_batch_select_all
import com.chow.pomegranate.audit_course_add
import com.chow.pomegranate.audit_course_added
import com.chow.pomegranate.audit_course_already_enrolled
import com.chow.pomegranate.audit_course_local_hint
import com.chow.pomegranate.audit_course_remove_hint
import com.chow.pomegranate.audit_course_removed
import com.chow.pomegranate.audit_course_update_failed
import com.chow.pomegranate.cancel
import com.chow.pomegranate.confirm_remove
import com.chow.pomegranate.done
import com.chow.pomegranate.repository.TimetableRepository
import com.chow.pomegranate.repository.matchesEnrolledMeeting
import com.chow.pomegranate.selected_count
import com.chow.pomegranate.service.academic.affairs.model.CourseTimetable
import com.chow.pomegranate.service.academic.affairs.model.TimetableCourse
import com.chow.pomegranate.service.foundation.Semester
import com.chow.pomegranate.session.LocalAccount
import com.chow.pomegranate.ui.component.AnimatedLazyColumn
import com.chow.pomegranate.ui.component.LocalAppCoroutineScope
import com.chow.pomegranate.ui.component.LocalSnackbarHostState
import com.chow.pomegranate.ui.component.PomTooltipBox
import com.chow.pomegranate.ui.component.classroomText
import com.chow.pomegranate.ui.component.courseNameText
import com.chow.pomegranate.ui.component.scaleBetween
import com.chow.pomegranate.ui.navigation.LocalBackStack
import com.chow.pomegranate.utils.runSuspendCatching
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

@Serializable
internal enum class AuditBatchMode { Add, Remove, Edit, Review, ReviewRemoval }

@Serializable
internal data class AuditBatchRoute(
    val userId: String,
    val isDemo: Boolean,
    val semester: Semester,
    val mode: AuditBatchMode,
    val courses: List<TimetableCourse>,
    val checked: List<Int> = emptyList(),
) : NavKey {
    val account get() = LocalAccount(userId, isDemo)
    val removing get() = mode == AuditBatchMode.Remove || mode == AuditBatchMode.ReviewRemoval
    val reviewing get() = mode == AuditBatchMode.Review || mode == AuditBatchMode.ReviewRemoval
    fun initialSelection() = if (reviewing) courses.indices.toList() else checked
}

internal data class AuditBatchResult(
    val account: LocalAccount,
    val semester: Semester,
    val saved: Boolean,
    val visible: List<TimetableCourse> = emptyList(),
    val chosen: List<TimetableCourse> = emptyList(),
)

internal fun MutableList<NavKey>.openAuditBatch(
    account: LocalAccount,
    semester: Semester,
    mode: AuditBatchMode,
    courses: List<TimetableCourse>,
    initial: Set<TimetableCourse> = emptySet(),
) {
    if (lastOrNull() is AuditBatchRoute || courses.isEmpty()) return
    val checked = if (initial.isEmpty()) emptyList() else courses.indices.filter { courses[it] in initial }
    add(AuditBatchRoute(account.userId, account.isDemo, semester, mode, courses, checked))
}

internal data class AuditCandidates(val add: List<TimetableCourse>, val remove: List<TimetableCourse>)

internal fun List<TimetableCourse>.auditCandidates(
    audited: Set<TimetableCourse>,
    enrolled: List<TimetableCourse>,
): AuditCandidates {
    val (remove, remaining) = distinct().partition { it.copy(isAudited = true) in audited }
    val add = remaining.filter { course ->
        course.hasUsablePeriods() && enrolled.none(course::matchesEnrolledMeeting)
    }
    return AuditCandidates(add, remove)
}

@Composable
internal fun AuditActionIcon(
    icon: ImageVector,
    label: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    PomTooltipBox(tooltip = { PlainTooltip { Text(label) } }) {
        IconButton(onClick = onClick, enabled = enabled) { Icon(icon, label) }
    }
}

@Composable
internal fun AuditBatchActions(
    account: LocalAccount,
    timetable: CourseTimetable,
    audited: Set<TimetableCourse>,
    enrolled: List<TimetableCourse>,
) {
    val candidates = remember(timetable, audited, enrolled) {
        timetable.courses.auditCandidates(audited, enrolled)
    }
    val stack = LocalBackStack.current
    if (candidates.add.size > 1) {
        AuditActionIcon(Icons.Rounded.Checklist, stringResource(Res.string.audit_batch_add)) {
            stack.openAuditBatch(account, timetable.semester, AuditBatchMode.Add, candidates.add)
        }
    }
    if (candidates.remove.size > 1) {
        AuditActionIcon(Icons.Rounded.Delete, stringResource(Res.string.audit_batch_remove)) {
            stack.openAuditBatch(account, timetable.semester, AuditBatchMode.Remove, candidates.remove)
        }
    }
}

@Composable
internal fun AuditBatchDialog(route: AuditBatchRoute) {
    val stack = LocalBackStack.current
    val results = LocalResultEventBus.current
    val repository = koinInject<TimetableRepository>()
    val scope = rememberCoroutineScope()
    val feedbackScope = LocalAppCoroutineScope.current ?: scope
    val snackbar = LocalSnackbarHostState.current
    val success = stringResource(
        if (route.removing) Res.string.audit_course_removed else Res.string.audit_course_added, route.semester,
    )
    val alreadyEnrolled = stringResource(Res.string.audit_course_already_enrolled)
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    fun close() {
        if (stack.lastOrNull() == route) stack.removeLastOrNull()
    }
    Dialog(
        onDismissRequest = { if (!busy) close() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false, dismissOnBackPress = !busy, dismissOnClickOutside = !busy,
        ),
    ) {
        AuditBatchContent(route, busy, failed, onDismiss = ::close) { chosen ->
            if (busy || stack.lastOrNull() != route) return@AuditBatchContent
            if (route.mode == AuditBatchMode.Edit) {
                results.sendResult(AuditBatchResult(route.account, route.semester, false, route.courses, chosen))
                close()
                return@AuditBatchContent
            }
            busy = true
            failed = false
            scope.launch {
                val result = runSuspendCatching {
                    repository.setCoursesAudited(route.account, route.semester, chosen, added = !route.removing)
                }.getOrNull()
                if (result == null) {
                    failed = true
                    busy = false
                } else {
                    if (route.reviewing) results.sendResult(AuditBatchResult(route.account, route.semester, true, route.courses))
                    close()
                    feedbackScope.launch { snackbar.showSnackbar(if (result) success else alreadyEnrolled) }
                }
            }
        }
    }
}

@Composable
internal fun AuditBatchContent(
    route: AuditBatchRoute,
    busy: Boolean,
    failed: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (List<TimetableCourse>) -> Unit,
) {
    val courses = route.courses
    var selection by rememberSaveable(route) { mutableStateOf(route.initialSelection()) }
    val selected = remember(selection) { selection.toSet() }
    val all = selected.size == courses.size
    val editing = route.mode == AuditBatchMode.Edit
    val title = when (route.mode) {
        AuditBatchMode.Review -> stringResource(Res.string.audit_batch_review)
        AuditBatchMode.ReviewRemoval -> stringResource(Res.string.audit_batch_remove)
        else -> courseNameText(courses.first().name)
    }
    Surface(
        modifier = Modifier.padding(12.dp).widthIn(max = 560.dp).fillMaxWidth().heightIn(max = 680.dp),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
            val compact = maxHeight < 400.dp * scale
            val narrow = maxWidth < 320.dp * scale
            val inset = minOf(maxWidth / scale, maxHeight / scale - 80.dp).scaleBetween(280.dp, 360.dp, 12.dp, 20.dp)
            Column(Modifier.fillMaxWidth().padding(horizontal = inset, vertical = (maxHeight / scale).scaleBetween(360.dp, 440.dp, 6.dp, 16.dp))) {
                Text(
                    title, maxLines = if (compact) 1 else 2, overflow = TextOverflow.Ellipsis,
                    style = if (compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                )
                if (!compact && !editing && !failed) {
                    val hint = if (route.removing) Res.string.audit_course_remove_hint else Res.string.audit_course_local_hint
                    Text(stringResource(hint), Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodyMedium)
                }
                if (failed) {
                    Text(stringResource(Res.string.audit_course_update_failed), color = MaterialTheme.colorScheme.error)
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (narrow) "${selected.size}/${courses.size}" else stringResource(Res.string.selected_count, selected.size.toString()),
                        Modifier.weight(1f), style = MaterialTheme.typography.labelLarge,
                    )
                    TextButton(
                        enabled = !busy,
                        onClick = { selection = if (all) emptyList() else courses.indices.toList() },
                    ) {
                        val label = if (all) Res.string.audit_batch_deselect_all else Res.string.audit_batch_select_all
                        Text(stringResource(label))
                    }
                }
                HorizontalDivider()
                AnimatedLazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false)) {
                    itemsIndexed(courses) { index, course ->
                        AuditBatchRow(course, index in selected, enabled = !busy, showName = route.reviewing) { checked ->
                            selection = if (checked) selection + index else selection - index
                        }
                    }
                }
                HorizontalDivider()
                FlowRow(
                    Modifier.fillMaxWidth().padding(top = if (compact) 0.dp else 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onDismiss, enabled = !busy) { Text(stringResource(Res.string.cancel)) }
                    Button(
                        enabled = !busy && (editing || selected.isNotEmpty()),
                        colors = if (!route.removing) ButtonDefaults.buttonColors() else ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError,
                        ),
                        onClick = { onConfirm(courses.filterIndexed { index, _ -> index in selected }) },
                    ) {
                        val label = when {
                            editing -> Res.string.done
                            route.removing -> Res.string.confirm_remove
                            narrow || compact -> Res.string.add
                            else -> Res.string.audit_course_add
                        }
                        Text(stringResource(label))
                    }
                }
            }
        }
    }
}

@Composable
private fun AuditBatchRow(
    course: TimetableCourse,
    checked: Boolean,
    enabled: Boolean,
    showName: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth()
            .toggleable(checked, enabled = enabled, role = Role.Checkbox, onValueChange = onCheckedChange)
            .heightIn(min = 48.dp).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Checkbox(checked, onCheckedChange = null, enabled = enabled)
        Column {
            if (showName) Text(courseNameText(course.name), style = MaterialTheme.typography.titleMedium)
            else if (course.isAudited) Text(
                stringResource(Res.string.audit_batch_saved),
                color = MaterialTheme.colorScheme.tertiary, style = MaterialTheme.typography.labelLarge,
            )
            val schedule = listOf(course.schoolTime(), course.weeksString).filter(String::isNotBlank)
            Text(schedule.joinToString(" · "), style = MaterialTheme.typography.titleSmall)
            val detail = listOfNotNull(course.clazz, course.teacher, course.classroom?.let { classroomText(it) })
                .filter(String::isNotBlank).joinToString(" · ")
            if (detail.isNotEmpty()) Text(detail, style = MaterialTheme.typography.bodySmall)
        }
    }
}
