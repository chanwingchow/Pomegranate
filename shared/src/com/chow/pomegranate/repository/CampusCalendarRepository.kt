package com.chow.pomegranate.repository

import com.chow.pomegranate.service.academic.affairs.api.AcademicAffairs
import com.chow.pomegranate.service.foundation.Semester
import com.chow.pomegranate.session.LocalAccount
import com.chow.pomegranate.session.SessionExpiredException
import com.chow.pomegranate.session.SessionManager
import com.chow.pomegranate.session.SessionState
import com.chow.pomegranate.utils.runSuspendCatching
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import org.koin.core.annotation.Single

internal const val CampusCalendarPrefix = "campus_calendar:"

@Single
class CampusCalendarRepository(
    private val academic: AcademicAffairs,
    private val session: SessionManager,
    private val snapshots: AcademicSnapshotRepository,
) {
    private data class Key(val account: LocalAccount, val semester: Semester)

    @Serializable
    private data class Dates(val start: LocalDate, val end: LocalDate) {
        fun range(): ClosedRange<LocalDate> = start..end
    }

    private val synced = MutableStateFlow<Map<Key, ClosedRange<LocalDate>>>(emptyMap())
    private val requests = Mutex()

    internal suspend fun readSaved(account: LocalAccount, semester: Semester): ClosedRange<LocalDate>? =
        synced.value[Key(account, semester)]
            ?: snapshots.read(account, storageKey(semester), Dates.serializer())?.range()

    internal suspend fun deleteSaved(account: LocalAccount, semester: Semester) = requests.withLock {
        check(session.localAccount.first() == account)
        check(semester != Semester.now())
        snapshots.delete(account, storageKey(semester))
        synced.value = synced.value - Key(account, semester)
    }

    internal suspend fun get(
        semester: Semester,
        account: LocalAccount,
        refresh: Boolean = false,
        onUpdatingCached: (Long) -> Unit = {},
    ): ClosedRange<LocalDate> = requests.withLock {
        if (session.localAccount.first() != account) throw SessionExpiredException()
        val key = Key(account, semester)
        var cachedAt: Long? = null
        if (!refresh) {
            snapshots.readSnapshot(account, storageKey(semester), Dates.serializer())?.let {
                if (semester.syncPolicy(SyncPolicy.Weekly).reuse(it.syncedAtMillis)) return@withLock it.value.range()
                cachedAt = it.syncedAtMillis
            }
        }
        if (!session.awaitSync(account, manual = refresh)) throw SessionExpiredException()
        cachedAt?.let(onUpdatingCached)
        val dates = snapshots.sync(session, account, storageKey(semester), Dates.serializer()) {
            val calendar = academic.enrollment.getCampusCalendar(semester)
            check(calendar.semester == semester && !calendar.duration.isEmpty())
            Dates(calendar.duration.start, calendar.duration.endInclusive)
        }.range()
        synced.value = synced.value + (key to dates)
        dates
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observe(semester: Semester): Flow<ClosedRange<LocalDate>?> =
        session.localAccount.distinctUntilChanged().flatMapLatest { account ->
            if (account == null) flowOf(null) else flow<ClosedRange<LocalDate>?> {
                emit(readSaved(account, semester))
                coroutineScope {
                    launch {
                        combine(session.userId, session.state) { id, state ->
                            id == account.userId && state == SessionState.Active
                        }.first { it }
                        runSuspendCatching { if (session.canSync(account)) get(semester, account) }
                    }
                    synced.mapNotNull { it[Key(account, semester)] }.collect { emit(it) }
                }
            }
        }.distinctUntilChanged()

    private fun storageKey(semester: Semester) = "$CampusCalendarPrefix$semester"
}
