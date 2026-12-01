package com.chow.pomegranate.repository

import com.chow.pomegranate.service.academic.affairs.api.AcademicAffairs
import com.chow.pomegranate.service.foundation.Semester
import com.chow.pomegranate.session.SessionExpiredException
import com.chow.pomegranate.session.SessionManager
import com.chow.pomegranate.session.SessionState
import com.chow.pomegranate.utils.runSuspendCatching
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.LocalDate
import org.koin.core.annotation.Single

@Single
class CampusCalendarRepository(
    private val academic: AcademicAffairs,
    private val session: SessionManager,
    private val demoMode: DemoModeRepository,
) {
    private data class Account(val userId: String, val demo: Boolean)
    private data class Key(val account: Account, val semester: Semester)

    private val cached = MutableStateFlow<Map<Key, ClosedRange<LocalDate>>>(emptyMap())
    private val requests = Mutex()

    private fun account(userId: String?, state: SessionState, demo: Boolean?): Account? =
        if (state == SessionState.Active && userId != null && demo != null) Account(
            userId,
            demo
        ) else null

    private fun currentAccount(): Account? =
        account(session.userId.value, session.state.value, demoMode.enabled.value)

    suspend fun get(semester: Semester, refresh: Boolean = false): ClosedRange<LocalDate> {
        val account = currentAccount() ?: throw SessionExpiredException()
        return load(Key(account, semester), refresh)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observe(semester: Semester): Flow<ClosedRange<LocalDate>?> =
        combine(session.userId, session.state, demoMode.enabled, ::account).distinctUntilChanged()
            .flatMapLatest { active ->
                if (active == null) flowOf(null)
                else {
                    val key = Key(active, semester)
                    flow {
                        runSuspendCatching { load(key, refresh = false) }
                        emitAll(cached.map { it[key] }.distinctUntilChanged())
                    }
                }
            }

    private suspend fun load(key: Key, refresh: Boolean): ClosedRange<LocalDate> =
        requests.withLock {
            if (currentAccount() != key.account) throw SessionExpiredException()
            if (!refresh) cached.value[key]?.let { return@withLock it }
            val calendar = academic.enrollment.getCampusCalendar(key.semester)
            check(calendar.semester == key.semester && !calendar.duration.isEmpty())
            if (currentAccount() != key.account) throw SessionExpiredException()
            calendar.duration.also { cached.value = cached.value + (key to it) }
        }
}
