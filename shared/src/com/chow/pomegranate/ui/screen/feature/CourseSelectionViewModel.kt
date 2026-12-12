package com.chow.pomegranate.ui.screen.feature

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chow.pomegranate.repository.CourseSearchFilters
import com.chow.pomegranate.repository.CourseSelectionOverview
import com.chow.pomegranate.repository.CourseSelectionRepository
import com.chow.pomegranate.repository.NumberedPager
import com.chow.pomegranate.repository.TimetableRepository
import com.chow.pomegranate.service.academic.affairs.model.*
import com.chow.pomegranate.session.LocalAccount
import com.chow.pomegranate.session.SessionManager
import com.chow.pomegranate.session.SessionState
import com.chow.pomegranate.session.isLoggedInWithWait
import com.chow.pomegranate.utils.runSuspendCatching
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.koin.core.annotation.KoinViewModel

sealed interface CourseSelectionUiState {
    data object Loading : CourseSelectionUiState
    data object NotLoggedIn : CourseSelectionUiState
    data class Error(val throwable: Throwable) : CourseSelectionUiState
    data class Success(
        val overview: CourseSelectionOverview,
        val query: String = "",
        val category: CourseSelectCategory = CourseSelectCategory.General,
        val searchResults: List<SelectableCourse> = emptyList(),
        val hasMore: Boolean = false,
        val filtersByCategory: Map<CourseSelectCategory, CourseSearchFilters> = emptyMap(),
        val isSearching: Boolean = false,
        val isOperating: Boolean = false,
        val appendError: Boolean = false,
        val notice: CourseSelectionNotice? = null,
        val logs: List<CourseDropLog>? = null,
        val loadingLogs: Boolean = false,
        val logError: Throwable? = null,
        val timetable: SelectedCourseTimetable? = null,
        val loadingTimetable: Boolean = false,
        val timetableError: Throwable? = null,
    ) : CourseSelectionUiState {
        val filters: CourseSearchFilters get() = filtersFor(category)

        fun filtersFor(target: CourseSelectCategory): CourseSearchFilters =
            filtersByCategory[target] ?: CourseSearchFilters()

        /** 与分页结果分开保存，刷新列表时保留同一轮次的筛选。 */
        fun withFilters(
            target: CourseSelectCategory,
            selection: CourseSearchFilters? = null,
            preferenceMode: Boolean = false,
        ): Success {
            val filters = (selection ?: filtersFor(target)).forCategory(target)
            val effective = if (preferenceMode) filters.copy(filterFull = false) else filters
            val updated = when {
                effective == CourseSearchFilters() -> filtersByCategory - target
                effective == filtersByCategory[target] -> filtersByCategory
                else -> filtersByCategory + (target to effective)
            }
            return copy(category = target, filtersByCategory = updated)
        }
    }
}

enum class CourseSelectionNotice { SearchFailed }

