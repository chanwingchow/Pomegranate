package com.chow.pomegranate.ui.screen.transcript

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chow.pomegranate.repository.TranscriptRepository
import com.chow.pomegranate.service.academic.affairs.model.CourseTranscript
import com.chow.pomegranate.service.academic.affairs.model.LevelTranscript
import com.chow.pomegranate.session.SessionManager
import com.chow.pomegranate.session.isLoggedInWithWait
import com.chow.pomegranate.utils.runSuspendCatching
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.koin.core.annotation.KoinViewModel

/** 成绩页 UI 状态。 */
sealed interface TranscriptUiState {
    data object Loading : TranscriptUiState
    data object NotLoggedIn : TranscriptUiState
    data class Content(
        val course: Result<CourseTranscript>? = null,
        val level: Result<LevelTranscript>? = null,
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
) : ViewModel() {
    /** 当前 UI 状态。 */
    val uiState: StateFlow<TranscriptUiState>
        field = MutableStateFlow<TranscriptUiState>(TranscriptUiState.Loading)

    val isRefreshing: StateFlow<Boolean>
        field = MutableStateFlow(false)

    val filters: StateFlow<TranscriptFilters>
        field = MutableStateFlow(TranscriptFilters())
    private var filtersOwner: String? = null
    private var contentOwner: String? = null

    init {
        refresh()
    }

    /** 从教务系统刷新成绩。 */
    fun refresh() = load()

    internal fun retry(tab: TranscriptTab) = load(tab)

    private fun load(tab: TranscriptTab? = null) {
        if (isRefreshing.value) return
        isRefreshing.value = true
        viewModelScope.launch {
            if (uiState.value !is TranscriptUiState.Content || contentOwner != sessionManager.userId.value) {
                uiState.value = TranscriptUiState.Loading
            }
            try {
                if (!sessionManager.isLoggedInWithWait()) {
                    uiState.value = TranscriptUiState.NotLoggedIn
                    return@launch
                }
                val owner = sessionManager.userId.value
                val previous = (uiState.value as? TranscriptUiState.Content)
                    ?.takeIf { contentOwner == owner }
                val requestedTab = if (previous != null) tab else null
                val content = previous ?: TranscriptUiState.Content()
                if (contentOwner != owner) {
                    filters.value = TranscriptFilters()
                    filtersOwner = null
                }
                contentOwner = owner
                uiState.value = when (requestedTab) {
                    TranscriptTab.Course -> content.copy(course = null)
                    TranscriptTab.Level -> content.copy(level = null)
                    null -> content
                }

                coroutineScope {
                    if (requestedTab != TranscriptTab.Level) launch {
                        val result = runSuspendCatching { repository.getCourseTranscript() }
                        result.getOrNull()?.let { course ->
                            if (filtersOwner != course.userId) {
                                filters.value = filters.value.copy(semester = course.items.defaultTranscriptSemester())
                                filtersOwner = course.userId
                            }
                        }
                        uiState.update { (it as TranscriptUiState.Content).copy(course = result) }
                    }
                    if (requestedTab != TranscriptTab.Course) launch {
                        val result = runSuspendCatching { repository.getLevelTranscript() }
                        uiState.update { (it as TranscriptUiState.Content).copy(level = result) }
                    }
                }
            } finally {
                isRefreshing.value = false
            }
        }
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
}
