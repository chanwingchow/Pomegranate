package com.chow.pomegranate.ui.screen.main.timetable

import androidx.navigation3.runtime.NavKey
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
