package com.chow.pomegranate.ui.screen.main.timetable

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chow.pomegranate.data.local.PreferenceKeys
import com.chow.pomegranate.repository.AcademicWeekRepository
import com.chow.pomegranate.repository.AppPreferenceRepository
import com.chow.pomegranate.repository.TimetableCustomizationRepository
import com.chow.pomegranate.repository.TimetableCourseCustomization
import com.chow.pomegranate.repository.TimetableRepository
import com.chow.pomegranate.repository.currentLocalDate
import com.chow.pomegranate.repository.SyncPolicy
import com.chow.pomegranate.repository.syncPolicy
import com.chow.pomegranate.repository.ownerKey
import com.chow.pomegranate.repository.withAuditedCourses
import com.chow.pomegranate.repository.withSelectionCourses
import com.chow.pomegranate.service.academic.affairs.model.Timetable
import com.chow.pomegranate.service.foundation.Campus
import com.chow.pomegranate.service.foundation.Semester
import com.chow.pomegranate.session.LocalAccount
import com.chow.pomegranate.session.SessionManager
import com.chow.pomegranate.session.SessionState
import com.chow.pomegranate.session.isLoggedInWithWait
import com.chow.pomegranate.ui.component.CourseBadge
import com.chow.pomegranate.utils.runSuspendCatching
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import org.koin.core.annotation.KoinViewModel

/** 课表页 UI 状态。 */
sealed interface TimetableUiState {
    /** 加载中。 */
    data object Loading : TimetableUiState

    /** 尚未登录，不能请求课表。 */
    data object NotLoggedIn : TimetableUiState

    data object NotSaved : TimetableUiState

    /** 加载成功。 */
    data class Success(
        val timetable: Timetable,
        val display: TimetableDisplay,
        val week: Int,
        val day: Int,
    ) : TimetableUiState

    /** 加载失败。 */
    data class Error(val throwable: Throwable) : TimetableUiState
}

