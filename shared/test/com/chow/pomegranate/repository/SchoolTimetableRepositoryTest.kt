package com.chow.pomegranate.repository

import com.chow.pomegranate.service.academic.affairs.api.AcademicAffairs
import com.chow.pomegranate.service.academic.affairs.demo.MockAcademicAffairs
import com.chow.pomegranate.service.academic.affairs.model.CourseTimetable
import com.chow.pomegranate.service.foundation.Semester
import com.chow.pomegranate.session.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import kotlin.test.*

class SchoolTimetableRepositoryTest {
    @Test
    fun guestCanImportReopenExportAndDeleteWithoutTouchingAccountData() = runTest {
        val demo = MockAcademicAffairs(0, 0)
        val storage = MemorySchoolTimetableStorage()
        val session = CacheTestSession()
        val repository = SchoolTimetableRepository(demo, storage, session)
        val term = Semester.now()
        val original = repository.get(term)
        val missingPeriods = original.copy(courses = listOf(original.courses.first().copy(sections = emptySet())))
        assertEquals(missingPeriods, decodeSchoolFile(missingPeriods.exportSchoolFile()))
        val file = original.exportSchoolFile()
        assertFalse(file.decodeToString().contains("userId"))
        session.userId.value = null
        session.state.value = SessionState.Inactive
        assertTrue(repository.readSaved().isEmpty())
        val guest = repository.owner()
        repository.importTimetable(guest, decodeSchoolFile(file))
        val restarted = SchoolTimetableRepository(demo, storage, session)
        assertEquals(original, restarted.get(term))
        val saved = restarted.readSaved().single()
        assertTrue(saved.imported)
        assertEquals(original, decodeSchoolFile(saved.timetable.exportSchoolFile()))
        restarted.delete(guest, term)
        assertTrue(restarted.readSaved().isEmpty())
        session.userId.value = "A"
        assertFailsWith<IllegalStateException> { restarted.importTimetable(guest, original) }
        assertEquals(original, restarted.readSaved().single().timetable)
    }

    @Test
    fun rejectsUnrecognizedFilesInvalidSchedulesAndPersonalFlags() = runTest {
        val timetable = MockAcademicAffairs(0, 0).enrollment.getCourseTimetable(Semester.now())
        val json = timetable.exportSchoolFile().decodeToString()
        for (bad in listOf("{}", json.dropLast(1), json.replace("\"version\":1", "\"version\":2"),
            json.replace("\"year\":${timetable.semester.year}", "\"year\":0"))) {
            assertFailsWith<IllegalArgumentException> { decodeSchoolFile(bad.encodeToByteArray()) }
        }
        val course = timetable.courses.first()
        for (bad in listOf(course.copy(name = ""), course.copy(sections = setOf(0)), course.copy(isAudited = true))) {
            assertFailsWith<IllegalArgumentException> { timetable.copy(courses = listOf(bad)).exportSchoolFile() }
        }
    }

    @Test
    fun listsSavedSemestersWhileANetworkRefreshIsPending() = runTest {
        val demo = MockAcademicAffairs(0, 0)
        val enteredRefresh = CompletableDeferred<Unit>()
        val keepRefreshing = CompletableDeferred<Unit>()
        var refreshing = false
        val service = object : AcademicAffairs by demo {
            override val enrollment = object : AcademicAffairs.Enrollment by demo.enrollment {
                override suspend fun getCourseTimetable(semester: Semester): CourseTimetable {
                    if (refreshing) {
                        enteredRefresh.complete(Unit)
                        keepRefreshing.await()
                    }
                    return demo.enrollment.getCourseTimetable(semester)
                }
            }
        }
        val repository = SchoolTimetableRepository(service, MemorySchoolTimetableStorage(), CacheTestSession())
        val term = Semester.now().previous()
        repository.get(term)
        refreshing = true
        val request = async { repository.get(term, refresh = true) }
        try {
            enteredRefresh.await()
            assertEquals(listOf(term), withTimeout(1_000) { repository.readSaved() }.map { it.timetable.semester })
        } finally {
            request.cancelAndJoin()
        }
    }

    @Test
    fun refreshesOncePerAccountAndSemesterAndDeletesOnlyConfirmedLocalData() = runTest {
        val demo = MockAcademicAffairs(0, 0)
        var calls = 0
        val service = object : AcademicAffairs by demo {
            override val enrollment = object : AcademicAffairs.Enrollment by demo.enrollment {
                override suspend fun getCourseTimetable(semester: Semester) =
                    demo.enrollment.getCourseTimetable(semester).also { calls++ }
            }
        }
        val session = CacheTestSession()
        val storage = MemorySchoolTimetableStorage()
        val repository = SchoolTimetableRepository(service, storage, session)
        val term = Semester.now()
        val first = repository.get(term)
        assertSame(first, repository.get(term))
        assertEquals(1, calls)
        repository.get(term, refresh = true)
        assertEquals(2, calls)
        repository.get(term.previous())
        val ownerA = checkNotNull(repository.owner())
        assertEquals(2, repository.readSaved().size)
        session.userId.value = "B"
        repository.get(term)
        assertEquals(4, calls)
        assertEquals(1, repository.readSaved().size)
        assertFailsWith<IllegalStateException> { repository.delete(ownerA, term) }
        session.userId.value = "A"
        repository.delete(ownerA, term.previous())
        assertEquals(listOf(term), repository.readSaved().map { it.timetable.semester })
        assertSame(first.semester, repository.get(term).semester)
        assertEquals(4, calls)
        val restarted = SchoolTimetableRepository(service, storage, session)
        restarted.get(term)
        restarted.get(term)
        assertEquals(5, calls)
        assertEquals(listOf(term), restarted.readSaved().map { it.timetable.semester })
    }

    @Test
    fun anOfflineRefreshRetainsThePreviouslySavedSnapshot() = runTest {
        val demo = MockAcademicAffairs(0, 0)
        var offline = false
        val service = object : AcademicAffairs by demo {
            override val enrollment = object : AcademicAffairs.Enrollment by demo.enrollment {
                override suspend fun getCourseTimetable(semester: Semester): com.chow.pomegranate.service.academic.affairs.model.CourseTimetable {
                    if (offline) error("offline")
                    return demo.enrollment.getCourseTimetable(semester)
                }
            }
        }
        val session = CacheTestSession()
        val storage = MemorySchoolTimetableStorage()
        val term = Semester.now()
        val expected = SchoolTimetableRepository(service, storage, session).get(term)
        offline = true
        assertEquals(expected, SchoolTimetableRepository(service, storage, session).get(term))
        assertEquals(
            1,
            storage.read(checkNotNull(SchoolTimetableRepository(service, storage, session).owner())).size
        )
    }
}

private class CacheTestSession : SessionManager {
    override val userId = MutableStateFlow<String?>("A")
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
