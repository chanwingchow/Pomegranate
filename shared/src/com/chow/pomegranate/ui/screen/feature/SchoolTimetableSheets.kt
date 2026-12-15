package com.chow.pomegranate.ui.screen.feature

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.result.LocalResultEventBus
import androidx.navigation3.runtime.result.ResultEffect
import com.chow.pomegranate.Res
import com.chow.pomegranate.calendar_delete_named
import com.chow.pomegranate.calendar_delete_message
import com.chow.pomegranate.calendar_delete_title
import com.chow.pomegranate.delete_failed
import com.chow.pomegranate.repository.AcademicSnapshotRepository
import com.chow.pomegranate.repository.CampusCalendarPrefix
import com.chow.pomegranate.repository.CampusCalendarRepository
import com.chow.pomegranate.session.LocalAccount
import com.chow.pomegranate.session.SessionManager
import com.chow.pomegranate.utils.runSuspendCatching
import org.koin.compose.koinInject
import com.chow.pomegranate.exemption_delete_named
import com.chow.pomegranate.app_name
import com.chow.pomegranate.course_timetable
import com.chow.pomegranate.cancel
import com.chow.pomegranate.confirm
import com.chow.pomegranate.school_import
import com.chow.pomegranate.school_import_action
import com.chow.pomegranate.school_import_failed
import com.chow.pomegranate.school_import_preview
import com.chow.pomegranate.school_share
import com.chow.pomegranate.school_copy_file
import com.chow.pomegranate.school_file_copied
import com.chow.pomegranate.school_share_failed
import com.chow.pomegranate.school_export
import com.chow.pomegranate.school_exported
import com.chow.pomegranate.school_export_failed
import com.chow.pomegranate.repository.decodeSchoolFile
import com.chow.pomegranate.repository.exportSchoolFile
import com.chow.pomegranate.service.academic.affairs.model.CourseTimetable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.chow.pomegranate.courses_and_sessions
import com.chow.pomegranate.delete_named_offline_timetable
import com.chow.pomegranate.no_offline_timetables
import com.chow.pomegranate.offline_timetable_delete_failed
import com.chow.pomegranate.offline_timetable_deleted
import com.chow.pomegranate.offline_timetables
import com.chow.pomegranate.repository.SchoolTimetableRepository
import com.chow.pomegranate.semesters_load_failed
import com.chow.pomegranate.service.foundation.Semester
import com.chow.pomegranate.switch_semester
import com.chow.pomegranate.ui.component.*
import com.chow.pomegranate.ui.navigation.LocalBackStack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.annotation.KoinViewModel

@Serializable
data class SchoolSemesterRoute(
    val selected: String,
    val offline: List<String> = emptyList(),
    val manageTimetables: Boolean = false,
    val manageExemptions: Boolean = false,
    val manageCalendars: Boolean = false,
) : NavKey

@Serializable
data object SchoolTimetableDataRoute : NavKey

@Serializable
data class SchoolTimetableDeleteRoute(val owner: String, val semester: String) : NavKey
internal data class SchoolSemesterSelection(val semester: String, val imported: Boolean = false)
private data class SchoolDataFeedback(val text: String)

