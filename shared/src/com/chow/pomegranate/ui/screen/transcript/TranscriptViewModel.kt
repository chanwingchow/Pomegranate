package com.chow.pomegranate.ui.screen.transcript

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chow.pomegranate.data.local.PreferenceKeys
import com.chow.pomegranate.repository.AcademicSnapshotRepository
import com.chow.pomegranate.repository.AppPreferenceRepository
import com.chow.pomegranate.repository.TranscriptRepository
import com.chow.pomegranate.service.academic.affairs.model.CourseTranscript
import com.chow.pomegranate.service.academic.affairs.model.LevelTranscript
import com.chow.pomegranate.session.SessionManager
import com.chow.pomegranate.repository.LocalAcademicLoad
import com.chow.pomegranate.repository.loadLocalFirst
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.koin.core.annotation.KoinViewModel

/** 成绩页 UI 状态。 */
sealed interface TranscriptUiState {
    data object Loading : TranscriptUiState
    data object NotLoggedIn : TranscriptUiState
    data class Content(
        val course: Result<CourseTranscript>? = null,
        val level: Result<LevelTranscript>? = null,
        val courseCachedAt: Long? = null,
        val levelCachedAt: Long? = null,
        val courseUpdating: Boolean = false,
        val levelUpdating: Boolean = false,
    ) : TranscriptUiState
}

internal enum class TranscriptTab { Course, Level }

data class TranscriptFilters(
    val courseKeyword: String = "",
    val levelKeyword: String = "",
    val semester: String? = null,
    val failedOnly: Boolean = false,
)

