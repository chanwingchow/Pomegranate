package com.chow.pomegranate.ui.screen.library

import com.chow.pomegranate.repository.NumberedPager
import com.chow.pomegranate.service.library.LibrarySearchPage
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chow.pomegranate.service.library.LibraryBook
import com.chow.pomegranate.service.library.LibraryBookDetails
import com.chow.pomegranate.service.library.LibraryCatalog
import com.chow.pomegranate.service.library.LibraryHolding
import com.chow.pomegranate.service.library.LibrarySearchField
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.koin.core.annotation.KoinViewModel

internal data class LibraryQuery(val text: String, val field: LibrarySearchField)

internal data class LibrarySearchState(
    val draft: String = "",
    val field: LibrarySearchField = LibrarySearchField.Keyword,
    val query: LibraryQuery? = null,
    val books: List<LibraryBook> = emptyList(),
    val nextPage: Int = 1,
    val hasMore: Boolean = false,
    val loading: Boolean = false,
    val error: Throwable? = null,
)

@KoinViewModel
internal class LibrarySearchViewModel(private val catalog: LibraryCatalog) : ViewModel() {
    private val state = MutableStateFlow(LibrarySearchState())
    val uiState: StateFlow<LibrarySearchState> = state.asStateFlow()
    private val pages = NumberedPager<LibrarySearchPage>(viewModelScope)
    private var searchJob: Job? = null

    fun edit(text: String) {
        if (text.isBlank()) {
            searchJob?.cancel()
            state.value = LibrarySearchState(draft = text, field = state.value.field)
        } else {
            state.update { it.copy(draft = text) }
        }
    }

    fun selectField(field: LibrarySearchField) {
        if (field == state.value.field) return
        state.update { it.copy(field = field) }
        if (state.value.query != null) search()
    }

    fun search() {
        val current = state.value
        val query = LibraryQuery(current.draft.trim(), current.field)
        if (query.text.isEmpty()) return
        searchJob?.cancel()
        state.value = LibrarySearchState(draft = current.draft, field = current.field, query = query)
        loadPage(query, 1)
    }

    fun loadMore() {
        val current = state.value
        val query = current.query ?: return
        if (!current.loading && current.hasMore && current.error == null) loadPage(query, current.nextPage)
    }

    fun retry() {
        val current = state.value
        val query = current.query ?: return
        if (!current.loading && current.error != null) loadPage(query, current.nextPage)
    }

    private fun loadPage(query: LibraryQuery, page: Int) {
        state.update { it.copy(loading = true, error = null) }
        searchJob = viewModelScope.launch {
            val result = libraryResult {
                pages.load(page, page == 1, { _, batch -> batch.hasMore }) {
                    catalog.search(query.text, query.field, it)
                }
            }
            ensureActive()
            state.update { current ->
                result.fold(
                    onSuccess = { response ->
                        current.copy(
                            books = (current.books + response.books).distinctBy(LibraryBook::id),
                            nextPage = page + 1,
                            hasMore = response.hasMore,
                            loading = false,
                        )
                    },
                    onFailure = { current.copy(loading = false, error = it) },
                )
            }
        }
    }
}

internal data class LibraryDetailState(
    val details: Result<LibraryBookDetails>? = null,
    val holdings: Result<List<LibraryHolding>>? = null,
)

@KoinViewModel
internal class LibraryDetailViewModel(private val catalog: LibraryCatalog) : ViewModel() {
    private val state = MutableStateFlow(LibraryDetailState())
    val uiState: StateFlow<LibraryDetailState> = state.asStateFlow()
    private var bookId: String? = null
    private var detailsJob: Job? = null
    private var holdingsJob: Job? = null

    fun load(id: String) {
        if (bookId == id) return
        bookId = id
        state.value = LibraryDetailState()
        loadDetails(id)
        loadHoldings(id)
    }

    fun retryDetails() {
        val id = bookId ?: return
        if (state.value.details?.isFailure == true) loadDetails(id)
    }

    fun retryHoldings() {
        val id = bookId ?: return
        if (state.value.holdings?.isFailure == true) loadHoldings(id)
    }

    private fun loadDetails(id: String) {
        detailsJob?.cancel()
        state.update { it.copy(details = null) }
        detailsJob = viewModelScope.launch {
            val result = libraryResult { catalog.details(id) }
            ensureActive()
            state.update { it.copy(details = result) }
        }
    }

    private fun loadHoldings(id: String) {
        holdingsJob?.cancel()
        state.update { it.copy(holdings = null) }
        holdingsJob = viewModelScope.launch {
            val result = libraryResult { catalog.holdings(id) }
            ensureActive()
            state.update { it.copy(holdings = result) }
        }
    }
}

private inline fun <T> libraryResult(action: () -> T): Result<T> = try {
    Result.success(action())
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (error: Exception) {
    Result.failure(error)
}
