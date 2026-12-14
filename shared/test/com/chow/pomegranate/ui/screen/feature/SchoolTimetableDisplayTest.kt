package com.chow.pomegranate.ui.screen.feature

import com.chow.pomegranate.service.academic.affairs.model.CourseTimetable
import com.chow.pomegranate.service.academic.affairs.model.TimetableCourse
import com.chow.pomegranate.service.foundation.Semester
import com.chow.pomegranate.session.LocalAccount
import kotlinx.datetime.DayOfWeek
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SchoolTimetableDisplayTest {
    @Test
    fun pressedCourseKeepsItsScreenCenterAsTheHeaderAndCardGrow() {
        val anchor = SchoolCourseAnchor("course", bottomToCenter = 300, initialHeight = 100)
        assertEquals(450, anchor.targetTop(viewportEnd = 800, bottomPadding = 32, height = 100))
        assertEquals(350, anchor.targetTop(viewportEnd = 720, bottomPadding = 32, height = 140))
    }

    @Test
    fun closingSelectionKeepsTheCurrentMiddleCourseInPlace() {
        val selection = SchoolAuditSelection(LocalAccount("test"), CourseTimetable(Semester.now(), emptyList()))
        selection.begin(anchor = SchoolCourseAnchor("pressed", 150, 120))
        val middle = SchoolCourseAnchor("middle", 360, 100)
        selection.finish(middle)
        assertEquals(middle, selection.anchor)
        assertEquals(310, middle.targetTop(viewportEnd = 720, bottomPadding = 32, height = 100))
        assertEquals(400, middle.targetTop(viewportEnd = 800, bottomPadding = 32, height = 80))
        selection.begin()
        assertEquals(null, selection.anchor)
    }

    @Test
    fun pressedCourseMovesOnlyEnoughToClearTheViewportEdges() {
        val bottom = SchoolCourseAnchor("last", bottomToCenter = 45, initialHeight = 80)
        assertEquals(568, bottom.targetTop(viewportEnd = 720, bottomPadding = 32, height = 120))
        val top = SchoolCourseAnchor("first", bottomToCenter = 710, initialHeight = 80)
        assertEquals(0, top.targetTop(viewportEnd = 720, bottomPadding = 32, height = 120))
        assertEquals(0, top.targetTop(viewportEnd = 90, bottomPadding = 32, height = 120))
    }

    @Test
    fun onlyConsecutivePeriodsAreDisplayedAsARange() {
        assertEquals("1–3", setOf(3, 1, 2).schoolPeriods())
        assertEquals("3, 5", setOf(5, 3).schoolPeriods())
        assertEquals("10", setOf(10).schoolPeriods())
    }

    @Test
    fun batchActionsKeepClassesSeparateAndExcludeUnavailableMeetings() {
        val first = TimetableCourse("数据结构", "张老师", "1-16周", "一教305", DayOfWeek.MONDAY, setOf(3, 4), "1 班")
        val second = first.copy(clazz = "2 班")
        val third = first.copy(clazz = "3 班")
        val courses = listOf(first, second, third, third, first.copy(sections = emptySet()))
        val candidates = courses.auditCandidates(
            audited = setOf(first.copy(isAudited = true)),
            enrolled = listOf(first, second.copy(isFromSelection = true)),
        )
        assertEquals(listOf(third), candidates.add)
        assertEquals(listOf(first), candidates.remove)
    }

    @Test
    fun selectingWholeCoursesAndEditingFilteredSessionsPreservesOtherChoices() {
        val first = TimetableCourse("数据结构", "张老师", "1-16周", "一教305", DayOfWeek.MONDAY, setOf(3, 4))
        val second = first.copy(dayOfWeek = DayOfWeek.FRIDAY)
        val other = first.copy(name = "高数")
        val all = listOf(first, second, other)
        val selection = SchoolAuditSelection(LocalAccount("test"), CourseTimetable(Semester.now(), all))
        selection.update(all.toSet())
        selection.replace(listOf(first, second), listOf(first, second))
        selection.replace(listOf(other), listOf(other))
        assertEquals(all.toSet(), selection.selected)
        selection.replace(listOf(first), emptyList())
        assertEquals(setOf(second, other), selection.selected)
        selection.replace(listOf(first, second), listOf(first))
        assertEquals(setOf(first, other), selection.selected)
        selection.update(setOf(second, other))
        assertEquals(setOf(other), selection.selected)
        selection.finish()
        assertEquals(emptySet(), selection.selected)
    }

    @Test
    fun longPressSelectsOnlyVisibleEligibleSessionsOnceAndClearsOnExit() {
        val first = TimetableCourse("高数", "张老师", "1-16周", "101", DayOfWeek.MONDAY, setOf(1, 2))
        val enrolled = first.copy(clazz = "一班")
        val hidden = first.copy(dayOfWeek = DayOfWeek.FRIDAY)
        val source = CourseTimetable(Semester.now(), listOf(first, enrolled, hidden))
        val selection = SchoolAuditSelection(LocalAccount("test"), source)
        val visible = listOf(first, enrolled)
        selection.begin(visible)
        assertTrue(selection.active)
        selection.update(setOf(first, hidden))
        assertEquals(setOf(first), selection.selected)
        selection.toggleAll(visible)
        selection.update(setOf(first, hidden))
        assertTrue(selection.selected.isEmpty())
        selection.finish()
        selection.begin(visible)
        selection.finish()
        selection.begin()
        selection.update(setOf(first, hidden))
        assertTrue(selection.selected.isEmpty())
    }

    @Test
    fun selectAllCompletesPartialResultsAndClearsOnlyVisibleEligibleSessions() {
        val first = TimetableCourse("高数", "张老师", "1-16周", "101", DayOfWeek.MONDAY, setOf(1, 2))
        val second = first.copy(name = "英语")
        val hidden = first.copy(dayOfWeek = DayOfWeek.FRIDAY)
        val enrolled = first.copy(name = "物理")
        val visible = listOf(first, second, enrolled)
        val selection = SchoolAuditSelection(LocalAccount("test"), CourseTimetable(Semester.now(), visible + hidden))
        selection.update(setOf(first, second, hidden))
        selection.toggleAll(listOf(first, hidden))
        selection.toggleAll(visible)
        assertEquals(setOf(first, second, hidden), selection.selected)
        selection.toggleAll(visible)
        assertEquals(setOf(hidden), selection.selected)
        selection.toggleAll(emptyList())
        assertEquals(setOf(hidden), selection.selected)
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
