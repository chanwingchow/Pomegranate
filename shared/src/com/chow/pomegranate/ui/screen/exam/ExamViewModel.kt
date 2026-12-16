package com.chow.pomegranate.ui.screen.exam

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chow.pomegranate.repository.AcademicSnapshotRepository
import com.chow.pomegranate.repository.ExamDisplayPreferences
import com.chow.pomegranate.repository.ExamRepository
import com.chow.pomegranate.repository.ExamTable
import com.chow.pomegranate.repository.LocalAcademicLoad
import com.chow.pomegranate.repository.SyncPolicy
import com.chow.pomegranate.repository.TimetableRepository
import com.chow.pomegranate.repository.loadLocalFirst
import com.chow.pomegranate.repository.match
import com.chow.pomegranate.repository.parseExamTable
import com.chow.pomegranate.repository.readExamRows
import com.chow.pomegranate.repository.syncPolicy
import com.chow.pomegranate.repository.withImports
import com.chow.pomegranate.service.academic.affairs.model.ExamSchedule
import com.chow.pomegranate.service.academic.affairs.model.TimetableCourse
import com.chow.pomegranate.service.foundation.Semester
import com.chow.pomegranate.session.LocalAccount
import com.chow.pomegranate.session.SessionManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.core.annotation.KoinViewModel

// Only used for imported files. Never pass this storage key to academic services.
private val guestImports = LocalAccount("guest:exam_import")

/** 考试安排页 UI 状态。 */
sealed interface ExamUiState {
    /** 加载中。 */
    data object Loading : ExamUiState

    /** 尚未登录，不能请求受保护接口。 */
    data object NotLoggedIn : ExamUiState

    /** 加载成功。 */
    data class Success(
        val examSchedule: ExamSchedule,
        val cachedAtMillis: Long?,
        val syncing: Boolean = false,
        val browsingTable: Boolean = false,
    ) : ExamUiState

    /** 加载失败。 */
    data class Error(val throwable: Throwable) : ExamUiState
}

