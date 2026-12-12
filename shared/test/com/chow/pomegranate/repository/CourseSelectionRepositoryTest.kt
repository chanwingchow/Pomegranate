package com.chow.pomegranate.repository

import com.chow.pomegranate.Res
import com.chow.pomegranate.course_round_unavailable
import com.chow.pomegranate.service.academic.affairs.api.AcademicAffairs
import com.chow.pomegranate.service.academic.affairs.demo.MockAcademicAffairs
import com.chow.pomegranate.service.academic.affairs.model.CourseRoundUnavailable
import com.chow.pomegranate.service.academic.affairs.model.CourseSearchParam
import com.chow.pomegranate.service.academic.affairs.model.CourseSelectCategory
import com.chow.pomegranate.service.academic.affairs.model.CourseSystemEntrance
import com.chow.pomegranate.service.academic.affairs.model.CreditSummary
import com.chow.pomegranate.service.academic.affairs.model.Section
import com.chow.pomegranate.service.foundation.Campus
import com.chow.pomegranate.service.foundation.Semester
import com.chow.pomegranate.session.SessionExpiredException
import com.chow.pomegranate.session.SessionManager
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CourseSelectionRepositoryTest {
    @Test
    fun forwardsAllSupportedFiltersAndKeepsBasicCategoriesUnfiltered() = runTest {
        val demo = MockAcademicAffairs(0, 0)
        var received: CourseSearchParam? = null
        val service = object : AcademicAffairs by demo {
            override val courseSystem = object : AcademicAffairs.CourseSystem by demo.courseSystem {
                override suspend fun searchCourses(params: CourseSearchParam) =
                    demo.courseSystem.searchCourses(params).also { received = params }
            }
        }
        val repository = CourseSelectionRepository(service, TimetableTestSession(), memoryAcademicSnapshots())
        repository.searchPage("")
        assertEquals(false, (received as CourseSearchParam.General).filterConflicts)
        val filters =
            CourseSearchFilters(" 张老师 ", 3, Section.Second, Campus.Foshan, false, true)
        CourseSelectCategory.entries.forEach { category ->
            repository.searchPage(" 课程 ", category, page = 2, filters = filters)
            val param = received!!
            assertEquals(2, param.pageIndex)
            assertEquals(20, param.pageSize)
            if (param is CourseSearchParam.CourseSearchExtraParam) {
                assertEquals("课程", param.query)
                assertEquals("张老师", param.teacher)
                assertEquals(DayOfWeek.WEDNESDAY, param.dayOfWeek)
                assertEquals(Section.Second, param.section)
                assertEquals(false, param.filterFull)
                assertEquals(true, param.filterConflicts)
            }
            if (param is CourseSearchParam.General) assertEquals(Campus.Foshan, param.campus)
        }
        assertEquals(null, filters.forCategory(CourseSelectCategory.Professional).campus)
        assertEquals(CourseSearchFilters(), filters.forCategory(CourseSelectCategory.Basic))
    }

    @Test
    fun eachCategorySearchesAndSelectsUsingItsOwnRoute() = runTest {
        val repository = CourseSelectionRepository(MockAcademicAffairs(0, 0), TimetableTestSession(), memoryAcademicSnapshots())
        CourseSelectCategory.entries.forEach { category ->
            val page = repository.searchPage("", category)
            assertTrue(page.items.isNotEmpty())
            val course = page.items.first { !it.isSelected }
            assertTrue(repository.select(course.id, category).isSuccess)
            assertTrue(
                repository.searchPage(
                    "",
                    category
                ).items.first { it.id == course.id }.isSelected
            )
            assertTrue(repository.drop(course.id).isSuccess)
        }
        val first = repository.searchPage("", CourseSelectCategory.General)
        val next = repository.searchPage("", CourseSelectCategory.General, page = 1)
        assertEquals(first.filteredCount, next.filteredCount)
        assertTrue(next.items.isNotEmpty())
        assertTrue(
            first.items.map { it.id }.toSet().intersect(next.items.map { it.id }.toSet()).isEmpty()
        )
    }

    @Test
    fun restoresTheRoundAfterRestartAndOnlyFallsBackForExplicitRejection() = runTest {
        val demo = MockAcademicAffairs(0, 0)
        val session = TimetableTestSession()
        val snapshots = memoryAcademicSnapshots()
        val calls = mutableListOf<String>()
        var roundId = "first"
        var offline = false
        val service = object : AcademicAffairs by demo {
            override val courseSystem = object : AcademicAffairs.CourseSystem by demo.courseSystem {
                override suspend fun getEntrances(): List<CourseSystemEntrance> {
                    calls.add("list")
                    return listOf(demo.courseSystem.getEntrances().single().copy(id = roundId))
                }

                override suspend fun enterCourseSystem(id: String) {
                    calls.add(id)
                    check(!offline) { "offline" }
                    if (id != roundId) throw CourseRoundUnavailable(Res.string.course_round_unavailable)
                }
            }
        }
        fun repository() = CourseSelectionRepository(service, session, snapshots)
        val first = repository()
        first.getOverview()
        first.getOverview()
        assertEquals(listOf("list", "first"), calls)
        calls.clear()
        offline = true
        assertFailsWith<IllegalStateException> { repository().getOverview() }
        assertEquals(listOf("first"), calls)
        offline = false
        calls.clear()
        repository().getOverview()
        assertEquals(listOf("first"), calls)

        roundId = "next"
        calls.clear()
        assertEquals(roundId, repository().getOverview().entrance.id)
        assertEquals(listOf("first", "list", "next"), calls)
        calls.clear()
        session.userId.value = "another"
        repository().getOverview()
        assertEquals(listOf("list", "next"), calls)
    }

    @Test
    fun reentersAfterSessionRecoveryBeforeRetryingTheQuery() = runTest {
        val demo = MockAcademicAffairs(0, 0)
        val session = object : SessionManager by TimetableTestSession() {
            override var academicRevision = 1L
        }
        val calls = mutableListOf<String>()
        val service = object : AcademicAffairs by demo {
            override val courseSystem = object : AcademicAffairs.CourseSystem by demo.courseSystem {
                override suspend fun enterCourseSystem(id: String) {
                    calls.add("enter")
                }

                override suspend fun getCreditSummary(): CreditSummary {
                    calls.add("credits")
                    if (session.academicRevision == 1L) {
                        session.academicRevision++
                        throw SessionExpiredException()
                    }
                    return demo.courseSystem.getCreditSummary()
                }
            }
        }
        val repository = CourseSelectionRepository(service, session, memoryAcademicSnapshots())
        repository.getOverview()
        assertEquals(listOf("enter", "credits", "enter", "credits"), calls)
        calls.clear()
        repository.getOverview()
        assertEquals(listOf("credits"), calls)
    }

    @Test
    fun latestEntranceUsesEndTimeAmongRoundsThatHaveStarted() {
        val semester = Semester(2025, Semester.Term.First)
        val entrances = listOf(
            CourseSystemEntrance(
                id = "old",
                userId = "student",
                semester = semester,
                name = "第一轮",
                startTime = LocalDateTime(2025, 8, 1, 9, 0),
                endTime = LocalDateTime(2025, 8, 5, 17, 0),
            ),
            CourseSystemEntrance(
                id = "latest",
                userId = "student",
                semester = semester,
                name = "第二轮",
                startTime = LocalDateTime(2025, 8, 6, 9, 0),
                endTime = LocalDateTime(2025, 8, 10, 17, 0),
            ),
        )

        assertEquals("old", entrances.latestCourseSystemEntrance(LocalDateTime(2025, 8, 3, 12, 0))?.id)
        assertEquals("latest", entrances.latestCourseSystemEntrance(LocalDateTime(2025, 8, 6, 9, 0))?.id)
        assertNull(entrances.latestCourseSystemEntrance(LocalDateTime(2025, 8, 10, 17, 0)))
        assertNull(entrances.latestCourseSystemEntrance(LocalDateTime(2025, 8, 1, 8, 59)))
    }
}
