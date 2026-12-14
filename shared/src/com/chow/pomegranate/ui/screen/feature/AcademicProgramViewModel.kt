package com.chow.pomegranate.ui.screen.feature

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chow.pomegranate.repository.AcademicSnapshotRepository
import com.chow.pomegranate.repository.LocalAcademicLoad
import com.chow.pomegranate.repository.SyncPolicy
import com.chow.pomegranate.repository.loadLocalFirst
import com.chow.pomegranate.repository.AcademicProgramRepository
import com.chow.pomegranate.service.academic.affairs.model.AcademicProgram
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.koin.core.annotation.KoinViewModel
import com.chow.pomegranate.session.SessionManager

/** 培养方案页 UI 状态。 */
sealed interface AcademicProgramUiState {
    /** 加载中。 */
    data object Loading : AcademicProgramUiState

    /** 尚未登录，不能请求受保护接口。 */
    data object NotLoggedIn : AcademicProgramUiState

    /**
     * 加载成功。
     *
     * @property html 培养方案 HTML，直接交给 HTML 渲染组件展示
     */
    data class Success(val html: String, val cachedAtMillis: Long? = null, val updating: Boolean = false) : AcademicProgramUiState

    /** 加载失败。 */
    data class Error(val throwable: Throwable) : AcademicProgramUiState
}

/** 培养方案页 ViewModel。 */
@KoinViewModel
class AcademicProgramViewModel(
    private val repository: AcademicProgramRepository,
    private val sessionManager: SessionManager,
    private val snapshots: AcademicSnapshotRepository,
) : ViewModel() {
    /** 当前 UI 状态。 */
    val uiState: StateFlow<AcademicProgramUiState>
        field = MutableStateFlow<AcademicProgramUiState>(AcademicProgramUiState.Loading)

    val isRefreshing: StateFlow<Boolean>
        field = MutableStateFlow(false)

    private val mutableRefreshFailures = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val refreshFailures = mutableRefreshFailures.asSharedFlow()

    private val refreshRequests = MutableStateFlow(0L)

    init {
        viewModelScope.launch {
            sessionManager.localAccount.distinctUntilChanged().collectLatest { account ->
                if (account == null) {
                    uiState.value = AcademicProgramUiState.NotLoggedIn
                    return@collectLatest
                }
                uiState.value = AcademicProgramUiState.Loading
                val initialRequest = refreshRequests.value
                refreshRequests.collectLatest { request ->
                    val manual = request != initialRequest
                    isRefreshing.value = manual
                    try {
                        snapshots.loadLocalFirst(
                            sessionManager, account, "academic_program", AcademicProgram.serializer(),
                            manual = manual, policy = SyncPolicy.Weekly,
                        ) {
                            val current = uiState.value as? AcademicProgramUiState.Success
                            if (!manual && current?.cachedAtMillis != null) uiState.value = current.copy(updating = true)
                            repository.getAcademicProgram().also { check(account.isDemo || it.userId == account.userId) }
                        }.collect { result ->
                            val hasData = uiState.value is AcademicProgramUiState.Success
                            when (result) {
                                is LocalAcademicLoad.Data -> uiState.value = AcademicProgramUiState.Success(result.value.html, result.cachedAtMillis)
                                LocalAcademicLoad.NotLoggedIn -> {
                                    if (!hasData) uiState.value = AcademicProgramUiState.NotLoggedIn
                                    else mutableRefreshFailures.tryEmit(Unit)
                                    isRefreshing.value = false
                                }
                                is LocalAcademicLoad.Failure -> if (!hasData) {
                                    uiState.value = AcademicProgramUiState.Error(result.error)
                                } else mutableRefreshFailures.tryEmit(Unit)
                            }
                        }
                    } finally {
                        val current = uiState.value as? AcademicProgramUiState.Success
                        if (current?.updating == true) uiState.value = current.copy(updating = false)
                        isRefreshing.value = false
                    }
                }
            }
        }
    }

    /** 刷新培养方案。 */
    fun refresh() {
        refreshRequests.update { it + 1 }
    }
}