/** 考试安排页 ViewModel。 */
@KoinViewModel
class ExamViewModel(
    private val repository: ExamRepository,
    private val sessionManager: SessionManager,
    private val snapshots: AcademicSnapshotRepository,
    private val timetables: TimetableRepository,
    private val preferences: ExamDisplayPreferences,
) : ViewModel() {
    /** 当前 UI 状态。 */
    val uiState: StateFlow<ExamUiState>
        field = MutableStateFlow<ExamUiState>(ExamUiState.Loading)

    val isRefreshing: StateFlow<Boolean>
        field = MutableStateFlow(false)

    private val mutableRefreshFailures = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val refreshFailures = mutableRefreshFailures.asSharedFlow()

    val semester: StateFlow<Semester>
        field = MutableStateFlow(Semester.now())

    internal fun importedSemesters(owner: LocalAccount?) =
        snapshots.observeSemesters(owner ?: guestImports, "exam_import:")

    private fun examSemesters(owner: LocalAccount?) = combine(
        owner?.let { snapshots.observeSemesters(it, "exam:") } ?: flowOf(emptyList()),
        importedSemesters(owner),
    ) { official, imported -> (official + imported).distinct().sortedDescending() }

    internal data class SavedExams(val term: Semester, val officialCount: Int?, val importCount: Int?) {
        val hasData get() = (officialCount ?: 0) > 0 || (importCount ?: 0) > 0
    }

    // Load counts only while the management sheet is visible.
    internal fun savedExams(owner: LocalAccount?) = examSemesters(owner).map { terms ->
        terms.mapNotNull { term ->
            val official = owner?.let { snapshots.read(it, "exam:$term", ExamSchedule.serializer()) }
            val imported = snapshots.read(owner ?: guestImports, "exam_import:$term", ExamTable.serializer())
            if (official == null && imported == null) null
            else SavedExams(term, official?.exams?.size, imported?.records?.size)
        }
    }

    internal suspend fun deleteOfficialCache(state: ImportState, term: Semester) {
        val owner = checkNotNull(state.owner)
        check(sessionManager.localAccount.first() == owner && semester.value == state.term)
        // Stop an in-flight sync before deleting, but leave the refresh listener running.
        if (term == state.term) pendingSync?.cancelAndJoin()
        snapshots.delete(owner, "exam:$term")
        if (imports.value?.owner == owner && semester.value == term) {
            official = ExamUiState.Success(
                ExamSchedule(owner.userId, term, emptyList()), null,
            )
        }
    }

    fun selectSemester(value: Semester) {
        if (semester.value == value) return
        uiState.value = ExamUiState.Loading
        semester.value = value
    }

    private val refreshRequests = MutableSharedFlow<Boolean>(extraBufferCapacity = 1)

    internal data class ImportState(
        val owner: LocalAccount?,
        val term: Semester,
        val table: ExamTable?,
        val courses: List<TimetableCourse>,
        val autoMatch: Boolean,
    ) {
        val ownerKey = owner?.let { "${it.isDemo}:${it.userId}" }
        val hasTimetable = courses.any { !it.isAudited }
        val manual = !autoMatch || !hasTimetable
        fun optionsFor(source: ExamTable) = source.match(courses, browseAll = manual, autoMatch = !manual)
        val options = table?.let(::optionsFor).orEmpty()
        val exams = options.filter { it.selected }.map { it.exam }
    }

    internal val imports: StateFlow<ImportState?>
        field = MutableStateFlow<ImportState?>(null)

    private var official: ExamUiState = ExamUiState.Loading
        set(value) {
            field = value
            publish()
        }

    private var autoMatch = true

    internal fun setAutoMatch(enabled: Boolean) {
        viewModelScope.launch { preferences.setAutoMatch(enabled) }
    }

    internal val showImportsWithOfficial: StateFlow<Boolean>
        field = MutableStateFlow(false)

    internal fun setShowImportsWithOfficial(enabled: Boolean) {
        viewModelScope.launch { preferences.setShowImportsWithOfficial(enabled) }
    }

    private fun publish() {
        val local = imports.value
        val remote = official
        val hasOfficial = remote is ExamUiState.Success && remote.examSchedule.exams.isNotEmpty()
        if (local?.table == null || (hasOfficial && !showImportsWithOfficial.value)) {
            uiState.value = remote
            return
        }
        val base = remote as? ExamUiState.Success ?: ExamUiState.Success(
            ExamSchedule(local.owner?.userId.orEmpty(), local.term, emptyList()), null,
            syncing = remote == ExamUiState.Loading,
        )
        // In manual mode without personal choices, browse the school schedule without a personal countdown.
        val browse = local.manual && local.exams.isEmpty() && base.examSchedule.exams.isEmpty()
        val entries = if (browse) local.options.map { it.exam } else local.exams
        uiState.value = base.copy(examSchedule = base.examSchedule.withImports(entries), browsingTable = browse)
    }

    // Browsing a different term must not change the list underneath the sheet or start a sync.
    internal suspend fun readEditor(state: ImportState, term: Semester): Pair<ImportState, ExamSchedule?> {
        val owner = state.owner
        val data = if (term == state.term) state else ImportState(
            owner, term, snapshots.read(owner ?: guestImports, "exam_import:$term", ExamTable.serializer()),
            owner?.let { timetables.readSaved(it, term) }?.courses.orEmpty(), state.autoMatch,
        )
        val exams = owner?.let { snapshots.read(it, "exam:$term", ExamSchedule.serializer()) }
        return data to exams
    }

    internal suspend fun importFile(state: ImportState, bytes: ByteArray): Semester {
        val (term, table) = withContext(Dispatchers.Default) { parseExamTable(readExamRows(bytes)) }
        val previous = snapshots.read(state.owner ?: guestImports, "exam_import:$term", ExamTable.serializer())
        if (previous?.records != table.records) saveImports(state, table, term)
        check(sessionManager.localAccount.first() == state.owner)
        return term
    }

    internal suspend fun saveImports(state: ImportState, table: ExamTable?, term: Semester = state.term) {
        check(sessionManager.localAccount.first() == state.owner && semester.value == state.term)
        val owner = state.owner ?: guestImports
        val key = "exam_import:$term"
        if (table == null) snapshots.delete(owner, key)
        else snapshots.save(owner, key, ExamTable.serializer(), table)
        val current = imports.value
        if (current != null && current.owner == state.owner && current.term == term && semester.value == term) {
            imports.value = current.copy(table = table)
            publish()
        }
    }

    init {
        viewModelScope.launch {
            preferences.autoMatch.distinctUntilChanged().collect { enabled ->
                autoMatch = enabled
                imports.value?.let { current ->
                    imports.value = current.copy(autoMatch = enabled)
                    publish()
                }
            }
        }
        viewModelScope.launch {
            preferences.showImportsWithOfficial.distinctUntilChanged().collect {
                showImportsWithOfficial.value = it
                publish()
            }
        }
        viewModelScope.launch {
            sessionManager.localAccount.distinctUntilChanged().collectLatest { account ->
                imports.value = null
                semester.collectLatest semesterChanged@{ semester ->
                    imports.value = null
                    official = ExamUiState.Loading
                    if (account == null) {
                        val saved = snapshots.read(guestImports, "exam_import:$semester", ExamTable.serializer())
                        imports.value = ImportState(null, semester, saved, emptyList(), autoMatch)
                        official = ExamUiState.NotLoggedIn
                        return@semesterChanged
                    }
                    coroutineScope {
                        launch {
                            val saved = snapshots.read(account, "exam_import:$semester", ExamTable.serializer())
                            timetables.observeSaved(account, semester).collect { timetable ->
                                val courses = timetable?.courses.orEmpty()
                                imports.value = imports.value?.copy(courses = courses)
                                    ?: ImportState(account, semester, saved, courses, autoMatch)
                                publish()
                            }
                        }
                        loadOfficial(account, semester)
                    }
                }
            }
        }
    }

    private var pendingSync: Job? = null

    private suspend fun loadOfficial(account: LocalAccount, semester: Semester) = coroutineScope {
        refreshRequests.onStart { emit(false) }.collect { manual ->
            pendingSync?.cancelAndJoin()
            pendingSync = launch { syncOfficial(account, semester, manual) }
        }
    }

    private suspend fun syncOfficial(account: LocalAccount, semester: Semester, manual: Boolean) {
        isRefreshing.value = manual
        try {
            val results = snapshots.loadLocalFirst(
                sessionManager, account, "exam:$semester", ExamSchedule.serializer(),
                manual = manual, policy = semester.syncPolicy(SyncPolicy.OnEntry),
            ) {
                repository.getExamSchedule(semester).also {
                    check(it.semester == semester && (account.isDemo || it.userId == account.userId))
                }
            }
            results.collect { result ->
                val displayed = official as? ExamUiState.Success
                when (result) {
                    is LocalAcademicLoad.Data -> official = ExamUiState.Success(
                        result.value, result.cachedAtMillis,
                        syncing = result.cachedAtMillis != null && (manual || semester >= Semester.now()),
                    )
                    LocalAcademicLoad.NotLoggedIn -> {
                        if (displayed == null) official = ExamUiState.NotLoggedIn
                        else official = displayed.copy(syncing = false)
                        isRefreshing.value = false
                    }
                    is LocalAcademicLoad.Failure -> if (displayed == null) {
                        official = ExamUiState.Error(result.error)
                        if (manual && imports.value?.table != null) mutableRefreshFailures.tryEmit(Unit)
                    } else {
                        official = displayed.copy(syncing = false)
                        mutableRefreshFailures.tryEmit(Unit)
                    }
                }
            }
        } finally {
            isRefreshing.value = false
        }
    }

    /** 从教务系统刷新考试安排。 */
    fun refresh() {
        refreshRequests.tryEmit(true)
    }
}
