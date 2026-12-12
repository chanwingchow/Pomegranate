package com.chow.pomegranate.repository

import com.chow.pomegranate.service.academic.affairs.api.AcademicAffairs
import com.chow.pomegranate.service.academic.affairs.demo.MockAcademicAffairs
import com.chow.pomegranate.service.academic.affairs.model.*
import com.chow.pomegranate.service.foundation.Semester
import com.chow.pomegranate.session.LocalAccount
import com.chow.pomegranate.session.SessionManager
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDateTime
import kotlinx.serialization.builtins.ListSerializer
import kotlin.test.*

class SelectionTimetableTest {
    private val owner = LocalAccount("demo")
    private val first = Semester(2026, Semester.Term.First)
    private val math = SelectedCourse("a", "1", "高数", 2.0, "选修", "李老师", "1-15周(单) 星期一 1-4节", "A101")
    private val physics = math.copy(id = "b", name = "物理", timeString = "2-16周(双) 星期一 2节")
    private val overview = CourseSelectionOverview(
        CourseSystemEntrance(
            "round", owner.userId, first, "预选",
            LocalDateTime(2026, 6, 10, 9, 0), LocalDateTime(2026, 6, 20, 19, 0),
        ),
        CreditSummary("", emptyList()),
        listOf(math, physics),
    )

    private fun row(periods: String, monday: String = "", sunday: String = "") =
        SelectedCourseTimetable.Row(periods, listOf(monday, "", "", "", "", "", sunday))

    private val grid = SelectedCourseTimetable(listOf(row("01-02", "高数\n物理"), row("3—4", "高数")))

    @Test
    fun meetingsPreserveSinglePeriodsParityAndMultipleTimesWithoutDuplicatingSpans() {
        val course = math.copy(timeString = math.timeString + "；9-12周 星期日 [11-12]节")
        val table = SelectedCourseTimetable(grid.rows + row("11-12", sunday = "高数") + row("13-14", "高数"))
        val generated = table.toTimetable(overview.entrance, listOf(course, physics))
        assertEquals(3, generated.courses.size)
        val (long, single, evening) = generated.courses
        assertEquals(setOf(1, 2, 3, 4), long.sections)
        assertEquals("1-15周(单)", long.weeksString)
        assertEquals(setOf(2), single.sections)
        assertEquals("2-16周(双)", single.weeksString)
        assertEquals("9-12周", evening.weeksString)
        assertEquals(DayOfWeek.SUNDAY, evening.dayOfWeek)
        assertEquals(setOf(11, 12), evening.sections)
        assertTrue(generated.courses.all { it.isFromSelection && !it.isAudited })
        assertTrue(long.lesson(generated.ownerKey()).isFromSelection)
    }

    @Test
    fun legacyDemoCoursesStayHiddenUntilGenerationIsEnabled() = runTest {
        val snapshots = memoryAcademicSnapshots()
        val demo = owner.copy(isDemo = true)
        val saved = grid.toTimetable(overview.entrance, overview.selectedCourses).courses
        snapshots.save(demo, "selection_courses:$first", ListSerializer(TimetableCourse.serializer()), saved)
        val session = object : SessionManager by TimetableTestSession() {
            override val localAccount = flowOf(demo)
        }
        val repository = TimetableRepository(MockAcademicAffairs(0, 0), session, snapshots)
        assertTrue(repository.observeSelectionSemesters(demo).first().isEmpty())
        assertTrue(repository.observeSelectionCourses(demo, first).first().isEmpty())
        repository.setAutoGeneration(demo, true)
        assertEquals(saved, repository.observeSelectionCourses(demo, first).first())
    }

    @Test
    fun generationRequiresOptInForEachAccountAndHidesCachedCoursesWhenDisabled() = runTest {
        val snapshots = memoryAcademicSnapshots()
        val session = TimetableTestSession()
        val service = MockAcademicAffairs(0, 0)
        val repository = TimetableRepository(service, session, snapshots)
        assertFalse(repository.isAutoGenerationEnabled(owner))
        repository.saveSelection(owner, overview, grid)
        assertTrue(repository.observeSelectionSemesters(owner).first().isEmpty())

        repository.setAutoGeneration(owner, true)
        assertTrue(repository.observeSelectionSemesters(owner).first().isEmpty())
        val restarted = TimetableRepository(service, session, snapshots)
        assertTrue(restarted.isAutoGenerationEnabled(owner))
        assertFalse(restarted.isAutoGenerationEnabled(owner.copy(isDemo = true)))
        assertFalse(restarted.isAutoGenerationEnabled(LocalAccount("other")))
        restarted.saveSelection(owner, overview, grid)
        val saved = restarted.observeSelectionCourses(owner, first).first()
        assertEquals(2, saved.size)
        restarted.setAutoGeneration(owner, false)
        restarted.saveSelection(
            owner, overview.copy(selectedCourses = emptyList()), SelectedCourseTimetable(listOf(row("1-2"))),
        )
        assertTrue(restarted.observeSelectionSemesters(owner).first().isEmpty())
        assertTrue(restarted.observeSelectionCourses(owner, first).first().isEmpty())
        assertTrue(restarted.observeEnrolledCourses(owner, first).first().isEmpty())
        assertTrue(restarted.setCourseAudited(owner, first, saved.first().copy(isFromSelection = false), added = true))
        restarted.setAutoGeneration(owner, true)
        assertEquals(listOf(first), restarted.observeSelectionSemesters(owner).first())
        assertEquals(saved, restarted.observeSelectionCourses(owner, first).first())
    }