@KoinViewModel
class SchoolTimetableSheetsViewModel(private val repository: SchoolTimetableRepository) :
    ViewModel() {
    val owner = repository.owners.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val saved = combine(owner, repository.savedByOwner) { key, entries -> entries[key].orEmpty() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val semesters: StateFlow<List<Semester>>
        field = MutableStateFlow(emptyList())
    val loading: StateFlow<Boolean>
        field = MutableStateFlow(false)
    val error: StateFlow<Boolean>
        field = MutableStateFlow(false)
    val busy: StateFlow<Boolean>
        field = MutableStateFlow(false)

    init {
        viewModelScope.launch { owner.collectLatest { if (it != null) repository.readSaved() } }
    }

    fun loadSemesters(selected: String) {
        if (loading.value || semesters.value.isNotEmpty()) return
        loading.value = true
        viewModelScope.launch {
            try {
                semesters.value = repository.semesters(Semester.parse(selected))
                error.value = false
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                error.value = true
            } finally {
                loading.value = false
            }
        }
    }

    suspend fun importTimetable(owner: String, timetable: CourseTimetable) =
        repository.importTimetable(owner, timetable)

    fun delete(owner: String, semester: String, onResult: (Boolean) -> Unit) {
        if (busy.value) return
        busy.value = true
        viewModelScope.launch {
            try {
                repository.delete(owner, Semester.parse(semester)); onResult(true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                onResult(false)
            } finally {
                busy.value = false
            }
        }
    }
}

@Composable
private fun schoolSheetHeight() =
    with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() * .8f }

@Composable
internal fun SchoolSemesterSheet(
    route: SchoolSemesterRoute,
    viewModel: SchoolTimetableSheetsViewModel = koinViewModel()
) {
    val stack = LocalBackStack.current
    val results = LocalResultEventBus.current
    val semesters by viewModel.semesters.collectAsState()
    val saved by viewModel.saved.collectAsState()
    val loading by viewModel.loading.collectAsState()
    val error by viewModel.error.collectAsState()
    LaunchedEffect(route.selected) { viewModel.loadSemesters(route.selected) }
    val current = Semester.now()
    val fallback = remember(current, route.selected) {
        (current.year - 5..current.year).flatMap { year ->
            Semester.Term.entries.map {
                Semester(
                    year,
                    it
                )
            }
        }
            .filter { it <= current.next() } + Semester.parse(route.selected)
    }
    val prefix = when {
        route.manageCalendars -> CampusCalendarPrefix
        route.manageExemptions -> ExemptionPrefix
        else -> null
    }
    val cacheOwner = if (prefix != null) snapshotAccount().value else null
    val cached = if (prefix != null) savedSnapshotSemesters(cacheOwner, prefix).value else emptyList()
    var pendingCalendar by remember(cacheOwner) { mutableStateOf<Semester?>(null) }
    val options = (semesters + fallback + if (prefix != null) cached
        else saved.map { it.timetable.semester } + route.offline.map(Semester::parse))
        .distinct().sortedDescending()
    val owner by viewModel.owner.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    ResultEffect<SchoolDataFeedback> { result -> scope.launch { snackbar.showSnackbar(result.text) } }
    val savedSemesters = remember(saved, route, cached) {
        if (prefix != null) cached.toSet()
        else if (route.manageTimetables) saved.map { it.timetable.semester }.toSet()
        else route.offline.map(Semester::parse).toSet()
    }
    Box(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().heightIn(max = schoolSheetHeight())) {
            Text(
                stringResource(Res.string.switch_semester),
                Modifier.padding(horizontal = 24.dp).padding(bottom = 16.dp),
                style = MaterialTheme.typography.titleLarge,
            )
            LazyColumn(
                Modifier.fillMaxWidth().weight(1f, fill = false),
                contentPadding = PaddingValues(start = 24.dp, end = 24.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (loading) item {
                    Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                        PomLoadingIndicator()
                    }
                }
                if (error) item {
                    TextButton(onClick = { viewModel.loadSemesters(route.selected) }) {
                        Text(stringResource(Res.string.semesters_load_failed))
                    }
                }
                items(options, key = { it.toString() }) { semester ->
                    val key = owner
                    val isSaved = semester in savedSemesters
                    TimetableSemesterRow(
                        semester = semester,
                        selected = semester.toString() == route.selected,
                        current = semester == current,
                        saved = isSaved,
                        onSelect = {
                            results.sendResult(SchoolSemesterSelection(semester.toString()))
                            stack.removeLastOrNull()
                        },
                        deleteDescription = if (route.manageCalendars && isSaved && semester != current) {
                            stringResource(Res.string.calendar_delete_named, semester.toString())
                        } else if (route.manageExemptions && isSaved) {
                            stringResource(Res.string.exemption_delete_named, semester.toString())
                        } else null,
                        onDelete = when {
                            !isSaved -> null
                            route.manageCalendars && (semester == current || cacheOwner == null) -> null
                            route.manageCalendars -> ({ pendingCalendar = semester })
                            route.manageExemptions && cacheOwner != null -> ({
                                stack.add(ExemptionDeleteRoute(cacheOwner.userId, cacheOwner.isDemo, semester.toString()))
                            })
                            route.manageTimetables && key != null -> ({
                                stack.add(SchoolTimetableDeleteRoute(key, semester.toString()))
                            })
                            else -> null
                        },
                    )
                }
            }
        }
        AppSnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }
    val target = pendingCalendar
    if (target != null && cacheOwner != null) {
        CalendarDeleteConfirmation(cacheOwner, target, onDismiss = { pendingCalendar = null }) {
            pendingCalendar = null
            if (target.toString() == route.selected && stack.lastOrNull() == route) {
                results.sendResult(SchoolSemesterSelection(Semester.now().toString()))
                stack.removeLastOrNull()
            }
        }
    }
}

