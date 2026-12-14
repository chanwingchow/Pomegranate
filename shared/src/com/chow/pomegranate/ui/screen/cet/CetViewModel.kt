package com.chow.pomegranate.ui.screen.cet

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chow.pomegranate.repository.CetExamRepository
import com.chow.pomegranate.service.cet.model.CetExam
import com.chow.pomegranate.utils.runSuspendCatching
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import org.koin.core.annotation.KoinViewModel

/**
 * CET UI 状态。
 */
sealed interface CetUiState {
    /**
     * 加载中。
     */
    data object Loading : CetUiState

    /**
     * 加载成功。
     *
     * @param exam CET 考试
     */
    data class Success(
        val exam: CetExam,
        val pdfUiState: CetPdfUiState = CetPdfUiState.Idle,
        val cachedAtMillis: Long? = null,
        val updating: Boolean = false,
    ) : CetUiState

    /**
     * 加载失败。
     *
     * @property throwable 异常
     */
    data class Error(val throwable: Throwable) : CetUiState

    /**
     * CET PDF UI 状态。
     */
    sealed interface CetPdfUiState {
        /**
         * 空闲。
         */
        data object Idle : CetPdfUiState

        /**
         * 加载中。
         */
        data object Loading : CetPdfUiState

        /**
         * 加载成功。
         *
         * @param pdfBytes PDF 内容
         */
        data class Success(val pdfBytes: ByteArray) : CetPdfUiState {
            override fun equals(other: Any?): Boolean {
                if (this === other) return true
                if (other == null || this::class != other::class) return false

                other as Success

                return pdfBytes.contentEquals(other.pdfBytes)
            }

            override fun hashCode(): Int {
                return pdfBytes.contentHashCode()
            }
        }

        /**
         * 加载失败。
         *
         * @property throwable 异常
         */
        data class Error(val throwable: Throwable) : CetPdfUiState
    }
}

@KoinViewModel
class CetViewModel(
    private val cetExamRepository: CetExamRepository,
) : ViewModel() {
    /** UI 状态 */
    val uiState: StateFlow<CetUiState>
        field = MutableStateFlow<CetUiState>(CetUiState.Loading)

    val isRefreshing: StateFlow<Boolean>
        field = MutableStateFlow(false)
    private val mutableRefreshFailures = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val refreshFailures = mutableRefreshFailures.asSharedFlow()
    private var examRequest: Job? = null
    private var pdfRequest: Job? = null

    init {
        loadExam(manual = false)
    }

    /** 刷新考试安排。 */
    fun getCetExam() {
        if (isRefreshing.value) return
        loadExam(manual = true)
    }

    private fun loadExam(manual: Boolean) {
        examRequest?.cancel()
        if (manual) isRefreshing.value = true
        examRequest = viewModelScope.launch {
            try {
                if (uiState.value !is CetUiState.Success) {
                    uiState.value = CetUiState.Loading
                    cetExamRepository.readSavedExam()?.let { saved ->
                        uiState.value = CetUiState.Success(saved.exam, cachedAtMillis = saved.syncedAtMillis, updating = !manual)
                    }
                }
                runSuspendCatching { cetExamRepository.getCetExam() }.fold(
                    onSuccess = { exam ->
                        val previous = uiState.value as? CetUiState.Success
                        if (!manual && previous?.exam == exam) {
                            uiState.value = previous.copy(cachedAtMillis = null, updating = false)
                        } else {
                            pdfRequest?.cancel()
                            uiState.value = CetUiState.Success(exam)
                        }
                    },
                    onFailure = { error ->
                        val previous = uiState.value as? CetUiState.Success
                        uiState.value = previous?.copy(updating = false) ?: CetUiState.Error(error)
                        if (previous != null && manual) mutableRefreshFailures.tryEmit(Unit)
                    },
                )
            } finally {
                if (manual) isRefreshing.value = false
            }
        }
    }

    /**
     * 获取 CET 考试安排 PDF 内容。
     */
    fun getCetExamPdf() {
        val current = uiState.value as? CetUiState.Success ?: return
        if (current.pdfUiState is CetUiState.CetPdfUiState.Loading ||
            current.pdfUiState is CetUiState.CetPdfUiState.Success
        ) return

        uiState.value = current.copy(pdfUiState = CetUiState.CetPdfUiState.Loading)
        pdfRequest = viewModelScope.launch {
            val pdf = runSuspendCatching { cetExamRepository.getCetExamPdf(current.exam.pdfUrlString) }.fold(
                onSuccess = CetUiState.CetPdfUiState::Success,
                onFailure = CetUiState.CetPdfUiState::Error,
            )
            val latest = uiState.value as? CetUiState.Success ?: return@launch
            if (latest.exam == current.exam) uiState.value = latest.copy(pdfUiState = pdf)
        }
    }
}