    @Test
    fun earlyAndOpeningRoundsShareTheDeclaredSemesterAcrossSchoolYears() = runTest {
        val service = MockAcademicAffairs(0, 0)
        val snapshots = memoryAcademicSnapshots()
        val session = TimetableTestSession()
        val repository = TimetableRepository(service, session, snapshots)
        val current = first.previous()
        val official = service.enrollment.getTimetable(current).copy(userId = owner.userId)
        snapshots.save(owner, "personal_timetable:$current", Timetable.serializer(), official)
        repository.setAutoGeneration(owner, true)
        repository.saveSelection(owner, overview, grid)
        assertEquals(official, repository.readSaved(owner, current))
        assertNull(repository.readSaved(owner, first))
        val restarted = TimetableRepository(service, session, snapshots)
        assertEquals(listOf(first), restarted.observeSelectionSemesters(owner).first())
        assertTrue(restarted.observeSelectionCourses(owner.copy(isDemo = true), first).first().isEmpty())
        assertTrue(restarted.observeSelectionCourses(LocalAccount("other"), first).first().isEmpty())
        assertEquals(2, restarted.observeSelectionCourses(owner, first).first().size)
        val opening = overview.copy(
            entrance = overview.entrance.copy(
                id = "new", startTime = LocalDateTime(2026, 9, 1, 9, 0), endTime = LocalDateTime(2026, 9, 8, 19, 0),
            ),
            selectedCourses = listOf(physics),
        )
        restarted.saveSelection(owner, opening, SelectedCourseTimetable(listOf(row("1-2", "物理"))))
        assertEquals("物理", restarted.observeSelectionCourses(owner, first).first().single().name)
        assertTrue(restarted.observeSelectionCourses(owner, first.next()).first().isEmpty())
        restarted.saveSelection(owner, opening, SelectedCourseTimetable(emptyList()))
        assertEquals(1, restarted.observeSelectionCourses(owner, first).first().size)
        restarted.saveSelection(owner, opening.copy(selectedCourses = emptyList()), SelectedCourseTimetable(listOf(row("1-2"))))
        assertTrue(restarted.observeSelectionSemesters(owner).first().isEmpty())
        session.userId.value = "other"
        assertFailsWith<IllegalStateException> { restarted.saveSelection(owner, overview, grid) }
    }

    @Test
    fun selectionHidesTheSameAuditButKeepsOtherCoursesInTheSlot() = runTest {
        val repository = TimetableRepository(MockAcademicAffairs(0, 0), TimetableTestSession(), memoryAcademicSnapshots())
        val selected = grid.toTimetable(overview.entrance, overview.selectedCourses).courses.first()
        val schoolCourse = selected.copy(isFromSelection = false)
        val other = schoolCourse.copy(name = "英语")
        assertTrue(repository.setCourseAudited(owner, first, schoolCourse, added = true))
        repository.setAutoGeneration(owner, true)
        repository.saveSelection(owner, overview, grid)
        assertFalse(repository.setCourseAudited(owner, first, schoolCourse, added = true))
        assertTrue(repository.setCourseAudited(owner, first, other, added = true))
        val courses = repository.observeEnrolledCourses(owner, first).first()
        val audits = repository.observeAuditedCourses(owner, first).first()
        val merged = null.withSelectionCourses(owner, first, courses).withAuditedCourses(owner, first, audits)
        assertEquals(courses + other.copy(isAudited = true), assertNotNull(merged).courses)
        assertEquals(selected, merged.courses.single { it.name == selected.name })
    }

    @Test
    fun refreshRetainsMissingClassesAndPermanentlyRetiresPublishedMeetings() = runTest {
        val demo = MockAcademicAffairs(0, 0)
        var published: List<TimetableCourse>? = null
        val service = object : AcademicAffairs by demo {
            override val enrollment = object : AcademicAffairs.Enrollment by demo.enrollment {
                override suspend fun getTimetable(semester: Semester) =
                    Timetable(owner.userId, semester, checkNotNull(published), "教务备注")
            }
        }
        val snapshots = memoryAcademicSnapshots()
        val session = TimetableTestSession()
        val repository = TimetableRepository(service, session, snapshots)
        repository.setAutoGeneration(owner, true)
        repository.saveSelection(owner, overview, grid)
        suspend fun pending() = repository.observeSelectionCourses(owner, first).first()
        val (a, b) = pending()
        assertFailsWith<IllegalStateException> { repository.getTimetable(first, refresh = true) }
        published = emptyList()
        repository.getTimetable(first, refresh = true)
        assertEquals(listOf(a, b), pending())
        val enrolled = a.copy(isFromSelection = false, classroom = "B203")
        published = listOf(enrolled)
        val partial = repository.getTimetable(first, refresh = true)
        assertEquals(listOf(b), pending())
        val visible = assertNotNull(partial.withSelectionCourses(owner, first, listOf(a, b)))
        assertEquals(listOf(enrolled, b), visible.courses)
        assertEquals("教务备注", visible.note)
        assertEquals(partial, repository.readSaved(owner, first))
        repository.saveSelection(owner, overview, grid)
        assertEquals(listOf(b), pending())
        assertEquals(partial, repository.readSaved(owner, first))
        published = listOf(enrolled, b.copy(isFromSelection = false))
        repository.getTimetable(first, refresh = true)
        assertTrue(repository.observeSelectionSemesters(owner).first().isEmpty())
        published = emptyList()
        val restarted = TimetableRepository(service, session, snapshots)
        restarted.getTimetable(first, refresh = true)
        assertTrue(restarted.observeSelectionCourses(owner, first).first().isEmpty())
    }
}
