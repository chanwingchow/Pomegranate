package com.chow.pomegranate.ui.screen.feature

import androidx.compose.runtime.State
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.navigation3.runtime.NavKey
import com.chow.pomegranate.Res
import com.chow.pomegranate.delete_failed
import com.chow.pomegranate.exemption_delete_message
import com.chow.pomegranate.exemption_delete_title
import com.chow.pomegranate.repository.AcademicSnapshotRepository
import com.chow.pomegranate.service.foundation.Semester
import com.chow.pomegranate.session.LocalAccount
import com.chow.pomegranate.session.SessionManager
import com.chow.pomegranate.ui.component.OfflineTimetableDeleteConfirmation
import com.chow.pomegranate.ui.navigation.LocalBackStack
import com.chow.pomegranate.utils.runSuspendCatching
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

internal const val ExemptionPrefix = "exemption:"

internal fun exemptionKey(semester: Semester) = "$ExemptionPrefix$semester"

@Composable
internal fun exemptionAccount(): State<LocalAccount?> {
    val session = koinInject<SessionManager>()
    return remember(session) { session.localAccount }.collectAsState(null)
}

@Composable
internal fun savedExemptionSemesters(account: LocalAccount?) = key(account) {
    val snapshots = koinInject<AcademicSnapshotRepository>()
    remember(snapshots, account) {
        account?.let { snapshots.observeSemesters(it, ExemptionPrefix) } ?: flowOf(emptyList())
    }.collectAsState(emptyList())
}

@Serializable
internal data class ExemptionDeleteRoute(val userId: String, val isDemo: Boolean, val semester: String) : NavKey

internal suspend fun AcademicSnapshotRepository.deleteExemption(
    session: SessionManager,
    route: ExemptionDeleteRoute,
) {
    val owner = LocalAccount(route.userId, route.isDemo)
    check(session.localAccount.first() == owner)
    delete(owner, exemptionKey(Semester.parse(route.semester)))
}

@Composable
internal fun ExemptionDeleteDialog(route: ExemptionDeleteRoute) {
    val stack = LocalBackStack.current
    val snapshots = koinInject<AcademicSnapshotRepository>()
    val session = koinInject<SessionManager>()
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    OfflineTimetableDeleteConfirmation(
        semester = route.semester,
        title = stringResource(Res.string.exemption_delete_title),
        message = stringResource(Res.string.exemption_delete_message, route.semester) +
            if (failed) "\n" + stringResource(Res.string.delete_failed) else "",
        busy = busy,
        onConfirm = {
            if (!busy) {
                busy = true
                scope.launch {
                    failed = runSuspendCatching { snapshots.deleteExemption(session, route) }.isFailure
                    busy = false
                    if (!failed && stack.lastOrNull() == route) stack.removeLastOrNull()
                }
            }
        },
        onDismiss = { stack.removeLastOrNull() },
    )
}
