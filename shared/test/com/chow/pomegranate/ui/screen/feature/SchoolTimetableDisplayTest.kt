package com.chow.pomegranate.ui.screen.feature

import com.chow.pomegranate.service.academic.affairs.model.TimetableCourse
import kotlinx.datetime.DayOfWeek
import kotlin.test.Test
import kotlin.test.assertEquals

class SchoolTimetableDisplayTest {
    @Test
    fun onlyConsecutivePeriodsAreDisplayedAsARange() {
        assertEquals("1–3", setOf(3, 1, 2).schoolPeriods())
        assertEquals("3, 5", setOf(5, 3).schoolPeriods())
        assertEquals("10", setOf(10).schoolPeriods())
    }

    @Test
    fun onlyClassesWithIdenticalMeetingsShareAHeader() {
        val course = TimetableCourse("数据结构", "张老师", "1-16周", "一教305", DayOfWeek.MONDAY, setOf(3, 4), "1 班")
        val otherClass = course.copy(clazz = "2 班")
        val separate = listOf(
            course.copy(teacher = "李老师"), course.copy(weeksString = "1-16周(单)"),
            course.copy(classroom = "一教306"), course.copy(dayOfWeek = DayOfWeek.FRIDAY),
            course.copy(sections = setOf(1, 2)),
        )
        val groups = (listOf(course) + separate + otherClass).schoolMeetingGroups()
        assertEquals(listOf(course, otherClass), groups.first())
        assertEquals(separate, groups.drop(1).map { it.single() })
    }
}