@Composable
private fun snapshotAccount(): State<LocalAccount?> {
    val session = koinInject<SessionManager>()
    return remember(session) { session.localAccount }.collectAsState(null)
}

@Composable
private fun savedSnapshotSemesters(account: LocalAccount?, prefix: String) = key(account) {
    val snapshots = koinInject<AcademicSnapshotRepository>()
    remember(snapshots, account, prefix) {
        account?.let { snapshots.observeSemesters(it, prefix) } ?: flowOf(emptyList())
    }.collectAsState(emptyList())
}

@Composable
private fun CalendarDeleteConfirmation(
    account: LocalAccount,
    semester: Semester,
    onDismiss: () -> Unit,
    onDeleted: () -> Unit,
) {
    val calendars = koinInject<CampusCalendarRepository>()
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    OfflineTimetableDeleteConfirmation(
        semester = semester.toString(),
        title = stringResource(Res.string.calendar_delete_title),
        message = stringResource(Res.string.calendar_delete_message, semester.toString()) +
            if (failed) "\n" + stringResource(Res.string.delete_failed) else "",
        busy = busy,
        onDismiss = onDismiss,
        onConfirm = {
            if (!busy) {
                busy = true
                scope.launch {
                    failed = runSuspendCatching { calendars.deleteSaved(account, semester) }.isFailure
                    busy = false
                    if (!failed) onDeleted()
                }
            }
        },
    )
}

private sealed interface SchoolTransfer {
    data object Import : SchoolTransfer
    data class Share(val semester: Semester) : SchoolTransfer
    data class Export(val semester: Semester) : SchoolTransfer
}

