package com.chow.pomegranate.ui.screen.main.timetable

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.navigation3.runtime.NavKey
import com.chow.pomegranate.Res
import com.chow.pomegranate.audit_course_add
import com.chow.pomegranate.audit_course_added
import com.chow.pomegranate.audit_course_already_enrolled
import com.chow.pomegranate.audit_course_remove
import com.chow.pomegranate.audit_course_remove_hint
import com.chow.pomegranate.audit_course_removed
import com.chow.pomegranate.audit_course_update_failed
import com.chow.pomegranate.cancel
import com.chow.pomegranate.confirm_remove
import com.chow.pomegranate.repository.TimetableCourseCustomization
import com.chow.pomegranate.repository.TimetableRepository
import com.chow.pomegranate.repository.lesson
import com.chow.pomegranate.repository.timetableOwnerKey
import com.chow.pomegranate.service.academic.affairs.model.TimetableCourse
import com.chow.pomegranate.service.foundation.Semester
import com.chow.pomegranate.session.LocalAccount
import com.chow.pomegranate.ui.component.LocalAppCoroutineScope
import com.chow.pomegranate.ui.component.LocalSnackbarHostState
import com.chow.pomegranate.ui.component.classroomText
import com.chow.pomegranate.ui.component.courseNameText
import com.chow.pomegranate.ui.navigation.LocalBackStack
import com.chow.pomegranate.ui.screen.feature.CourseRemovalCard
import com.chow.pomegranate.ui.screen.feature.CourseRemovalDialog
import com.chow.pomegranate.ui.screen.feature.schoolTime
import com.chow.pomegranate.utils.runSuspendCatching
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

@Serializable
internal data class AuditCourseRemoveRoute(
    val userId: String,
    val isDemo: Boolean,
    val semester: Semester,
    val course: TimetableCourse,
    val customName: String? = null,
    val customClassroom: String? = null,
) : NavKey

@Composable
internal fun AuditCourseButton(
    account: LocalAccount,
    semester: Semester,
    course: TimetableCourse,
    added: Boolean,
    customization: TimetableCourseCustomization? = null,
) {
    if (added) {
        val stack = LocalBackStack.current
        TextButton(
            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            onClick = {
                if (stack.lastOrNull() !is AuditCourseRemoveRoute) {
                    stack.add(
                        AuditCourseRemoveRoute(
                            account.userId, account.isDemo, semester, course.copy(isAudited = true),
                            customization?.name, customization?.classroom,
                        )
                    )
                }
            },
        ) { Text(stringResource(Res.string.audit_course_remove)) }
        return
    }
    val repository = koinInject<TimetableRepository>()
    val scope = rememberCoroutineScope()
    val feedbackScope = LocalAppCoroutineScope.current ?: scope
    val snackbar = LocalSnackbarHostState.current
    val success = stringResource(Res.string.audit_course_added, semester)
    val failure = stringResource(Res.string.audit_course_update_failed)
    val alreadyEnrolled = stringResource(Res.string.audit_course_already_enrolled)
    var busy by remember(account, semester, course) { mutableStateOf(false) }
    TextButton(
        enabled = !busy,
        onClick = {
            busy = true
            scope.launch {
                try {
                    val result = runSuspendCatching { repository.setCourseAudited(account, semester, course, added = true) }
                    val message = when (result.getOrNull()) {
                        true -> success
                        false -> alreadyEnrolled
                        null -> failure
                    }
                    feedbackScope.launch { snackbar.showSnackbar(message) }
                } finally {
                    busy = false
                }
            }
        },
    ) { Text(stringResource(Res.string.audit_course_add)) }
}

@Composable
internal fun AuditCourseRemoveDialog(route: AuditCourseRemoveRoute) {
    val stack = LocalBackStack.current
    val repository = koinInject<TimetableRepository>()
    val scope = rememberCoroutineScope()
    val feedbackScope = LocalAppCoroutineScope.current ?: scope
    val snackbar = LocalSnackbarHostState.current
    val success = stringResource(Res.string.audit_course_removed, route.semester)
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    CourseRemovalDialog(
        title = stringResource(Res.string.audit_course_remove),
        message = stringResource(Res.string.audit_course_remove_hint),
        confirmLabel = stringResource(Res.string.confirm_remove),
        dismissLabel = stringResource(Res.string.cancel),
        busy = busy,
        error = if (failed) stringResource(Res.string.audit_course_update_failed) else null,
        onDismiss = { if (stack.lastOrNull() == route) stack.removeLastOrNull() },
        onConfirm = {
            if (busy || stack.lastOrNull() != route) return@CourseRemovalDialog
            busy = true
            failed = false
            scope.launch {
                val removed = runSuspendCatching {
                    repository.setCourseAudited(
                        LocalAccount(route.userId, route.isDemo), route.semester, route.course, added = false,
                    )
                }.getOrNull() == true
                if (removed) {
                    stack.finishAuditCourseRemoval(route)
                    feedbackScope.launch { snackbar.showSnackbar(success) }
                } else {
                    failed = true
                    busy = false
                }
            }
        },
    ) {
        val course = route.course
        CourseRemovalCard(
            name = courseNameText(course.name, route.customName),
            schedule = listOf(course.schoolTime(), course.weeksString).filter(String::isNotBlank).joinToString(" · "),
            teacher = course.teacher,
            room = classroomText(course.classroom.orEmpty(), route.customClassroom),
            group = course.clazz,
        )
    }
}

internal fun MutableList<NavKey>.finishAuditCourseRemoval(route: AuditCourseRemoveRoute) {
    if (lastOrNull() != route) return
    removeAt(lastIndex)
    // 全校课表自行刷新；个人课表只移除当前课次，保留同一时段的其他课程。
    val detail = lastOrNull() as? TimetableCourseRoute ?: return
    val removed = route.course.lesson(timetableOwnerKey(route.userId, route.semester))
    val snapshot = detail.lessons.firstOrNull { it.owner == removed.owner && it.key == removed.key } ?: return
    val remaining = detail.lessons - snapshot
    if (remaining.isEmpty()) removeAt(lastIndex)
    else this[lastIndex] = detail.copy(lessons = remaining)
}
