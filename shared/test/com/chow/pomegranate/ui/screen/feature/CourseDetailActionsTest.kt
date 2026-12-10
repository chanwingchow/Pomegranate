package com.chow.pomegranate.ui.screen.feature

import com.chow.pomegranate.repository.*
import com.chow.pomegranate.service.academic.affairs.demo.MockAcademicAffairs
import com.chow.pomegranate.service.academic.affairs.model.*
import com.chow.pomegranate.ui.component.AdaptiveStudyDetailRoute
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlin.test.*

class CourseDetailActionsTest {
    @Test
    fun courseDetailsOnlyShowAvailableHoursAndConflictInformation() = runTest {
        val course = MockAcademicAffairs(0, 0).courseSystem.searchCourses(CourseSearchParam.General()).items.first()

        fun details(course: SelectableCourse) = course.record(CourseSelectCategory.General)
            .detail.sections.flatMap { it.fields }.associate { it.label to it.value }

        val missing = details(course.copy(totalHours = null, conflictDescription = null, classroom = null))
        assertFalse(missing.containsKey("总学时"))
        assertFalse(missing.containsKey("冲突说明"))
        assertFalse(missing.containsKey("教室"))

        val empty = details(course.copy(conflictDescription = "", classroom = "&nbsp;"))
        assertFalse(empty.containsKey("冲突说明"))
        assertFalse(empty.containsKey("教室"))

        val present = details(course.copy(totalHours = 32, conflictDescription = "与已选课程冲突"))
        assertEquals("32", present["总学时"])
        assertEquals("与已选课程冲突", present["冲突说明"])
        assertEquals(course.classroom, present["教室"])
    }

    @Test
    fun courseDetailsUseTheSameCampusCodesAsCourseSearch() = runTest {
        val api = MockAcademicAffairs(0, 0)
        val course = api.courseSystem.searchCourses(CourseSearchParam.General()).items.first()

        fun campusLabel(code: String) = course.copy(campusId = code)
            .record(CourseSelectCategory.General).detail.sections.first().fields
            .single { it.label == "校区" }.value

        assertEquals("广州校区", campusLabel("1"))
        assertEquals("佛山校区", campusLabel("2"))
        assertEquals("外部校区", campusLabel("外部校区"))
    }

    @Test
    fun selectedSearchCourseOffersDropEvenWhenSelectionIsClosed() = runTest {
        val api = MockAcademicAffairs(0, 0)
        val course = api.courseSystem.searchCourses(CourseSearchParam.General()).items.first()
        val selected = course.copy(isSelected = true, isOpenForSelection = false, remaining = 0)
        val action = selected.record(CourseSelectCategory.General).detail.action!!
        assertTrue(action.drop)
        assertEquals(course.id, action.id)
        assertEquals(course.courseId, action.courseCode)
        val blocked = course.copy(isSelected = false, isOpenForSelection = false)
            .record(CourseSelectCategory.General)
        assertNull(blocked.detail.action)
    }

    @Test
    fun closedCoursesRemainClosedInPreferenceModeAndLogsHaveNoAction() = runTest {
        val api = MockAcademicAffairs(0, 0)
        val raw = api.courseSystem.searchCourses(CourseSearchParam.General()).items.first()
        assertNull(
            raw.copy(isSelected = false, isOpenForSelection = false)
                .record(CourseSelectCategory.General, true).detail.action
        )
        val log = api.courseSystem.getCourseDropLogs().first().detailRoute()
        assertNull(log.action)
        assertTrue(log.sections.flatMap { it.fields }.any { it.label == "退课时间" })
        val route = AdaptiveStudyDetailRoute(log)
        assertEquals(
            route,
            Json.decodeFromString<AdaptiveStudyDetailRoute>(Json.encodeToString(route))
        )
    }
}
