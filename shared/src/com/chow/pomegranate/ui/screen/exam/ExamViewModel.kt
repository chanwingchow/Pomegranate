package com.chow.pomegranate.ui.screen.exam

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chow.pomegranate.repository.AcademicSnapshotRepository
import com.chow.pomegranate.repository.ExamRepository
import com.chow.pomegranate.service.academic.affairs.model.ExamSchedule
import com.chow.pomegranate.service.foundation.Semester
import com.chow.pomegranate.repository.LocalAcademicLoad
import com.chow.pomegranate.repository.loadLocalFirst
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import org.koin.core.annotation.KoinViewModel
import com.chow.pomegranate.session.SessionManager

/** 考试安排页 UI 状态。 */
sealed interface ExamUiState {
    /** 加载中。 */
    data object Loading : ExamUiState

    /** 尚未登录，不能请求受保护接口。 */
    data object NotLoggedIn : ExamUiState

    /** 加载成功。 */
    data class Success(val examSchedule: ExamSchedule, val cachedAtMillis: Long?) : ExamUiState

    /** 加载失败。 */
    data class Error(val throwable: Throwable) : ExamUiState
}

/** 考试安排页 ViewModel。 */
@KoinViewModel
class ExamViewModel(
    private val repository: ExamRepository,
    private val sessionManager: SessionManager,
    private val snapshots: AcademicSnapshotRepository,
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

    @OptIn(ExperimentalCoroutinesApi::class)
    val savedSemesters = sessionManager.localAccount.distinctUntilChanged().flatMapLatest { account ->
        account?.let { snapshots.observeSemesters(it, "exam:") } ?: flowOf(emptyList())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(), emptyList())

    fun selectSemester(value: Semester) {
        if (semester.value == value) return
        uiState.value = ExamUiState.Loading
        semester.value = value
    }

    private val refreshRequests = MutableSharedFlow<Boolean>(extraBufferCapacity = 1)

    init {
        viewModelScope.launch {
            sessionManager.localAccount.distinctUntilChanged().collectLatest { account ->
                if (account == null) {
                    uiState.value = ExamUiState.NotLoggedIn
                    return@collectLatest
                }
                semester.collectLatest { semester ->
                    uiState.value = ExamUiState.Loading
                    refreshRequests.onStart { emit(false) }.collectLatest { manual ->
                        isRefreshing.value = manual
                        try {
                            val results = snapshots.loadLocalFirst(
                                sessionManager, account, "exam:$semester", ExamSchedule.serializer(),
                            ) {
                                repository.getExamSchedule(semester).also {
                                    check(it.semester == semester && (account.isDemo || it.userId == account.userId))
                                }
                            }
                            results.collect { result ->
                                val hasData = uiState.value is ExamUiState.Success
                                when (result) {
                                    is LocalAcademicLoad.Data -> uiState.value = ExamUiState.Success(result.value, result.cachedAtMillis)
                                    LocalAcademicLoad.NotLoggedIn -> {
                                        if (!hasData) uiState.value = ExamUiState.NotLoggedIn
                                        else if (manual) mutableRefreshFailures.tryEmit(Unit)
                                        isRefreshing.value = false
                                    }
                                    is LocalAcademicLoad.Failure -> if (!hasData) {
                                        uiState.value = ExamUiState.Error(result.error)
                                    } else if (manual) mutableRefreshFailures.tryEmit(Unit)
                                }
                            }
                        } finally {
                            isRefreshing.value = false
                        }
                    }
                }
            }
        }
    }

    /** 从教务系统刷新考试安排。 */
    fun refresh() {
        refreshRequests.tryEmit(true)
    }
}
