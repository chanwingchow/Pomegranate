package com.chow.pomegranate.ui.screen.feature

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chow.pomegranate.repository.*
import com.chow.pomegranate.service.academic.affairs.model.CourseTimetable
import com.chow.pomegranate.service.foundation.Semester
import com.chow.pomegranate.session.LocalAccount
import com.chow.pomegranate.session.SessionExpiredException
import com.chow.pomegranate.session.SessionManager
import com.chow.pomegranate.session.SessionState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.koin.core.annotation.KoinViewModel

data class StudyCatalogState(
    val catalog: StudyCatalog? = null,
    val cachedAtMillis: Long? = null,
    val updating: Boolean = false,
    val loading: Boolean = true,
    val loadingMore: Boolean = false,
    val refreshing: Boolean = false,
    val notLoggedIn: Boolean = false,
    val error: Throwable? = null,
    val semester: Semester = Semester.now(),
    val query: String = "",
    val tab: Int = 0,
    val page: Int = 1,
)

@KoinViewModel
class StudyCatalogViewModel(
    private val repository: StudyCatalogRepository, private val session: SessionManager,
    private val schoolTimetables: SchoolTimetableRepository,
    private val snapshots: AcademicSnapshotRepository,
) : ViewModel() {
    val state: StateFlow<StudyCatalogState>
        field = MutableStateFlow(StudyCatalogState())
    val tabStates: StateFlow<Map<Int, StudyCatalogState>>
        field = MutableStateFlow(emptyMap())
    val schoolTimetableFilters: StateFlow<SchoolTimetableFilters>
        field = MutableStateFlow(SchoolTimetableFilters())

    private var auditSelection: SchoolAuditSelection? = null

    internal fun auditSelectionFor(account: LocalAccount, source: CourseTimetable): SchoolAuditSelection {
        val current = auditSelection
        if (current != null && current.account == account && current.source == source) return current
        return SchoolAuditSelection(account, source).also { auditSelection = it }
    }

    fun setSchoolTimetableFilters(filters: SchoolTimetableFilters) {
        schoolTimetableFilters.value = filters.normalized()
    }

    fun setLocalQuery(query: String) {
        publish(state.value.copy(query = query))
    }

    private val pages = NumberedPager<StudyCatalog>(viewModelScope)
    private var request: Job? = null
    private var feature: AcademicFeature? = null
    private var loadedForAccount: LocalAccount? = null
    private var waitingForLogin = false

    private fun sessionAccount() = session.userId.value?.let { id ->
        LocalAccount(id, session.accounts.value.any { it.isActive && it.isDemo })
    }

    /** 返回列表时复用已有状态；登录成功或切换账号后重新获取对应账号的数据。 */
    fun ensureLoaded(
        feature: AcademicFeature,
        initialQuery: String? = null,
        tab: Int = state.value.tab,
        account: LocalAccount? = sessionAccount(),
    ) {
        val secondClassroom = feature == AcademicFeature.Extracurricular
        val loginState = if (secondClassroom) session.secondClassroomState.value else session.state.value
        val signedIn = loginState == SessionState.Active
        val canReuseState = this.feature == feature && loadedForAccount == account &&
            !(waitingForLogin && signedIn) && !(secondClassroom && tab == 1 && !signedIn && state.value.catalog != null)
        if (canReuseState) {
            selectTab(tab)
        } else {
            load(feature, query = initialQuery ?: state.value.query, tab = tab, account = account)
        }
    }

    private fun publish(value: StudyCatalogState) {
        state.value = value
        if (feature == AcademicFeature.Extracurricular) tabStates.value =
            tabStates.value + (value.tab to value)
    }

    fun selectTab(tab: Int) {
        val feature = feature ?: return
        if (feature != AcademicFeature.Extracurricular || state.value.tab == tab) return
        val cached = tabStates.value[tab]
        if (cached?.catalog != null && !cached.loading && !cached.notLoggedIn &&
            (tab != 1 || session.secondClassroomState.value == SessionState.Active)
        ) {
            request?.cancel()
            publish(cached.copy(refreshing = false, loadingMore = false, updating = false))
        } else {
            load(feature, tab = tab)
        }
    }

    fun refresh() {
        val feature = feature ?: return
        if (state.value.loading || state.value.refreshing) return
        load(feature, refresh = true)
    }

    fun load(
        feature: AcademicFeature,
        semester: Semester = state.value.semester,
        query: String = state.value.query,
        tab: Int = state.value.tab,
        refresh: Boolean = false,
        account: LocalAccount? = loadedForAccount ?: sessionAccount(),
        imported: Boolean = false,
    ) {
        val sameOwner = this.feature == feature && loadedForAccount == account
        if (imported || !sameOwner || state.value.semester != semester) auditSelection = null
        if (!sameOwner) {
            pages.reset()
            tabStates.value = emptyMap()
            schoolTimetableFilters.value = SchoolTimetableFilters()
        }
        this.feature = feature
        loadedForAccount = account
        waitingForLogin = false
        request?.cancel()
        val current = state.value
        publish(
            if (!imported && sameOwner && current.semester == semester && current.query == query && current.tab == tab && current.catalog != null) {
                current.copy(refreshing = refresh, updating = false, loadingMore = false, error = null)
            }
            else StudyCatalogState(semester = semester, query = query, tab = tab)
        )
        request = viewModelScope.launch {
            try {
                val owner = session.localAccount.first()
                if (owner == null && account == null && feature == AcademicFeature.CourseTimetable) {
                    val entry = schoolTimetables.readSavedEntry(null, semester)
                    publish(state.value.copy(
                        catalog = entry?.timetable?.toStudyCatalog(), cachedAtMillis = entry?.savedAt,
                        loading = false, refreshing = false, notLoggedIn = entry == null,
                    ))
                    return@launch
                }
                if (owner == null || owner != account) {
                    waitingForLogin = true
                    publish(state.value.copy(loading = false, refreshing = false, updating = false, notLoggedIn = true))
                    return@launch
                }
                val key = snapshotKey(feature, tab)
                val schoolTimetable = feature == AcademicFeature.CourseTimetable
                val secondClassroom = feature == AcademicFeature.Extracurricular
                val snapshot = key?.let { snapshots.readSnapshot(owner, it, StudyCatalog.serializer()) }
                val schoolSnapshot = if (schoolTimetable) schoolTimetables.readSavedEntry(owner, semester) else null
                val saved = when {
                    schoolTimetable -> schoolSnapshot?.timetable?.toStudyCatalog()
                    key != null -> snapshot?.value
                    else -> null
                }
                if (saved != null && state.value.catalog == null) {
                    publish(state.value.copy(catalog = saved, cachedAtMillis = snapshot?.syncedAtMillis ?: schoolSnapshot?.savedAt, loading = false))
                }
                val reuse = when {
                    feature == AcademicFeature.AcademicPlan && snapshot != null ->
                        SyncPolicy.Weekly.reuse(snapshot.syncedAtMillis)
                    schoolTimetable -> schoolSnapshot?.imported == true || semester < Semester.now()
                    else -> false
                }
                if (!refresh && saved != null && reuse) {
                    publish(state.value.copy(loading = false, refreshing = false, updating = false))
                    return@launch
                }
                if (!refresh && state.value.cachedAtMillis != null) publish(state.value.copy(updating = true))
                if (!session.awaitSync(owner, secondClassroom, refresh)) {
                    waitingForLogin = true
                    publish(state.value.copy(
                        loading = false, refreshing = false, updating = false, notLoggedIn = state.value.catalog == null,
                        error = SessionExpiredException().takeIf { state.value.catalog != null },
                    ))
                    return@launch
                }
                val catalog = when {
                    schoolTimetable -> schoolTimetables.getForAccount(
                        semester, refresh, owner, fallbackToSaved = !refresh,
                    ).toStudyCatalog()
                    key != null -> snapshots.sync(session, owner, key, StudyCatalog.serializer(), secondClassroom) {
                        repository.load(feature, semester, query, tab = tab)
                    }
                    feature == AcademicFeature.Teachers || (secondClassroom && tab == 1) ->
                        pages.load(1, true, { _, batch -> batch.hasMore }) { number ->
                            check(session.canSync(owner, secondClassroom))
                            repository.load(feature, semester, query, number, tab)
                        }
                    else -> repository.load(feature, semester, query, tab = tab)
                }
                publish(state.value.copy(catalog = catalog, cachedAtMillis = null, page = 1, loading = false, refreshing = false, updating = false, notLoggedIn = false))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                publish(state.value.copy(
                    loading = false, refreshing = false, updating = false,
                    error = error,
                ))
            }
        }
    }

    private fun snapshotKey(feature: AcademicFeature, tab: Int): String? = when (feature) {
        AcademicFeature.AcademicPlan -> "academic_plan"
        AcademicFeature.AcademicProgress -> "academic_progress"
        AcademicFeature.Extracurricular -> when (tab) {
            0 -> "extracurricular_transcript"
            2 -> "extracurricular_logs"
            else -> null
        }
        else -> null
    }

    fun loadMore() {
        val feature = feature ?: return
        val previous = state.value
        if (previous.loading || previous.refreshing || previous.loadingMore || previous.catalog?.hasMore != true) return
        val owner = loadedForAccount ?: return
        publish(previous.copy(loadingMore = true, error = null))
        request = viewModelScope.launch {
            try {
                check(session.localAccount.first() == owner)
                val result = pages.load(previous.page + 1, false, { _, batch -> batch.hasMore }) { number ->
                    check(session.canSync(owner, feature == AcademicFeature.Extracurricular))
                    repository.load(feature, previous.semester, previous.query, number, previous.tab)
                }
                if (session.localAccount.first() != owner) return@launch
                val group = previous.catalog.groups.first()
                val records = (group.records + result.groups.first().records).distinctBy { it.id }
                publish(previous.copy(
                    page = previous.page + 1,
                    error = null,
                    catalog = StudyCatalog(
                        listOf(group.copy(records = records)),
                        hasMore = result.hasMore && records.size > group.records.size,
                    ),
                ))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                publish(previous.copy(error = error))
            }
        }
    }
}
