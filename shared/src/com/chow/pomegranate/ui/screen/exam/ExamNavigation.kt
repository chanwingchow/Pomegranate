package com.chow.pomegranate.ui.screen.exam

import androidx.compose.runtime.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.viewmodel.ViewModelStoreProvider
import androidx.lifecycle.viewmodel.compose.rememberViewModelStoreOwner
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.result.LocalResultEventBus
import androidx.navigation3.scene.DialogSceneStrategy
import com.chow.pomegranate.Res
import com.chow.pomegranate.confirm
import com.chow.pomegranate.service.academic.affairs.model.ExamSchedule
import com.chow.pomegranate.ui.screen.main.timetable.CompactDateDialog
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.stringResource
import com.chow.pomegranate.service.foundation.Semester
import com.chow.pomegranate.ui.component.LoadingContent
import com.chow.pomegranate.ui.navigation.AlertDialogSceneStrategy
import com.chow.pomegranate.ui.navigation.BottomSheetSceneStrategy
import com.chow.pomegranate.ui.navigation.LocalBackStack
import com.chow.pomegranate.ui.navigation.popDestination
import kotlinx.serialization.Serializable
import org.koin.compose.viewmodel.koinViewModel

internal const val ExamStoreKey = "exam-schedule"

internal sealed interface ExamOverlay : NavKey {
    val owner: String?
}

@Serializable
internal data class ExamDataRoute(override val owner: String?) : ExamOverlay

internal sealed interface ExamTableRoute : ExamOverlay {
    val term: Semester
}

@Serializable
internal data class ExamChoicesRoute(override val owner: String?, override val term: Semester) : ExamTableRoute

@Serializable
internal data class ExamClassesRoute(
    override val owner: String?,
    override val term: Semester,
    val row: Int,
) : ExamTableRoute

@Serializable
internal data class ExamDeleteRoute(
    override val owner: String?,
    val term: Semester,
    val imported: Boolean,
) : ExamOverlay

internal sealed interface ManualExamRoute : ExamOverlay {
    val term: Semester
    val id: String? get() = null
}

@Serializable
internal data class ExamManualListRoute(
    override val owner: String?, override val term: Semester,
) : ManualExamRoute

@Serializable
internal data class ExamEditRoute(
    override val owner: String?, override val term: Semester, override val id: String? = null,
) : ManualExamRoute

@Serializable
internal data class ExamRemoveRoute(
    override val owner: String?, override val term: Semester, override val id: String? = null,
) : ManualExamRoute

@Serializable
internal data class ExamDateRoute(override val owner: String?, val date: LocalDate) : ExamOverlay

@Serializable
internal data class ExamTimeRoute(override val owner: String?, val start: Boolean, val seconds: Int) : ExamOverlay

internal data class ExamTimeSelection(val start: Boolean, val seconds: Int)

internal data class ExamDateSelection(val date: LocalDate)

internal data class ExamSelection(val term: Semester, val imported: Boolean = false)

internal fun EntryProviderScope<NavKey>.examOverlayEntries(stores: ViewModelStoreProvider) {
    val sheet = BottomSheetSceneStrategy.bottomSheet(maxWidth = 560.dp, scrollBottomInset = true)
    entry<ExamTimeRoute>(metadata = AlertDialogSceneStrategy.alertDialog()) { ExamOverlayContent(stores, it) }
    entry<ExamDateRoute>(
        metadata = DialogSceneStrategy.dialog(DialogProperties(usePlatformDefaultWidth = false)),
    ) { ExamOverlayContent(stores, it) }
    entry<ExamManualListRoute>(metadata = sheet) { ExamOverlayContent(stores, it) }
    entry<ExamEditRoute>(metadata = sheet) { ExamOverlayContent(stores, it) }
    entry<ExamRemoveRoute>(metadata = AlertDialogSceneStrategy.alertDialog()) { ExamOverlayContent(stores, it) }
    entry<ExamDataRoute>(metadata = sheet) { ExamOverlayContent(stores, it) }
    entry<ExamChoicesRoute>(metadata = sheet) { ExamOverlayContent(stores, it) }
    entry<ExamClassesRoute>(metadata = sheet) { ExamOverlayContent(stores, it) }
    entry<ExamDeleteRoute>(metadata = AlertDialogSceneStrategy.alertDialog()) { ExamOverlayContent(stores, it) }
}

