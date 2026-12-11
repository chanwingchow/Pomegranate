package com.chow.pomegranate.ui.screen.main.timetable

import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.chow.pomegranate.Res
import com.chow.pomegranate.audit_course_add
import com.chow.pomegranate.audit_course_added
import com.chow.pomegranate.audit_course_already_enrolled
import com.chow.pomegranate.audit_course_remove
import com.chow.pomegranate.audit_course_removed
import com.chow.pomegranate.audit_course_update_failed
import com.chow.pomegranate.repository.TimetableRepository
import com.chow.pomegranate.service.academic.affairs.model.TimetableCourse
import com.chow.pomegranate.service.foundation.Semester
import com.chow.pomegranate.session.LocalAccount
import com.chow.pomegranate.ui.component.LocalAppCoroutineScope
import com.chow.pomegranate.ui.component.LocalSnackbarHostState
import com.chow.pomegranate.utils.runSuspendCatching
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

@Composable
internal fun AuditCourseButton(
    account: LocalAccount,
    semester: Semester,
    course: TimetableCourse,
    added: Boolean,
    onRemoved: () -> Unit = {},
) {
    val repository = koinInject<TimetableRepository>()
    val scope = rememberCoroutineScope()
    val feedbackScope = LocalAppCoroutineScope.current ?: scope
    val snackbar = LocalSnackbarHostState.current
    val success = stringResource(if (added) Res.string.audit_course_removed else Res.string.audit_course_added, semester)
    val failure = stringResource(Res.string.audit_course_update_failed)
    val alreadyEnrolled = stringResource(Res.string.audit_course_already_enrolled)
    var busy by remember(account, semester, course) { mutableStateOf(false) }
    TextButton(
        enabled = !busy,
        onClick = {
            busy = true
            scope.launch {
                try {
                    val result = runSuspendCatching { repository.setCourseAudited(account, semester, course, added = !added) }
                    val message = when (result.getOrNull()) {
                        true -> success
                        false -> alreadyEnrolled
                        null -> failure
                    }
                    feedbackScope.launch { snackbar.showSnackbar(message) }
                    if (result.getOrNull() == true && added) onRemoved()
                } finally {
                    busy = false
                }
            }
        },
    ) {
        Text(stringResource(if (added) Res.string.audit_course_remove else Res.string.audit_course_add))
    }
}