@Composable
internal fun SchoolTimetableDataSheet(viewModel: SchoolTimetableSheetsViewModel = koinViewModel()) {
    val saved by viewModel.saved.collectAsState()
    val owner by viewModel.owner.collectAsState()
    val stack = LocalBackStack.current
    val results = LocalResultEventBus.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    ResultEffect<SchoolDataFeedback> { result -> scope.launch { snackbar.showSnackbar(result.text) } }
    val picker = rememberSchoolFilePicker()
    val filePrefix = "${stringResource(Res.string.app_name)}-${stringResource(Res.string.course_timetable)}"
    var pending by remember(owner) { mutableStateOf<CourseTimetable?>(null) }
    var activeTransfer by remember { mutableStateOf<SchoolTransfer?>(null) }
    val importFailed = stringResource(Res.string.school_import_failed)
    val shareFailed = stringResource(Res.string.school_share_failed)
    val copied = stringResource(Res.string.school_file_copied)
    val exportFailed = stringResource(Res.string.school_export_failed)
    val exported = stringResource(Res.string.school_exported)
    val key = owner
    fun transfer(operation: SchoolTransfer, failure: String, action: suspend () -> Unit) {
        if (activeTransfer != null) return
        activeTransfer = operation
        scope.launch {
            try {
                action()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                scope.launch { snackbar.showSnackbar(failure) }
            } finally {
                activeTransfer = null
            }
        }
    }
    pending?.let { timetable ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text(stringResource(Res.string.school_import)) },
            text = {
                Text(stringResource(Res.string.school_import_preview, timetable.semester, timetable.courses.size))
            },
            confirmButton = {
                TextButton(onClick = {
                    pending = null
                    if (key != null) transfer(SchoolTransfer.Import, importFailed) {
                        viewModel.importTimetable(key, timetable)
                        results.sendResult(SchoolSemesterSelection(timetable.semester.toString(), imported = true))
                        stack.removeLastOrNull()
                    }
                }) { Text(stringResource(Res.string.confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { pending = null }) { Text(stringResource(Res.string.cancel)) }
            },
        )
    }
    Box(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().heightIn(max = schoolSheetHeight())) {
            Row(
                Modifier.fillMaxWidth().padding(start = 24.dp, end = 16.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    stringResource(Res.string.offline_timetables),
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleLarge,
                )
                TextButton(
                    enabled = key != null && activeTransfer == null,
                    onClick = {
                        transfer(SchoolTransfer.Import, importFailed) {
                            val bytes = picker.open() ?: return@transfer
                            pending = withContext(Dispatchers.Default) { decodeSchoolFile(bytes) }
                        }
                    },
                ) {
                    if (activeTransfer == SchoolTransfer.Import) {
                        PomLoadingIndicator(size = ButtonDefaults.IconSize)
                    } else {
                        Icon(Icons.Rounded.FolderOpen, null, Modifier.size(ButtonDefaults.IconSize))
                    }
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Text(stringResource(Res.string.school_import_action))
                }
            }
            LazyColumn(
                Modifier.fillMaxWidth().weight(1f, fill = false),
                contentPadding = PaddingValues(start = 24.dp, end = 24.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (saved.isEmpty()) item {
                    EmptyContent(
                        Modifier.fillMaxWidth().height(200.dp),
                        message = stringResource(Res.string.no_offline_timetables)
                    )
                }
                items(saved, key = { it.timetable.semester.toString() }) { entry ->
                    Surface(
                        onClick = {
                            results.sendResult(SchoolSemesterSelection(entry.timetable.semester.toString()))
                            stack.removeLastOrNull()
                        },
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(
                                Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    entry.timetable.semester.toString(),
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    stringResource(
                                        Res.string.courses_and_sessions,
                                        entry.timetable.courses.map { it.name }.distinct().size,
                                        entry.timetable.courses.size
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            val semester = entry.timetable.semester
                            fun sendFile(share: Boolean) {
                                val operation = if (share) SchoolTransfer.Share(semester) else SchoolTransfer.Export(semester)
                                transfer(operation, if (share) shareFailed else exportFailed) {
                                    val name = "$filePrefix-$semester.json"
                                    val bytes = withContext(Dispatchers.Default) { entry.timetable.exportSchoolFile() }
                                    if (share) {
                                        picker.share(name, bytes)
                                        if (picker.copiesToClipboard) scope.launch { snackbar.showSnackbar(copied) }
                                    } else if (picker.save(name, bytes)) {
                                        scope.launch { snackbar.showSnackbar(exported) }
                                    }
                                }
                            }
                            IconButton(enabled = activeTransfer == null, onClick = { sendFile(share = true) }) {
                                if (activeTransfer == SchoolTransfer.Share(semester)) {
                                    PomLoadingIndicator(size = 24.dp)
                                } else if (picker.copiesToClipboard) {
                                    Icon(Icons.Rounded.ContentCopy, stringResource(Res.string.school_copy_file, semester))
                                } else {
                                    Icon(Icons.Rounded.Share, stringResource(Res.string.school_share, semester))
                                }
                            }
                            IconButton(enabled = activeTransfer == null, onClick = { sendFile(share = false) }) {
                                if (activeTransfer == SchoolTransfer.Export(semester)) {
                                    PomLoadingIndicator(size = 24.dp)
                                } else {
                                    Icon(Icons.Rounded.FileDownload, stringResource(Res.string.school_export, semester))
                                }
                            }
                            IconButton(enabled = activeTransfer == null, onClick = {
                                owner?.let { stack.add(SchoolTimetableDeleteRoute(it, entry.timetable.semester.toString())) }
                            }) {
                                Icon(
                                    Icons.Rounded.DeleteOutline,
                                    stringResource(
                                        Res.string.delete_named_offline_timetable,
                                        entry.timetable.semester
                                    ),
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            }
        }
        AppSnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }
}

@Composable
internal fun SchoolTimetableDeleteDialog(
    route: SchoolTimetableDeleteRoute,
    viewModel: SchoolTimetableSheetsViewModel = koinViewModel()
) {
    val deletedMessage = stringResource(Res.string.offline_timetable_deleted)
    val failedMessage = stringResource(Res.string.offline_timetable_delete_failed)
    val busy by viewModel.busy.collectAsState()
    val stack = LocalBackStack.current
    val results = LocalResultEventBus.current
    OfflineTimetableDeleteConfirmation(
        semester = route.semester,
        busy = busy,
        onConfirm = {
            viewModel.delete(route.owner, route.semester) { success ->
                stack.removeLastOrNull()
                results.sendResult(SchoolDataFeedback(if (success) deletedMessage else failedMessage))
            }
        },
        onDismiss = { stack.removeLastOrNull() },
    )
}