@KoinViewModel
class CourseSelectionViewModel(
    private val repository: CourseSelectionRepository,
    private val session: SessionManager,
    private val timetables: TimetableRepository,
    val workspace: com.chow.pomegranate.repository.CourseSelectionWorkspace
) : ViewModel() {
    val uiState: StateFlow<CourseSelectionUiState>
        field = MutableStateFlow<CourseSelectionUiState>(CourseSelectionUiState.Loading)
    val isRefreshing: StateFlow<Boolean>
        field = MutableStateFlow(false)
    val operationNotice = repository.operationNotice
    fun consumeOperationNotice() = repository.consumeOperationNotice()
    private var request: Job? = null
    private var pendingRefresh = false
    private var logRequest: Job? = null
    private var timetableRequest: Job? = null
    private val pages = NumberedPager<CourseSearchResponse>(viewModelScope)
    private val categories = CourseCategoryPages()

    private suspend fun findCourses(
        current: CourseSelectionUiState.Success,
        append: Boolean = false,
    ): CourseMatches {
        val previous = if (append) categories[current] else null
        val first = previous?.let { it.lastPage + 1 } ?: 0
        val filters = current.filters
        val matches = loadCourseMatches(current.category, current.query, first) { number ->
            pages.load(number, number == 0, { key, batch -> batch.hasNextPage(key) }) { key ->
                repository.searchPage(current.query, current.category, key, filters = filters)
            }.also { workspace.refreshFavorites(it.items) }
        }
        currentCoroutineContext().ensureActive()
        return categories.store(current, matches, previous)
    }

    init {
        viewModelScope.launch {
            var initialized = false
            var owner: LocalAccount? = null
            combine(session.localAccount, session.state, ::Pair).distinctUntilChanged().collect { (account, status) ->
                if (initialized && owner == account) {
                    if (status == SessionState.Active && uiState.value == CourseSelectionUiState.NotLoggedIn) {
                        refresh(manual = false)
                    }
                    return@collect
                }
                owner = account
                initialized = true
                pendingRefresh = false
                request?.cancelAndJoin()
                logRequest?.cancelAndJoin()
                timetableRequest?.cancelAndJoin()
                workspace.invalidate()
                repository.consumeOperationNotice()
                isRefreshing.value = false
                uiState.value = CourseSelectionUiState.Loading
                refresh(manual = false)
            }
        }
    }

    fun refresh() = refresh(manual = true)

    private fun refresh(manual: Boolean) {
        if (isRefreshing.value) {
            pendingRefresh = true
            return
        }
        isRefreshing.value = true
        val previous = uiState.value as? CourseSelectionUiState.Success
        request?.cancel()
        pages.reset()
        categories.clear()
        logRequest?.cancel()
        timetableRequest?.cancel()
        request = viewModelScope.launch {
            uiState.value = previous?.copy(isSearching = false, loadingLogs = false)
                ?: CourseSelectionUiState.Loading
            try {
                if (!session.isLoggedInWithWait(manual)) {
                    uiState.value = CourseSelectionUiState.NotLoggedIn; return@launch
                }
                val overview = repository.getOverview()
                workspace.activate(overview)
                val current = previous?.takeIf { it.overview.entrance.id == overview.entrance.id }?.copy(
                    overview = overview,
                    logs = null,
                    logError = null,
                    loadingLogs = false,
                    timetable = null,
                    timetableError = null,
                    loadingTimetable = false,
                    appendError = false
                ) ?: CourseSelectionUiState.Success(overview)
                val effective = current.withFilters(current.category, preferenceMode = workspace.state.value.preferenceMode)
                uiState.value = effective.copy(isSearching = true)
                val account = session.localAccount.first()
                if (previous?.loadingTimetable == true ||
                    account != null && timetables.isAutoGenerationEnabled(account)
                ) loadTimetable()
                val results = findCourses(effective)
                val latest = uiState.value as? CourseSelectionUiState.Success ?: return@launch
                uiState.value = latest.copy(
                    searchResults = results.items,
                    hasMore = results.hasMore,
                    isSearching = false
                )
                if (previous?.logs != null || previous?.loadingLogs == true) loadLogs()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                uiState.value = CourseSelectionUiState.Error(error)
            } finally {
                isRefreshing.value = false
                if (pendingRefresh) {
                    pendingRefresh = false
                    currentCoroutineContext().ensureActive()
                    refresh()
                }
            }
        }
    }

    /** 滑动经过的相邻页只读缓存，不发起搜索或中断当前页。 */
    internal fun categoryPage(
        current: CourseSelectionUiState.Success, category: CourseSelectCategory,
    ): CourseSelectionUiState.Success? {
        if (category == current.category) return current
        val target = current.withFilters(category, preferenceMode = workspace.state.value.preferenceMode)
        val saved = categories[target] ?: return null
        return target.copy(searchResults = saved.items, hasMore = saved.hasMore, isSearching = false, appendError = false)
    }

    fun search(
        query: String,
        category: CourseSelectCategory? = null,
        filters: CourseSearchFilters? = null,
        append: Boolean = false
    ) {
        val previous = uiState.value as? CourseSelectionUiState.Success ?: return
        if (append && (!previous.hasMore || previous.isSearching || previous.query != query || isRefreshing.value)) return
        request?.cancel()
        val current = previous.withFilters(
            category ?: previous.category, filters, workspace.state.value.preferenceMode,
        ).copy(
            query = query,
            searchResults = if (append) previous.searchResults else emptyList(),
            hasMore = append && previous.hasMore,
            isSearching = true,
            notice = null,
            appendError = false
        )
        if (!append) {
            // 相同页码也可能属于不同分类，切换后不能复用旧 PagingSource 的请求闭包。
            pages.reset()
            if (previous.category != current.category) categories[current]?.let { saved ->
                uiState.value = current.copy(
                    searchResults = saved.items, hasMore = saved.hasMore, isSearching = false,
                )
                return
            }
        }
        uiState.value = current
        request = viewModelScope.launch {
            try {
                val result = findCourses(current, append)
                // 日志请求可能同时完成，保留它更新的状态。
                val latest = uiState.value as? CourseSelectionUiState.Success ?: current
                uiState.value = latest.copy(
                    searchResults = result.items,
                    hasMore = result.hasMore,
                    isSearching = false
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                val latest = uiState.value as? CourseSelectionUiState.Success ?: current
                uiState.value = latest.copy(
                    isSearching = false,
                    notice = CourseSelectionNotice.SearchFailed,
                    appendError = true
                )
            }
        }
    }

    fun loadLogs() {
        val current = uiState.value as? CourseSelectionUiState.Success ?: return
        if (current.loadingLogs || current.logs != null) return
        uiState.value = current.copy(loadingLogs = true, logError = null)
        logRequest = viewModelScope.launch {
            try {
                val logs = repository.getDropLogs()
                val latest = uiState.value as? CourseSelectionUiState.Success ?: return@launch
                uiState.value = latest.copy(logs = logs, loadingLogs = false)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                val latest = uiState.value as? CourseSelectionUiState.Success ?: return@launch
                uiState.value = latest.copy(loadingLogs = false, logError = error)
            }
        }
    }

    fun consumeNotice() {
        (uiState.value as? CourseSelectionUiState.Success)?.let {
            uiState.value = it.copy(notice = null)
        }
    }

    fun loadTimetable() {
        val current = uiState.value as? CourseSelectionUiState.Success ?: return
        if (current.loadingTimetable || current.timetable != null) return
        uiState.value = current.copy(loadingTimetable = true, timetableError = null)
        timetableRequest = viewModelScope.launch {
            try {
                val account = session.localAccount.first() ?: return@launch
                val overview = current.overview
                val timetable = repository.getTimetable(account, overview.entrance)
                currentCoroutineContext().ensureActive()
                if (session.localAccount.first() != account) return@launch
                val latest = uiState.value as? CourseSelectionUiState.Success ?: return@launch
                if (latest.overview !== overview) return@launch
                uiState.value = latest.copy(timetable = timetable, loadingTimetable = false)
                // 本地生成失败不阻断选退课和原始网格的查看。
                runSuspendCatching { timetables.saveSelection(account, overview, timetable) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                val latest = uiState.value as? CourseSelectionUiState.Success ?: return@launch
                uiState.value = latest.copy(timetableError = error, loadingTimetable = false)
            }
        }
    }
}

@KoinViewModel
class CourseOperationViewModel(private val repository: CourseSelectionRepository) : ViewModel() {
    fun operate(route: CourseOperationRoute, onResult: (Result<CourseOperateResult>) -> Unit) {
        viewModelScope.launch {
            val result = try {
                Result.success(
                    when (route.operation) {
                        CourseOperation.Select -> repository.select(
                            route.courseId,
                            CourseSelectCategory.valueOf(route.category)
                        )

                        CourseOperation.Drop -> repository.drop(route.courseId)
                    }
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Result.failure(error)
            }
            if (result.getOrNull()?.isSuccess == true) repository.notifyOperation(route.operation == CourseOperation.Drop)
            onResult(result)
        }
    }
}

internal data class CourseMatches(val items: List<SelectableCourse>, val lastPage: Int, val hasMore: Boolean)

/** 每个分类只保留最后一次成功查询，页码以服务端为准（本地搜索可能跳过多页）。 */
internal class CourseCategoryPages {
    private data class Saved(val query: String, val filters: CourseSearchFilters, val matches: CourseMatches)
    private val saved = mutableMapOf<CourseSelectCategory, Saved>()

    operator fun get(state: CourseSelectionUiState.Success): CourseMatches? =
        saved[state.category]?.takeIf {
            it.query == state.query && it.filters == state.filters
        }?.matches

    fun store(
        state: CourseSelectionUiState.Success, result: CourseMatches, previous: CourseMatches? = null,
    ): CourseMatches {
        val merged = if (previous == null) result else result.copy(
            items = (previous.items + result.items).distinctBy { it.id },
        )
        saved[state.category] = Saved(state.query, state.filters, merged)
        return merged
    }

    fun clear() = saved.clear()
}

private fun CourseSearchResponse.hasNextPage(page: Int) = items.isNotEmpty() && (page + 1) * 20 < filteredCount

/** 基础课和选修课不接受服务端关键词。先在本地找出匹配项，不能用某一页无结果判断全局为空。 */
internal suspend fun loadCourseMatches(
    category: CourseSelectCategory,
    query: String,
    first: Int,
    fetch: suspend (Int) -> CourseSearchResponse,
): CourseMatches {
    val keyword = query.trim()
    val local = keyword.isNotEmpty() && (category == CourseSelectCategory.Basic || category == CourseSelectCategory.Optional)
    var number = first
    while (true) {
        val result = fetch(number)
        val items = if (!local) result.items else result.items.filter {
            it.name.contains(keyword, true) || it.teacher.contains(keyword, true) || it.courseId.contains(keyword, true)
        }
        val more = result.hasNextPage(number)
        if (items.isNotEmpty() || !more) return CourseMatches(items.distinctBy { it.id }, number, more)
        number++
    }
}
