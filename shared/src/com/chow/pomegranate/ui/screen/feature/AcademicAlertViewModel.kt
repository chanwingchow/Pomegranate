package com.chow.pomegranate.ui.screen.feature

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chow.pomegranate.Res
import com.chow.pomegranate.academic_alert_invalid_page
import com.chow.pomegranate.i18n.checkAcademicState
import com.chow.pomegranate.repository.AcademicSnapshotRepository
import com.chow.pomegranate.repository.NumberedPager
import com.chow.pomegranate.repository.awaitSync
import com.chow.pomegranate.repository.canSync
import com.chow.pomegranate.service.academic.affairs.api.AcademicAffairs
import com.chow.pomegranate.service.academic.affairs.model.AcademicAlert
import com.chow.pomegranate.service.academic.affairs.model.AcademicAlertLevel
import com.chow.pomegranate.service.foundation.Semester
import com.chow.pomegranate.session.LocalAccount
import com.chow.pomegranate.session.SessionExpiredException
import com.chow.pomegranate.session.SessionManager
import com.chow.pomegranate.session.SessionState
import com.chow.pomegranate.utils.runSuspendCatching
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.koin.core.annotation.KoinViewModel

internal enum class AcademicAlertLoad { Initial, Refresh, NextPage }

internal data class AcademicAlertLoadError(val load: AcademicAlertLoad, val cause: Throwable)

internal data class AcademicAlertFilter(
    val level: AcademicAlertLevel? = null,
    val semester: Semester? = null
) {
    val isActive: Boolean get() = level != null || semester != null
}

internal data class AcademicAlertUiState(
    val page: AcademicAlert? = null,
    val cachedAtMillis: Long? = null,
    val loading: AcademicAlertLoad? = AcademicAlertLoad.Initial,
    val error: AcademicAlertLoadError? = null,
    val notLoggedIn: Boolean = false,
    val successfulRefreshes: Int = 0,
    val filter: AcademicAlertFilter = AcademicAlertFilter(),
) {
    val filteredItems
        get() = page?.items.orEmpty().filter { item ->
            (filter.level == null || item.level == filter.level) && (filter.semester == null || item.semester == filter.semester)
        }
    val hasMorePages: Boolean get() = page?.let { it.pageIndex < it.pageCount } == true
    val canLoadMore: Boolean
        get() = loading == null && cachedAtMillis == null && hasMorePages && error?.load != AcademicAlertLoad.NextPage
}

@KoinViewModel
internal class AcademicAlertViewModel(
    private val academic: AcademicAffairs,
    private val session: SessionManager,
    private val snapshots: AcademicSnapshotRepository,
) : ViewModel() {
    val uiState: StateFlow<AcademicAlertUiState>
        field = MutableStateFlow(AcademicAlertUiState())

    private val pages = NumberedPager<AcademicAlert>(viewModelScope)
    private var request: Job? = null
    private var account: LocalAccount? = null

    init {
        viewModelScope.launch {
            session.localAccount.distinctUntilChanged().collectLatest { owner ->
                request?.cancel()
                pages.reset()
                account = owner
                uiState.value = AcademicAlertUiState(successfulRefreshes = uiState.value.successfulRefreshes)
                if (owner == null) {
                    uiState.value = AcademicAlertUiState(loading = null, notLoggedIn = true)
                    return@collectLatest
                }
                snapshots.readSnapshot(owner, "academic_alert", AcademicAlert.serializer())?.let {
                    uiState.value = uiState.value.copy(page = it.value, cachedAtMillis = it.syncedAtMillis)
                }
                loadPage(1, AcademicAlertLoad.Initial)
            }
        }
        viewModelScope.launch {
            session.state.collect { status ->
                val current = uiState.value
                if (status == SessionState.Active && (current.notLoggedIn || current.error?.cause is SessionExpiredException)) {
                    refresh()
                }
            }
        }
        viewModelScope.launch {
            // The server only accepts a page number. Keep searching until a page matches or the server runs out.
            uiState.map { state ->
                state.page?.pageIndex?.takeIf { state.filter.isActive && state.canLoadMore && state.filteredItems.isEmpty() }
            }.distinctUntilChanged().collect { if (it != null) loadMore() }
        }
    }

    fun setFilter(filter: AcademicAlertFilter) {
        val current = uiState.value
        if (current.filter != filter) uiState.value = current.copy(filter = filter)
    }

    fun refresh() {
        val current = uiState.value
        if (current.loading == AcademicAlertLoad.Initial || current.loading == AcademicAlertLoad.Refresh) return
        loadPage(
            1,
            if (current.page == null) AcademicAlertLoad.Initial else AcademicAlertLoad.Refresh,
            manual = true,
        )
    }

    fun loadMore() {
        val current = uiState.value
        if (!current.canLoadMore) return
        loadPage(requireNotNull(current.page).pageIndex + 1, AcademicAlertLoad.NextPage)
    }

    fun retryLoadMore() {
        val current = uiState.value
        if (current.loading != null || current.error?.load != AcademicAlertLoad.NextPage) return
        loadPage(requireNotNull(current.page).pageIndex + 1, AcademicAlertLoad.NextPage)
    }

    private fun loadPage(pageIndex: Int, load: AcademicAlertLoad, manual: Boolean = false) {
        val owner = account ?: return
        request?.cancel()
        val previous = uiState.value
        uiState.value = previous.copy(loading = load, error = null, notLoggedIn = false)
        request = viewModelScope.launch {
            val result = runSuspendCatching {
                pages.load(pageIndex, load != AcademicAlertLoad.NextPage, { key, batch -> key < batch.pageCount }) { key ->
                    if (!session.awaitSync(owner, manual = manual)) throw SessionExpiredException()
                    academic.academic.getAcademicAlert(key).also { page ->
                        check(owner.isDemo || page.userId == owner.userId)
                        checkAcademicState(
                            page.pageIndex == key && page.pageCount >= key,
                            Res.string.academic_alert_invalid_page,
                        )
                    }
                }
            }.mapCatching { page ->
                if (!session.canSync(owner)) throw SessionExpiredException()
                val combined = if (load == AcademicAlertLoad.NextPage) {
                    page.copy(items = requireNotNull(previous.page).items + page.items)
                } else page
                snapshots.save(owner, "academic_alert", AcademicAlert.serializer(), combined)
                combined
            }
            currentCoroutineContext().ensureActive()
            if (account != owner) return@launch
            val current = uiState.value
            uiState.value = result.fold(
                onSuccess = { page ->
                    current.copy(
                        page = page,
                        cachedAtMillis = null,
                        loading = null,
                        error = null,
                        notLoggedIn = false,
                        successfulRefreshes = previous.successfulRefreshes + if (load == AcademicAlertLoad.Refresh) 1 else 0,
                    )
                },
                onFailure = { cause ->
                    if (current.page != null && load == AcademicAlertLoad.Initial) {
                        current.copy(loading = null, error = AcademicAlertLoadError(AcademicAlertLoad.Refresh, cause))
                    } else if (cause is SessionExpiredException && current.page == null) {
                        AcademicAlertUiState(
                            loading = null,
                            notLoggedIn = true,
                            successfulRefreshes = previous.successfulRefreshes
                        )
                    } else current.copy(loading = null, error = AcademicAlertLoadError(load, cause))
                },
            )
        }
    }
}
