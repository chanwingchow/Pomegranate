package com.chow.pomegranate.repository

import com.chow.pomegranate.data.local.AcademicSnapshotDao
import com.chow.pomegranate.data.local.AcademicSnapshotEntity
import com.chow.pomegranate.service.academic.affairs.api.AcademicAffairs
import com.chow.pomegranate.service.academic.affairs.demo.MockAcademicAffairs
import com.chow.pomegranate.service.foundation.Semester
import com.chow.pomegranate.session.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import kotlin.test.*

class TimetableRepositoryTest {
    @Test
    fun reusesEachAccountAndSemesterUntilAnExplicitRefresh() = runTest {
        val demo = MockAcademicAffairs(0, 0)
        val session = TimetableTestSession()
        var calls = 0
        val service = object : AcademicAffairs by demo {
            override val enrollment = object : AcademicAffairs.Enrollment by demo.enrollment {
                override suspend fun getTimetable(semester: Semester) = demo.enrollment.getTimetable(semester)
                    .copy(userId = session.userId.value.orEmpty()).also { calls++ }
            }
        }
        val snapshots = memoryAcademicSnapshots()
        val repository = TimetableRepository(service, session, snapshots)
        val term = Semester.now()
        val first = repository.getTimetable(term)
        assertSame(first, repository.getTimetable(term))
        assertEquals(1, calls)
        repository.getTimetable(term, refresh = true)
        assertEquals(2, calls)
        repository.getTimetable(term.previous())
        session.userId.value = "another-account"
        repository.getTimetable(term)
        assertEquals(4, calls)
        session.userId.value = "demo"
        val real = repository.getTimetable(term)
        assertEquals(4, calls)
        session.accounts.value = listOf(Account("demo", true, isDemo = true))
        repository.getTimetable(term)
        assertEquals(5, calls)
        session.accounts.value = emptyList()
        assertSame(real, repository.getTimetable(term))
        val restarted = TimetableRepository(service, session, snapshots)
        session.state.value = SessionState.Inactive
        assertEquals(real, restarted.readSaved(LocalAccount("demo"), term))
        assertNull(restarted.readSaved(LocalAccount("another-account"), term.next()))
        assertEquals(5, calls)
        session.state.value = SessionState.Active
        restarted.getTimetable(term)
        assertEquals(6, calls) // A new application session fetches once again.
    }

    @Test
    fun concurrentInitialLoadsShareTheRequestAndFailuresDoNotReplaceTheCache() = runTest {
        val demo = MockAcademicAffairs(30, 30)
        var calls = 0
        var offline = false
        val service = object : AcademicAffairs by demo {
            override val enrollment = object : AcademicAffairs.Enrollment by demo.enrollment {
                override suspend fun getTimetable(semester: Semester) = run {
                    calls++
                    check(!offline) { "offline" }
                    demo.enrollment.getTimetable(semester).copy(userId = "demo")
                }
            }
        }
        val repository = TimetableRepository(service, TimetableTestSession(), memoryAcademicSnapshots())
        val a = async { repository.getTimetable() }
        val b = async { repository.getTimetable() }
        val first = a.await()
        assertSame(first, b.await())
        assertEquals(1, calls)
        offline = true
        assertFailsWith<IllegalStateException> { repository.getTimetable(refresh = true) }
        assertSame(first, repository.getTimetable())
        assertSame(first, repository.current.value)
        assertEquals(2, calls)
    }

    @Test
    fun switchingAccountsDuringALoadDoesNotPublishThePreviousAccount() = runTest {
        val demo = MockAcademicAffairs(0, 0)
        val session = TimetableTestSession()
        val service = object : AcademicAffairs by demo {
            override val enrollment = object : AcademicAffairs.Enrollment by demo.enrollment {
                override suspend fun getTimetable(semester: Semester) =
                    demo.enrollment.getTimetable(semester).copy(userId = "demo").also {
                        session.userId.value = "another-account"
                    }
            }
        }
        val repository = TimetableRepository(service, session, memoryAcademicSnapshots())
        assertFailsWith<IllegalStateException> { repository.getTimetable() }
        assertNull(repository.current.value)
    }
}

internal fun memoryAcademicSnapshots() = AcademicSnapshotRepository(object : AcademicSnapshotDao {
    private val entries = MutableStateFlow<Map<Triple<String, String, Boolean>, AcademicSnapshotEntity>>(emptyMap())

    override suspend fun get(userId: String, key: String, isDemo: Boolean): AcademicSnapshotEntity? =
        entries.value[Triple(userId, key, isDemo)]

    override suspend fun save(snapshot: AcademicSnapshotEntity) {
        entries.value = entries.value + (Triple(snapshot.userId, snapshot.key, snapshot.isDemo) to snapshot)
    }

    override fun observeKeys(userId: String, isDemo: Boolean, prefix: String) = entries.map { values ->
        values.values.filter { it.userId == userId && it.isDemo == isDemo && it.key.startsWith(prefix) }.map { it.key }
    }

    override suspend fun delete(userId: String, isDemo: Boolean, key: String) {
        entries.value = entries.value - Triple(userId, key, isDemo)
    }
}, Dispatchers.Unconfined)

internal class TimetableTestSession : SessionManager {
    override val userId = MutableStateFlow<String?>("demo")
    override val state = MutableStateFlow<SessionState>(SessionState.Active)
    override val accounts = MutableStateFlow(emptyList<Account>())
    override suspend fun awaitLogin(): Boolean = false
    override suspend fun getCaptcha(): ByteArray = error("unused")
    override suspend fun signIn(request: LoginRequest) = SignInResult.Complete
    override suspend fun login(
        userId: String,
        password: String,
        secondClassroomPassword: String,
        captcha: String
    ) = Unit

    override suspend fun autoLogin() = Unit
    override suspend fun switchAccount(userId: String) = Unit
    override suspend fun deleteAccount(userId: String) = Unit
    override suspend fun refresh() = Unit
    override suspend fun logout() = Unit
}