/** 课表页 ViewModel。 */
@KoinViewModel
class TimetableViewModel(
    private val repository: TimetableRepository,
    private val preferenceRepository: AppPreferenceRepository,
    private val sessionManager: SessionManager,
    private val customizationRepository: TimetableCustomizationRepository,
    private val academicWeeks: AcademicWeekRepository,
) : ViewModel() {
    private val date = MutableStateFlow(currentLocalDate())

    private data class SemesterSelection(val semester: Semester, val loadOnSelection: Boolean = true)

    private data class OfficialTimetable(val timetable: Timetable? = null, val emptyState: TimetableUiState)

    private val selection = MutableStateFlow(SemesterSelection(Semester.now()))
    val semester = selection.map { it.semester }
        .stateIn(viewModelScope, SharingStarted.Eagerly, selection.value.semester)

    /** 当前 UI 状态。 */
    val uiState: StateFlow<TimetableUiState>
        field = MutableStateFlow<TimetableUiState>(TimetableUiState.Loading)

    /** 周次，第 0 周表示开学前一周。 */
    val week: StateFlow<Int>
        field = MutableStateFlow(0)

    /** 临时浏览日期，不写入本地偏好。 */
    val selectedDay: StateFlow<Int>
        field = MutableStateFlow(today().dayOfWeek.ordinal)
    val focusedDate: StateFlow<LocalDate?>
        field = MutableStateFlow(null)

    val campus: StateFlow<Campus>
        field = MutableStateFlow(Campus.Canton)

    val currentWeek: StateFlow<Int>
        field = MutableStateFlow(0)
    val showOtherWeeks: StateFlow<Boolean>
        field = MutableStateFlow(false)
    internal val autoGenerateTimetable: StateFlow<Boolean?>
        field = MutableStateFlow<Boolean?>(null)
    internal val visibleBadges = combine(
        preferenceRepository.observe(PreferenceKeys.TIMETABLE_SHOW_SELECTION_BADGE),
        preferenceRepository.observe(PreferenceKeys.TIMETABLE_SHOW_AUDIT_BADGE),
    ) { selection, audit ->
        buildSet {
            if (selection != "false") add(CourseBadge.Selection)
            if (audit != "false") add(CourseBadge.Audit)
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, CourseBadge.entries.toSet())

    val dayView: StateFlow<Boolean?>
        field = MutableStateFlow(null)
    internal val weekCardStyle: StateFlow<TimetableCardStyle?>
        field = MutableStateFlow(null)
    internal val dayCardStyle: StateFlow<TimetableCardStyle?>
        field = MutableStateFlow(null)

    val customizations: StateFlow<Map<String, TimetableCourseCustomization>>
        field = MutableStateFlow(emptyMap())
    private var customizationRequest: Job? = null
    private var customizationOwner: String? = null
    private var observedCurrentWeek: Int? = null
    private val refreshRequests = MutableSharedFlow<Boolean>(extraBufferCapacity = 1)
    private val mutableRefreshFailures = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val refreshFailures = mutableRefreshFailures.asSharedFlow()
    val cachedAtMillis: StateFlow<Long?>
        field = MutableStateFlow<Long?>(null)
    val isUpdating: StateFlow<Boolean>
        field = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean>
        field = MutableStateFlow(false)

    /** 已加载的课表：切换周次时复用它重新计算，不重新请求。 */
    private var loadedTimetable: Timetable? = null

    init {
        viewModelScope.launch {
            academicWeeks.observe(date).collect { value ->
                val changed = observedCurrentWeek != null && observedCurrentWeek != value
                observedCurrentWeek = value
                if (selection.value.semester == Semester.now()) {
                    currentWeek.value = value
                    if (changed) returnToToday()
                }
            }
        }

        viewModelScope.launch {
            preferenceRepository.observe(PreferenceKeys.CAMPUS).collect { saved ->
                campus.value = Campus.entries.getOrNull(saved?.toIntOrNull() ?: -1) ?: Campus.Canton
            }
        }
        viewModelScope.launch {
            preferenceRepository.observe("timetable_show_other_weeks")
                .collect { showOtherWeeks.value = it == "true" }
        }
        viewModelScope.launch {
            sessionManager.localAccount.distinctUntilChanged().collectLatest { account ->
                autoGenerateTimetable.value = null
                if (account != null) {
                    repository.observeAutoGeneration(account).collect { autoGenerateTimetable.value = it }
                }
            }
        }
        viewModelScope.launch {
            var saved = preferenceRepository.get(PreferenceKeys.TIMETABLE_DAY_VIEW)?.toBooleanStrictOrNull()
            dayView.compareAndSet(null, saved)
            dayView.filterNotNull().collect { value ->
                if (value != saved) {
                    preferenceRepository.set(PreferenceKeys.TIMETABLE_DAY_VIEW, value.toString())
                    saved = value
                }
            }
        }
        bindCardStylePreference(PreferenceKeys.TIMETABLE_WEEK_CARD_STYLE, weekCardStyle)
        bindCardStylePreference(PreferenceKeys.TIMETABLE_DAY_CARD_STYLE, dayCardStyle)
        viewModelScope.launch {
            sessionManager.localAccount.distinctUntilChanged().collectLatest { account ->
                clearTimetable()
                selection.value = SemesterSelection(Semester.now())
                if (account == null) {
                    uiState.value = TimetableUiState.NotLoggedIn
                } else {
                    selection.collectLatest { selected ->
                        clearTimetable()
                        uiState.value = if (selected.loadOnSelection) TimetableUiState.Loading else TimetableUiState.NotSaved
                        val official = MutableStateFlow(OfficialTimetable(emptyState = uiState.value))
                        coroutineScope {
                            launch {
                                combine(
                                    official,
                                    repository.observeSelectionCourses(account, selected.semester),
                                    repository.observeAuditedCourses(account, selected.semester),
                                ) { data, pending, audited ->
                                    data.timetable.withSelectionCourses(account, selected.semester, pending)
                                        .withAuditedCourses(account, selected.semester, audited) to data.emptyState
                                }.collect { (timetable, emptyState) ->
                                    if (timetable == null) {
                                        loadedTimetable = null
                                        uiState.value = emptyState
                                    } else {
                                        show(timetable)
                                    }
                                }
                            }
                            refreshRequests.onStart { if (selected.loadOnSelection) emit(false) }
                                .collectLatest { refresh ->
                                    isRefreshing.value = refresh
                                    try {
                                        load(account, selected.semester, refresh, official)
                                    } finally {
                                        isUpdating.value = false
                                        isRefreshing.value = false
                                    }
                                }
                        }
                    }
                }
            }
        }
    }

    fun selectSemester(value: Semester) {
        selection.value = SemesterSelection(value)
    }

    fun onOfflineTimetableDeleted(value: Semester) {
        if (selection.value.semester == value) selection.value = SemesterSelection(value, loadOnSelection = false)
    }

    private fun clearTimetable() {
        cachedAtMillis.value = null
        loadedTimetable = null
        customizationOwner = null
        customizationRequest?.cancel()
        customizations.value = emptyMap()
    }

    /** 临时切换查看周次，刷新和详情返回时复用，不保存到下一次启动。 */
    fun setWeek(value: Int) {
        week.value = value.coerceIn(0, TIMETABLE_MAX_WEEK - 1)

        // 已有数据时立即重算，避免重新请求
        loadedTimetable?.let { uiState.value = successState(it) }

    }

    fun selectDate(date: LocalDate) {
        selectedDay.value = date.dayOfWeek.ordinal
        focusedDate.value = date
    }

    fun returnToToday() {
        selectDate(today())
        setWeek(currentWeek.value)
    }

    private fun today() = date.value

    fun updateDate(value: LocalDate) {
        val previous = date.value
        date.value = value
        if (previous != value) {
            if (focusedDate.value == previous) selectDate(value)
            if (selection.value.loadOnSelection && selection.value.semester == Semester.now()) {
                refreshRequests.tryEmit(false)
            }
        }
    }

    fun setShowOtherWeeks(value: Boolean) {
        showOtherWeeks.value = value
        viewModelScope.launch {
            preferenceRepository.set(
                "timetable_show_other_weeks",
                value.toString()
            )
        }
    }

    internal fun setAutoGenerateTimetable(enabled: Boolean) {
        viewModelScope.launch {
            val account = sessionManager.localAccount.first() ?: return@launch
            repository.setAutoGeneration(account, enabled)
        }
    }

    internal fun setBadgeVisible(badge: CourseBadge, visible: Boolean) {
        val key = when (badge) {
            CourseBadge.Selection -> PreferenceKeys.TIMETABLE_SHOW_SELECTION_BADGE
            CourseBadge.Audit -> PreferenceKeys.TIMETABLE_SHOW_AUDIT_BADGE
        }
        viewModelScope.launch { preferenceRepository.set(key, visible.toString()) }
    }

    fun setDayView(value: Boolean) {
        dayView.value = value
    }

    internal fun setCardStyle(dayView: Boolean, value: TimetableCardStyle) {
        if (dayView) dayCardStyle.value = value else weekCardStyle.value = value
    }

    private fun bindCardStylePreference(key: String, style: MutableStateFlow<TimetableCardStyle?>) {
        viewModelScope.launch {
            val stored = preferenceRepository.get(key)
            var saved = TimetableCardStyle.entries.firstOrNull { it.name == stored }
            style.compareAndSet(null, saved)
            style.filterNotNull().collect { value ->
                if (value != saved) {
                    preferenceRepository.set(key, value.name)
                    saved = value
                }
            }
        }
    }

    /** 从教务系统刷新课表。 */
    fun refresh() {
        refreshRequests.tryEmit(true)
    }

    private suspend fun load(
        account: LocalAccount, semester: Semester, refresh: Boolean, official: MutableStateFlow<OfficialTimetable>,
    ) {
        if (!refresh) {
            repository.cachedTimetable(account, semester)?.let { saved ->
                official.value = official.value.copy(timetable = saved.value)
                cachedAtMillis.value = saved.syncedAtMillis
                if (semester.syncPolicy(SyncPolicy.Daily).reuse(saved.syncedAtMillis)) return
            }
        }

        val loggedIn = runSuspendCatching { sessionManager.isLoggedInWithWait(refresh) }.getOrElse {
            if (official.value.timetable == null) {
                official.value = OfficialTimetable(emptyState = TimetableUiState.Error(it))
            } else if (refresh) mutableRefreshFailures.tryEmit(Unit)
            return
        }
        if (!loggedIn) {
            isRefreshing.value = false
            if (official.value.timetable == null) {
                official.value = OfficialTimetable(emptyState = TimetableUiState.NotLoggedIn)
            }
            if (loadedTimetable != null && refresh) mutableRefreshFailures.tryEmit(Unit)
        }
        // 自动登录超时后仍可在同一账号后来登录成功时同步。
        combine(sessionManager.userId, sessionManager.state) { id, state ->
            id == account.userId && state == SessionState.Active
        }.first { it }

        if (official.value.timetable == null) {
            official.value = OfficialTimetable(emptyState = TimetableUiState.Loading)
        }
        isUpdating.value = !refresh && cachedAtMillis.value != null
        runSuspendCatching { repository.getTimetable(semester, refresh, account) }
            .onSuccess {
                official.value = official.value.copy(timetable = it)
                cachedAtMillis.value = repository.cachedTimetable(account, semester)?.syncedAtMillis
            }
            .onFailure { failure ->
                if (official.value.timetable == null) {
                    official.value = OfficialTimetable(emptyState = TimetableUiState.Error(failure))
                }
                if (loadedTimetable != null && refresh) mutableRefreshFailures.tryEmit(Unit)
            }
    }

    private suspend fun show(timetable: Timetable) {
        val owner = timetable.ownerKey()
        if (customizationOwner != owner) {
            val historical = timetable.semester != Semester.now()
            currentWeek.value = if (historical) 1 else academicWeeks.get(today())
            week.value = currentWeek.value
            val date = today()
            selectDate(if (historical) date.minus(DatePeriod(days = date.dayOfWeek.ordinal)) else date)
            customizationOwner = owner
            customizationRequest?.cancel()
            customizations.value = emptyMap()
            customizationRequest = viewModelScope.launch {
                customizationRepository.observe(owner).collect { customizations.value = it }
            }
        }
        loadedTimetable = timetable
        uiState.value = successState(timetable)
    }

    /** 按当前周次生成成功状态。 */
    private fun successState(timetable: Timetable) = TimetableUiState.Success(
        timetable = timetable,
        display = TimetableDisplay.of(timetable.courses, week = week.value),
        week = week.value,
        day = selectedDay.value,
    )
}
