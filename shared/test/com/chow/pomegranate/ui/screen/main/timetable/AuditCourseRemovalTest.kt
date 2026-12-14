package com.chow.pomegranate.ui.screen.main.timetable

import androidx.navigation3.runtime.NavKey
import com.chow.pomegranate.repository.TimetableCourseCustomization
import com.chow.pomegranate.repository.lesson
import com.chow.pomegranate.service.foundation.Campus
import com.chow.pomegranate.savedStateConfiguration
import com.chow.pomegranate.service.academic.affairs.model.Timetable
import com.chow.pomegranate.service.academic.affairs.model.TimetableCourse
import com.chow.pomegranate.service.foundation.Semester
import com.chow.pomegranate.ui.component.StudyDetailRoute
import com.chow.pomegranate.ui.screen.main.MainRoute
import kotlinx.datetime.DayOfWeek
import kotlinx.serialization.PolymorphicSerializer
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals

class AuditCourseRemovalTest {
    private val semester = Semester(2026, Semester.Term.First)
    private val course = TimetableCourse(
        "数据结构", "张老师", "1-16周", "一教305", DayOfWeek.MONDAY, setOf(3, 4), "1 班", isAudited = true,
    )
    private val confirm = AuditCourseRemoveRoute("student", false, semester, course, "自定义课程", "实验室")
    private val timetable = Timetable("student", semester, listOf(course), null)

    @Test
    fun splitAuditsKeepTheirSourcesThroughDetailsAndRemoval() {
        val first = course.copy(sections = setOf(9, 10))
        val last = course.copy(sections = setOf(11))
        val display = TimetableDisplay.of(listOf(last, first))
        val block = display.blocksFor(course.dayOfWeek, 1).single()
        assertEquals(9..11, block.first..block.last)
        val merged = block.courses.single()
        val route = timetableCourseRoute(timetable, block.courses, 1, 4, 0, display.sources)
        val lesson = route.lessons.single()
        assertEquals("18:30–21:05", lesson.meetingTime(Campus.Foshan).clock)
        assertEquals(listOf(first, last), lesson.sources)
        val removal = confirm.copy(course = merged, sources = lesson.sources)
        val stack = mutableListOf<NavKey>(MainRoute, route, removal)
        stack.finishAuditCourseRemoval(removal)
        assertEquals(listOf<NavKey>(MainRoute), stack)
    }

    @Test
    fun splitMeetingsRespectBreaksIdentityConflictsAndExistingEdits() {
        val first = course.copy(sections = setOf(1, 2))
        val last = course.copy(sections = setOf(3))
        val edits = mapOf(first.lesson("").key to TimetableCourseCustomization(note = "带书"))
        fun blocks(vararg items: TimetableCourse) =
            TimetableDisplay.of(items.toList(), includeOtherWeeks = true).blocksFor(course.dayOfWeek, 1)
        assertEquals(1..3, blocks(first, last).single().let { it.first..it.last })
        val afternoon = course.copy(sections = setOf(5, 6))
        val late = course.copy(sections = setOf(7, 8))
        assertEquals(5..8, blocks(afternoon, late).single().let { it.first..it.last })
        assertEquals(2, blocks(course, afternoon).size)
        assertEquals(2, blocks(late, first.copy(sections = setOf(9))).size)
        for (other in listOf(last.copy(clazz = "2 班"), last.copy(teacher = "乙"), last.copy(classroom = "其他"),
            last.copy(isAudited = false), last.copy(weeksString = "1-8周"), last.copy(sections = setOf(4)))) {
            assertEquals(2, blocks(first, other).size)
        }
        assertEquals(listOf(1, 2), blocks(first, last, last.copy(name = "冲突")).map { it.courses.size })
        assertEquals(2, TimetableDisplay.of(listOf(first, last), customizations = edits).blocksFor(course.dayOfWeek, 1).size)
    }

    @Test
    fun interleavedWeekGroupsMergeIndependently() {
        val parts = listOf(setOf(1, 2), setOf(3)).flatMap { sections ->
            listOf("1-16周(单)", "1-16周(双)").map { course.copy(sections = sections, weeksString = it) }
        }
        for (week in 1..2) {
            val display = TimetableDisplay.of(parts, week)
            val block = display.blocksFor(course.dayOfWeek, week).single()
            assertEquals(1..3, block.first..block.last)
            assertEquals(2, display.sources.getValue(block.courses.single()).size)
        }
    }

    @Test
    fun confirmationRestoresWithItsOriginalAccountAndMeeting() {
        val json = Json { serializersModule = savedStateConfiguration.serializersModule }
        val serializer = PolymorphicSerializer(NavKey::class)
        assertEquals(confirm, json.decodeFromString(serializer, json.encodeToString(serializer, confirm)))
    }

    @Test
    fun removalKeepsTheOtherClassAndEnrolledMeetingInTheSameSlot() {
        val courses = listOf(course.copy(clazz = "2 班"), course, course.copy(isAudited = false))
        val detail = timetableCourseRoute(timetable, courses, 1, 1, 0)
        val stack = mutableListOf<NavKey>(MainRoute, detail, confirm)
        stack.finishAuditCourseRemoval(confirm)
        assertEquals(listOf(MainRoute, detail.copy(lessons = detail.lessons.filterIndexed { i, _ -> i != 1 })), stack)
    }

    @Test
    fun removalClosesTheLastPersonalMeetingButKeepsTheSchoolCourseOpen() {
        val detail = timetableCourseRoute(timetable, listOf(course), 1, 1, 0)
        val personal = mutableListOf<NavKey>(MainRoute, detail, confirm)
        personal.finishAuditCourseRemoval(confirm)
        assertEquals(listOf<NavKey>(MainRoute), personal)
        val schoolDetail = StudyDetailRoute("school", course.name, "")
        val school = mutableListOf<NavKey>(MainRoute, schoolDetail, confirm)
        school.finishAuditCourseRemoval(confirm)
        assertEquals(listOf<NavKey>(MainRoute, schoolDetail), school)
    }
}
