package com.chow.pomegranate.ui.screen.feature

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chow.pomegranate.repository.AcademicProgramRepository
import com.chow.pomegranate.repository.awaitSync
import com.chow.pomegranate.repository.canSync
import com.chow.pomegranate.service.academic.affairs.model.AcademicProgramOption
import com.chow.pomegranate.service.academic.affairs.model.AcademicProgramSearchOptions
import com.chow.pomegranate.service.academic.affairs.model.AcademicProgramSearchParams
import com.chow.pomegranate.session.LocalAccount
import com.chow.pomegranate.session.SessionExpiredException
import com.chow.pomegranate.session.SessionManager
import com.chow.pomegranate.session.SessionState
import com.chow.pomegranate.utils.runSuspendCatching
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import org.koin.core.annotation.KoinViewModel

internal sealed interface AcademicProgramSearchUiState {
    data object Loading : AcademicProgramSearchUiState
    data object NotLoggedIn : AcademicProgramSearchUiState
    data class Error(val cause: Throwable) : AcademicProgramSearchUiState

    data class Filters(
        val options: AcademicProgramSearchOptions,
        val grade: AcademicProgramOption? = null,
        val college: AcademicProgramOption? = null,
        val majors: List<AcademicProgramOption> = emptyList(),
        val major: AcademicProgramOption? = null,
        val loadingMajors: Boolean = false,
        val majorsError: Throwable? = null,
    ) : AcademicProgramSearchUiState

    data class Result(
        val filters: Filters,
        val program: AcademicProgramUiState,
        val refreshing: Boolean = false,
    ) : AcademicProgramSearchUiState
}

@KoinViewModel
internal class AcademicProgramSearchViewModel(
    private val repository: AcademicProgramRepository,
    private val session: SessionManager,
) : ViewModel() {
    val uiState: StateFlow<AcademicProgramSearchUiState>
        field = MutableStateFlow<AcademicProgramSearchUiState>(AcademicProgramSearchUiState.Loading)
    private val mutableRefreshFailures = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val refreshFailures = mutableRefreshFailures.asSharedFlow()

    private var account: LocalAccount? = null
    private var request: Job? = null
    private var opened = false

    init {
        viewModelScope.launch {
            combine(session.localAccount, session.state, ::Pair).collect { (owner, status) ->
                val accountChanged = owner != account
                account = owner
                if (!opened) return@collect
                if (owner == null) {
                    request?.cancel()
                    uiState.value = AcademicProgramSearchUiState.NotLoggedIn
                } else if (accountChanged || status == SessionState.Active &&
                    uiState.value == AcademicProgramSearchUiState.NotLoggedIn
                ) {
                    loadOptions(previous = null, manual = false)
                }
            }
        }
    }

    fun open() {
        if (opened) return
        opened = true
        if (account == null) uiState.value = AcademicProgramSearchUiState.NotLoggedIn
        else loadOptions(previous = null, manual = false)
    }

    fun loadOptions() = loadOptions(previous = null)

    private fun loadOptions(previous: AcademicProgramSearchUiState.Filters?, manual: Boolean = true) {
        uiState.value = AcademicProgramSearchUiState.Loading
        load(repository::getSearchOptions, { options ->
            uiState.value = AcademicProgramSearchUiState.Filters(
                options = options,
                grade = options.grades.firstOrNull { it.value == previous?.grade?.value },
                college = options.colleges.firstOrNull { it.value == previous?.college?.value },
            )
        }, manual = manual) { uiState.value = AcademicProgramSearchUiState.Error(it) }
    }

    fun selectGrade(grade: AcademicProgramOption) {
        val filters = currentFilters() ?: return
        if (grade != filters.grade) loadMajors(filters.copy(grade = grade))
    }

    fun selectCollege(college: AcademicProgramOption) {
        val filters = currentFilters() ?: return
        if (college != filters.college) loadMajors(filters.copy(college = college))
    }

    fun selectMajor(major: AcademicProgramOption) {
        val filters = currentFilters() ?: return
        if (major != filters.major && major in filters.majors) {
            request?.cancel()
            uiState.value = filters.copy(major = major)
        }
    }

    fun retryMajors() {
        currentFilters()?.let { loadMajors(it, selectedMajor = it.major) }
    }

    private fun loadMajors(filters: AcademicProgramSearchUiState.Filters, selectedMajor: AcademicProgramOption? = null) {
        request?.cancel()
        val updated = filters.copy(major = null, majors = emptyList(), majorsError = null, loadingMajors = false)
        uiState.value = updated
        val grade = updated.grade ?: return
        val college = updated.college ?: return
        uiState.value = updated.copy(loadingMajors = true)
        load({ repository.getMajors(grade.value, college.value) }, { majors ->
            uiState.value = updated.copy(majors = majors, major = majors.firstOrNull { it.value == selectedMajor?.value })
        }) { uiState.value = updated.copy(majorsError = it) }
    }

    private fun currentFilters() = when (val current = uiState.value) {
        is AcademicProgramSearchUiState.Filters -> current
        is AcademicProgramSearchUiState.Result -> current.filters
        else -> null
    }

    fun refresh() {
        when (val state = uiState.value) {
            is AcademicProgramSearchUiState.Result -> search()
            is AcademicProgramSearchUiState.Filters -> {
                if (state.grade != null && state.college != null) retryMajors()
                else loadOptions(state)
            }

            is AcademicProgramSearchUiState.Error -> loadOptions()
            else -> Unit
        }
    }

    fun search() {
        val filters = currentFilters() ?: return
        val grade = filters.grade ?: return
        val college = filters.college ?: return
        val major = filters.major ?: return
        val params = AcademicProgramSearchParams(grade.value, college.value, major.value)
        val previous = (uiState.value as? AcademicProgramSearchUiState.Result)?.program as? AcademicProgramUiState.Success
        uiState.value = AcademicProgramSearchUiState.Result(
            filters, previous ?: AcademicProgramUiState.Loading, refreshing = previous != null,
        )
        load({ repository.search(params).html }, { html ->
            uiState.value = AcademicProgramSearchUiState.Result(filters, AcademicProgramUiState.Success(html))
        }, onError = {
            uiState.value = AcademicProgramSearchUiState.Result(filters, previous ?: AcademicProgramUiState.Error(it))
            if (previous != null) mutableRefreshFailures.tryEmit(Unit)
        }, keepResultOnSessionExpiry = previous != null)
    }

    private fun <T> load(
        fetch: suspend () -> T,
        onSuccess: (T) -> Unit,
        keepResultOnSessionExpiry: Boolean = false,
        manual: Boolean = true,
        onError: (Throwable) -> Unit,
    ) {
        val owner = account ?: return
        request?.cancel()
        request = viewModelScope.launch {
            runSuspendCatching {
                if (!session.awaitSync(owner, manual = manual)) throw SessionExpiredException()
                val data = fetch()
                if (!session.canSync(owner)) throw SessionExpiredException()
                ensureActive()
                data
            }.fold(onSuccess) { cause ->
                if (cause is SessionExpiredException && !keepResultOnSessionExpiry) {
                    uiState.value = AcademicProgramSearchUiState.NotLoggedIn
                } else {
                    onError(cause)
                }
            }
        }
    }
}