/** 成绩页 ViewModel。 */
@KoinViewModel
class TranscriptViewModel(
    private val repository: TranscriptRepository,
    private val sessionManager: SessionManager,
    private val snapshots: AcademicSnapshotRepository,
    private val preferences: AppPreferenceRepository,
) : ViewModel() {
    /** 当前 UI 状态。 */
    val uiState: StateFlow<TranscriptUiState>
        field = MutableStateFlow<TranscriptUiState>(TranscriptUiState.Loading)

    val isRefreshing: StateFlow<Boolean>
        field = MutableStateFlow(false)

    private val mutableRefreshFailures = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val refreshFailures = mutableRefreshFailures.asSharedFlow()

    val filters: StateFlow<TranscriptFilters>
        field = MutableStateFlow(TranscriptFilters())
    internal val compactCourseGrades: StateFlow<Boolean?> = preferences
        .observe(PreferenceKeys.COURSE_GRADES_COMPACT_LAYOUT)
        .map { it == "true" }
        .stateIn(viewModelScope, SharingStarted.Eagerly, initialValue = null)
    private val layoutChanges = Mutex()

    private var filtersOwner: String? = null
    private data class RefreshRequest(val tab: TranscriptTab? = null, val manual: Boolean = false)
    private val refreshRequests = MutableSharedFlow<RefreshRequest>(extraBufferCapacity = 1)

    init {
        viewModelScope.launch {
            sessionManager.localAccount.distinctUntilChanged().collectLatest { account ->
                filters.value = TranscriptFilters()
                filtersOwner = null
                if (account == null) {
                    uiState.value = TranscriptUiState.NotLoggedIn
                    return@collectLatest
                }
                uiState.value = TranscriptUiState.Loading
                refreshRequests.onStart { emit(RefreshRequest()) }.collectLatest { (tab, manual) ->
                    isRefreshing.value = manual
                    try {
                        coroutineScope {
                            if (tab != TranscriptTab.Level) launch {
                                snapshots.loadLocalFirst(sessionManager, account, "course_transcript", CourseTranscript.serializer(), manual = manual) {
                                    repository.getCourseTranscript().also { check(account.isDemo || it.userId == account.userId) }
                                }.collect { result ->
                                    when (result) {
                                        is LocalAcademicLoad.Data -> {
                                            val course = result.value
                                            if (filtersOwner != course.userId) {
                                                filters.value = filters.value.copy(semester = course.items.defaultTranscriptSemester())
                                                filtersOwner = course.userId
                                            }
                                            updateContent {
                                                it.copy(
                                                    course = Result.success(course),
                                                    courseCachedAt = result.cachedAtMillis,
                                                    courseUpdating = !manual && result.cachedAtMillis != null,
                                                )
                                            }
                                        }
                                        is LocalAcademicLoad.Failure -> updateContent {
                                            if (it.course?.isSuccess == true) {
                                                mutableRefreshFailures.tryEmit(Unit)
                                                it.copy(courseUpdating = false)
                                            } else it.copy(course = Result.failure(result.error))
                                        }
                                        LocalAcademicLoad.NotLoggedIn -> showLoginIfEmpty(TranscriptTab.Course)
                                    }
                                }
                            }
                            if (tab != TranscriptTab.Course) launch {
                                snapshots.loadLocalFirst(sessionManager, account, "level_transcript", LevelTranscript.serializer(), manual = manual) {
                                    repository.getLevelTranscript().also { check(account.isDemo || it.userId == account.userId) }
                                }.collect { result ->
                                    when (result) {
                                        is LocalAcademicLoad.Data -> updateContent {
                                            it.copy(
                                                level = Result.success(result.value),
                                                levelCachedAt = result.cachedAtMillis,
                                                levelUpdating = !manual && result.cachedAtMillis != null,
                                            )
                                        }
                                        is LocalAcademicLoad.Failure -> updateContent {
                                            if (it.level?.isSuccess == true) {
                                                mutableRefreshFailures.tryEmit(Unit)
                                                it.copy(levelUpdating = false)
                                            } else it.copy(level = Result.failure(result.error))
                                        }
                                        LocalAcademicLoad.NotLoggedIn -> showLoginIfEmpty(TranscriptTab.Level)
                                    }
                                }
                            }
                        }
                    } finally {
                        val current = uiState.value as? TranscriptUiState.Content
                        if (current != null && (current.courseUpdating || current.levelUpdating)) {
                            uiState.value = current.copy(courseUpdating = false, levelUpdating = false)
                        }
                        isRefreshing.value = false
                    }
                }
            }
        }
    }

    /** 从教务系统刷新成绩。 */
    fun refresh() {
        refreshRequests.tryEmit(RefreshRequest(manual = true))
    }

    internal fun retry(tab: TranscriptTab) {
        refreshRequests.tryEmit(RefreshRequest(tab, manual = true))
    }

    private fun updateContent(transform: (TranscriptUiState.Content) -> TranscriptUiState.Content) {
        uiState.update { transform(it as? TranscriptUiState.Content ?: TranscriptUiState.Content()) }
    }

    private fun showLoginIfEmpty(tab: TranscriptTab) {
        if (uiState.value !is TranscriptUiState.Content) {
            uiState.value = TranscriptUiState.NotLoggedIn
        } else {
            updateContent {
                if (tab == TranscriptTab.Course) it.copy(courseUpdating = false) else it.copy(levelUpdating = false)
            }
            mutableRefreshFailures.tryEmit(Unit)
        }
        isRefreshing.value = false
    }

    fun submitCourseKeyword(keyword: String) {
        filters.value = filters.value.copy(courseKeyword = keyword)
    }

    fun submitLevelKeyword(keyword: String) {
        filters.value = filters.value.copy(levelKeyword = keyword)
    }

    fun selectSemester(semester: String?) {
        filters.value = filters.value.copy(semester = semester)
    }

    fun showFailedOnly(value: Boolean) {
        filters.value = filters.value.copy(failedOnly = value)
    }

    internal fun toggleCourseGradeLayout() {
        viewModelScope.launch {
            layoutChanges.withLock {
                val key = PreferenceKeys.COURSE_GRADES_COMPACT_LAYOUT
                val compact = preferences.get(key) == "true"
                preferences.set(key, (!compact).toString())
            }
        }
    }
}
