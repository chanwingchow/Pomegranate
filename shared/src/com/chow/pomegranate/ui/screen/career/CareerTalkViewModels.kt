package com.chow.pomegranate.ui.screen.career

import com.chow.pomegranate.repository.NumberedPager
import com.chow.pomegranate.service.career.CareerTalkPage
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chow.pomegranate.service.career.CareerTalk
import com.chow.pomegranate.service.career.CareerTalkCampus
import com.chow.pomegranate.service.career.CareerTalkDetail
import com.chow.pomegranate.service.career.CareerTalkStatus
import com.chow.pomegranate.service.career.CareerTalks
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.koin.core.annotation.KoinViewModel

internal data class CareerTalkUiState(
    val query: String = "",
    val campus: CareerTalkCampus = CareerTalkCampus.OnCampus,
    val status: CareerTalkStatus = CareerTalkStatus.All,
    val talks: List<CareerTalk> = emptyList(),
    val nextPage: Int? = null,
    val loadingPage: Int? = 1,
    val failedPage: Int? = null,
) {
    val isLoading: Boolean get() = loadingPage != null
}

@KoinViewModel
internal class CareerTalkViewModel(private val careerTalks: CareerTalks) : ViewModel() {
    val uiState: StateFlow<CareerTalkUiState>
        field = MutableStateFlow(CareerTalkUiState())

    private val pages = NumberedPager<CareerTalkPage>(viewModelScope)
    private var request: Job? = null

    init {
        refresh()
    }

    fun refresh() = loadPage(1, uiState.value)

    fun updateQuery(query: String) {
        if (query == uiState.value.query) return
        changeFilters(uiState.value.copy(query = query), debounce = query.isNotBlank())
    }

    fun selectCampus(campus: CareerTalkCampus) {
        if (campus != uiState.value.campus) changeFilters(uiState.value.copy(campus = campus))
    }

    fun selectStatus(status: CareerTalkStatus) {
        if (status != uiState.value.status) changeFilters(uiState.value.copy(status = status))
    }

    fun loadMore() {
        val state = uiState.value
        val page = state.nextPage ?: return
        if (!state.isLoading && state.failedPage == null) loadPage(page, state)
    }

    fun retry() {
        val state = uiState.value
        state.failedPage?.let { loadPage(it, state) }
    }

    private fun changeFilters(state: CareerTalkUiState, debounce: Boolean = false) {
        loadPage(1, state.copy(talks = emptyList(), nextPage = null), debounce)
    }

    private fun loadPage(page: Int, state: CareerTalkUiState, debounce: Boolean = false) {
        request?.cancel()
        uiState.value = state.copy(loadingPage = page, failedPage = null)
        request = viewModelScope.launch {
            try {
                if (debounce) delay(350)
                val result = pages.load(page, page == 1, { _, batch -> batch.hasNextPage }) {
                    careerTalks.getPage(state.campus, state.status, state.query.trim(), it)
                }
                ensureActive()
                val talks = if (page == 1) result.talks else state.talks + result.talks
                uiState.value = state.copy(
                    talks = talks.distinctBy(CareerTalk::id),
                    nextPage = (page + 1).takeIf { result.hasNextPage },
                    loadingPage = null,
                    failedPage = null,
                )
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                ensureActive()
                uiState.value = state.copy(loadingPage = null, failedPage = page)
            }
        }
    }
}

internal sealed interface CareerTalkDetailUiState {
    data object Loading : CareerTalkDetailUiState
    data class Success(val detail: CareerTalkDetail) : CareerTalkDetailUiState
    data object Error : CareerTalkDetailUiState
}

@KoinViewModel
internal class CareerTalkDetailViewModel(private val careerTalks: CareerTalks) : ViewModel() {
    val uiState: StateFlow<CareerTalkDetailUiState>
        field = MutableStateFlow<CareerTalkDetailUiState>(CareerTalkDetailUiState.Loading)

    private var loadedId: Long? = null
    private var request: Job? = null

    fun load(id: Long) {
        if (loadedId == id && (request?.isActive == true || uiState.value is CareerTalkDetailUiState.Success)) return
        request?.cancel()
        loadedId = id
        uiState.value = CareerTalkDetailUiState.Loading
        request = viewModelScope.launch {
            uiState.value = try {
                val detail = careerTalks.getDetail(id)
                ensureActive()
                CareerTalkDetailUiState.Success(detail)
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                ensureActive()
                CareerTalkDetailUiState.Error
            }
        }
    }
}
