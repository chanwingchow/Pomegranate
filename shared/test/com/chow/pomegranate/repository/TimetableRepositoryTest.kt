package com.chow.pomegranate.repository

import com.chow.pomegranate.data.local.AcademicSnapshotDao
import com.chow.pomegranate.data.local.AcademicSnapshotEntity
import com.chow.pomegranate.service.academic.affairs.api.AcademicAffairs
import com.chow.pomegranate.service.academic.affairs.demo.MockAcademicAffairs
import com.chow.pomegranate.service.academic.affairs.model.TimetableCourse
import com.chow.pomegranate.service.foundation.Semester
import com.chow.pomegranate.session.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.DayOfWeek
import kotlin.test.*

class TimetableRepositoryTest {
    @Test
    fun onlySuppressesMeetingsFullyCoveredByTheEnrolledCourse() {
        val audit = TimetableCourse("高数", "陈老师", "1-8周", "101", DayOfWeek.MONDAY, setOf(1, 2), "一班", true)
        val enrolled = audit.copy(weeksString = "第1至8周[01-04]节", sections = setOf(1, 2, 3, 4), clazz = null, isAudited = false)
        assertTrue(audit.matchesEnrolledMeeting(enrolled))
        assertFalse(audit.matchesEnrolledMeeting(enrolled.copy(sections = setOf(2, 3))))
        assertFalse(audit.matchesEnrolledMeeting(enrolled.copy(weeksString = "1-8周(单)")))
        assertFalse(audit.matchesEnrolledMeeting(enrolled.copy(weeksString = "1-8周,另行通知")))
        assertFalse(audit.matchesEnrolledMeeting(enrolled.copy(clazz = "二班")))
    }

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
        assertEquals(5, calls) // A restart on the same day reuses the saved snapshot.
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

    @Test
    fun batchAuditsSkipEnrollmentAndPreserveUnselectedClasses() = runTest {
        val session = TimetableTestSession().apply { userId.value = MockAcademicAffairs.USER_ID }
        val repository = TimetableRepository(MockAcademicAffairs(0, 0), session, memoryAcademicSnapshots())
        val account = LocalAccount(MockAcademicAffairs.USER_ID)
        val term = Semester.now()
        val enrolled = repository.getTimetable(term).courses.first()
        val first = enrolled.copy(name = "书法", clazz = "一班")
        val second = first.copy(clazz = "二班")
        val third = first.copy(sections = setOf(9, 10))
        val audits = repository.observeAuditedCourses(account, term)
        assertTrue(repository.setCoursesAudited(account, term, listOf(first, enrolled, second, first, third), true))
        assertEquals(listOf(first, second, third).map { it.copy(isAudited = true) }, audits.first())
        assertFalse(repository.setCoursesAudited(account, term, listOf(enrolled), true))
        assertTrue(repository.setCoursesAudited(account, term, listOf(first, third), false))
        assertEquals(listOf(second.copy(isAudited = true)), audits.first())
        assertTrue(repository.setCoursesAudited(account, term, listOf(first, second), false))
        assertTrue(repository.observeAuditedSemesters(account).first().isEmpty())
    }

    @Test
    fun auditedMeetingsAreLocalToTheAccountAndSemesterAndSurviveRefresh() = runTest {
        val demo = MockAcademicAffairs(0, 0)
        val session = TimetableTestSession().apply { userId.value = MockAcademicAffairs.USER_ID }
        val snapshots = memoryAcademicSnapshots()
        val repository = TimetableRepository(demo, session, snapshots)
        val account = LocalAccount(MockAcademicAffairs.USER_ID)
        val term = Semester.now()
        val course = TimetableCourse("书法", "张老师", "1-16周(单)", "教学楼 A101", DayOfWeek.MONDAY, setOf(1, 2))
        val audit = course.copy(isAudited = true)

        repository.setCourseAudited(account, term, course, added = true)
        repository.setCourseAudited(account, term, course, added = true)
        val restarted = TimetableRepository(demo, session, snapshots)
        assertEquals(listOf(audit), restarted.observeAuditedCourses(account, term).first())
        assertEquals(emptyList(), restarted.observeAuditedCourses(account, term.next()).first())
        assertEquals(emptyList(), restarted.observeAuditedCourses(account.copy(isDemo = true), term).first())
        assertEquals(emptyList(), restarted.observeAuditedCourses(LocalAccount("another-account"), term).first())
        assertFailsWith<IllegalStateException> {
            restarted.setCourseAudited(LocalAccount("another-account"), term, course, added = false)
        }

        val official = restarted.getTimetable(term, refresh = true)
        assertFalse(restarted.setCourseAudited(account, term, official.courses.first(), added = true))
        val courseWithoutClass = official.courses.first { it.clazz == null }
        assertFalse(restarted.setCourseAudited(account, term, courseWithoutClass.copy(clazz = "演示班"), added = true))
        val audits = restarted.observeAuditedCourses(account, term).first()
        assertEquals(listOf(audit), audits)
        assertEquals(listOf(audit), null.withAuditedCourses(account, term, audits)?.courses)
        assertEquals(official.courses + audit, official.withAuditedCourses(account, term, audits)?.courses)
        val enrolled = official.copy(courses = listOf(course))
        assertEquals(enrolled, enrolled.withAuditedCourses(account, term, audits))
        val otherClass = audit.copy(clazz = "计算机演示 2 班")
        assertEquals(enrolled, enrolled.withAuditedCourses(account, term, listOf(otherClass)))
        val knownClass = course.copy(clazz = "计算机演示 1 班")
        val knownSchedule = enrolled.copy(courses = listOf(knownClass))
        assertEquals(listOf(knownClass, otherClass), knownSchedule.withAuditedCourses(account, term, listOf(otherClass))?.courses)
        assertEquals(official, restarted.readSaved(account, term))

        restarted.deleteSaved(account, term)
        assertEquals(listOf(term), restarted.observeAuditedSemesters(account).first())
        restarted.setCourseAudited(account, term, course, added = false)
        assertEquals(emptyList(), restarted.observeAuditedSemesters(account).first())
    }
}

internal fun memoryAcademicSnapshots() = AcademicSnapshotRepository(object : AcademicSnapshotDao {
    private val entries = MutableStateFlow<Map<Triple<String, String, Boolean>, AcademicSnapshotEntity>>(emptyMap())

    override suspend fun get(userId: String, key: String, isDemo: Boolean): AcademicSnapshotEntity? =
        entries.value[Triple(userId, key, isDemo)]

    override fun observePayload(userId: String, key: String, isDemo: Boolean) = entries.map { values ->
        values[Triple(userId, key, isDemo)]?.payload
    }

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