// Only an explicit save or semester selection leaves the whole management stack.
internal fun MutableList<NavKey>.finishExamSelection(route: ExamOverlay): Boolean {
    if (lastOrNull() != route) return false
    val parent = indexOfLast { it !is ExamOverlay }
    if (getOrNull(parent) != ExamRoute) return false
    while (lastIndex > parent) removeAt(lastIndex)
    return true
}

@Composable
private fun ExamOverlayContent(stores: ViewModelStoreProvider, route: ExamOverlay) {
    val stack = LocalBackStack.current
    val results = LocalResultEventBus.current
    // Use the list entry's store, so opening a sheet never creates another sync job.
    val owner = rememberViewModelStoreOwner(ExamStoreKey, stores, savedStateRegistryOwner = null)
    val model = koinViewModel<ExamViewModel>(viewModelStoreOwner = owner)
    val state by model.imports.collectAsState()
    val local = state ?: return
    fun close() {
        if (stack.lastOrNull() == route) stack.popDestination()
    }
    if (local.ownerKey != route.owner) {
        LaunchedEffect(stack.lastOrNull()) { close() }
        return
    }
    fun select(selection: ExamSelection) {
        if (stack.finishExamSelection(route)) results.sendResult(selection)
    }
    fun push(next: ExamOverlay) {
        if (stack.lastOrNull() == route) stack.add(next)
    }
    when (route) {
        is ExamTimeRoute -> ExamTimeDialog(route, ::close) {
            results.sendResult(ExamTimeSelection(route.start, it))
            close()
        }
        is ExamDateRoute -> CompactDateDialog(
            initial = route.date,
            first = LocalDate(1900, 1, 1),
            last = LocalDate(2100, 12, 31),
            confirmLabel = stringResource(Res.string.confirm),
            onCancel = ::close,
            onConfirm = {
                results.sendResult(ExamDateSelection(it))
                close()
            },
        )
        is ManualExamRoute -> {
            val term = route.term
            val id = route.id
            val active = stack.lastOrNull() == route
            val editor by produceState<Pair<ExamViewModel.ImportState, ExamSchedule?>?>(null, local, term, active) {
                if (active) value = model.readEditor(local, term)
            }
            val data = editor
            val exam = data?.first?.manual?.firstOrNull { it.manualId == id }
            fun finish() {
                if (stack.lastOrNull() != route) return
                if (route is ExamEditRoute && id == null && stack.getOrNull(stack.lastIndex - 1) == ExamRoute) {
                    return select(ExamSelection(term))
                }
                close()
                if (stack.lastOrNull() is ExamDetailRoute) stack.popDestination()
            }
            if (data == null) LoadingContent()
            else if (id != null && exam == null) LaunchedEffect(Unit) { close() }
            else if (route is ExamManualListRoute) {
                if (data.first.manual.isEmpty()) LaunchedEffect(active) { close() }
                else ExamManualList(data.first, ::push)
            } else if (route is ExamRemoveRoute) {
                ExamRemoveDialog(model, data.first, exam, ::close, ::finish)
            } else {
                ExamEditSheet(model, data.first, data.second, exam, ::push, ::finish)
            }
        }
        is ExamDataRoute -> ExamDataSheet(model, local, ::push, ::select)
        is ExamDeleteRoute -> ExamDeleteDialog(model, local, route, ::close)
        is ExamTableRoute -> {
            val editor by produceState<Pair<ExamViewModel.ImportState, ExamSchedule?>?>(
                null, local, route.term,
            ) { value = model.readEditor(local, route.term) }
            val data = editor
            if (data == null) {
                LoadingContent()
            } else if (data.first.table == null) {
                LaunchedEffect(stack.lastOrNull()) { close() }
            } else if (route is ExamChoicesRoute) {
                ExamChoiceSheet(model, local, data.first, data.second?.exams.orEmpty(), ::push, ::select)
            } else {
                ExamClassesSheet(data.first, route as ExamClassesRoute)
            }
        }
    }
}
