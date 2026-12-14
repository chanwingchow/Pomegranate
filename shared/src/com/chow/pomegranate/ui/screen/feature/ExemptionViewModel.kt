package com.chow.pomegranate.ui.screen.feature

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chow.pomegranate.repository.AcademicSnapshotRepository
import com.chow.pomegranate.repository.LocalAcademicLoad
import com.chow.pomegranate.repository.SyncPolicy
import com.chow.pomegranate.repository.loadLocalFirst
import com.chow.pomegranate.repository.syncPolicy
import com.chow.pomegranate.service.academic.affairs.api.AcademicAffairs
import com.chow.pomegranate.service.academic.affairs.model.Exemption
import com.chow.pomegranate.service.foundation.Semester
import com.chow.pomegranate.session.LocalAccount
import com.chow.pomegranate.session.SessionManager
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import org.koin.core.annotation.KoinViewModel

internal data class ExemptionUiState(
    val result: LocalAcademicLoad<Exemption>? = null,
    val refreshing: Boolean = false,
    val updating: Boolean = false,
    val deleted: Boolean = false,
)

@KoinViewModel
class ExemptionViewModel(
    private val academic: AcademicAffairs,
    private val session: SessionManager,
    private val snapshots: AcademicSnapshotRepository,
) : ViewModel() {
    private val semester = MutableStateFlow<Semester?>(null)
    private val requests = MutableSharedFlow<Boolean>(extraBufferCapacity = 1)
    private val failures = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private val state = MutableStateFlow(ExemptionUiState())
    internal val uiState = state.asStateFlow()
    val refreshFailures = failures.asSharedFlow()

    init {
        viewModelScope.launch {
            session.localAccount.distinctUntilChanged().collectLatest { account ->
                if (account == null) {
                    state.value = ExemptionUiState(LocalAcademicLoad.NotLoggedIn)
                    return@collectLatest
                }
                semester.filterNotNull().collectLatest { term ->
                    state.value = ExemptionUiState()
                    observeTerm(account, term)
                }
            }
        }
    }

    fun selectSemester(term: Semester) {
        semester.value = term
    }

    fun refresh() {
        requests.tryEmit(true)
    }

    private suspend fun observeTerm(account: LocalAccount, term: Semester) = coroutineScope {
        var loading: Job? = null
        launch {
            var saved = false
            snapshots.observeSemesters(account, ExemptionPrefix).collect { terms ->
                if (saved && term !in terms) {
                    loading?.cancel()
                    state.value = ExemptionUiState(deleted = true)
                }
                saved = term in terms
            }
        }
        requests.onStart { emit(false) }.collect { manual ->
            loading?.cancel()
            loading = launch { load(account, term, manual) }
        }
    }

    private suspend fun load(account: LocalAccount, term: Semester, manual: Boolean) {
        state.value = state.value.copy(refreshing = manual, deleted = false)
        snapshots.loadLocalFirst(
            session, account, exemptionKey(term), Exemption.serializer(),
            manual = manual, policy = term.syncPolicy(SyncPolicy.OnEntry),
        ) {
            state.value = state.value.copy(updating = !manual)
            academic.enrollment.getExemption(term)
        }.collect { next ->
            val previous = state.value.result
            if (previous is LocalAcademicLoad.Data && next !is LocalAcademicLoad.Data) {
                failures.tryEmit(Unit)
                state.value = ExemptionUiState(previous)
            } else {
                val cached = next is LocalAcademicLoad.Data && next.cachedAtMillis != null
                state.value = ExemptionUiState(next, refreshing = manual && cached)
            }
        }
    }
}
