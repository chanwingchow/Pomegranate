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
    fun staleSeatCountsDoNotBlockRegistrationOrFavorites() = runTest {
        val api = MockAcademicAffairs(0, 0)
        val repository = CourseSelectionRepository(api, TimetableTestSession(), memoryAcademicSnapshots())
        val category = CourseSelectCategory.General
        val full = repository.searchPage("", category).items.first { it.isFull && it.isOpenForSelection && !it.isSelected }
        val record = full.record(category)
        assertEquals("名额已满", record.value)
        assertFalse(assertNotNull(record.detail.action).drop)
        assertNotNull(record.detail.cartItem())
        assertNotNull(full.record(category, preferenceMode = true).detail.action)
        assertNull(full.copy(isDeleted = true).record(category).detail.action)
        assertEquals(record, full.copy(isOpenForSelection = false).record(category))
        assertTrue(repository.searchPage("", category, filterFull = true).items.none { it.isFull })
    }

    @Test
    fun selectedSearchCourseOffersDropRegardlessOfAvailabilityFlag() = runTest {
        val api = MockAcademicAffairs(0, 0)
        val course = api.courseSystem.searchCourses(CourseSearchParam.General()).items.first()
        val selected = course.copy(isSelected = true, isOpenForSelection = false, remaining = 0)
        val record = selected.record(CourseSelectCategory.General)
        assertTrue(record.value.isEmpty())
        assertTrue(record.detail.sections.flatMap { it.fields }.any { it.label == "选课状态" && it.value == "已选" })
        assertEquals("已提交志愿", selected.record(CourseSelectCategory.General, preferenceMode = true).value)
        val action = assertNotNull(record.detail.action)
        assertTrue(action.drop)
        assertEquals(course.id, action.id)
        assertEquals(course.courseId, action.courseCode)
    }

    @Test
    fun selectionFlagDoesNotBlockEitherModeOrOverrideTheSeatCount() = runTest {
        val course = MockAcademicAffairs(0, 0).courseSystem.searchCourses(CourseSearchParam.General())
            .items.first().copy(isSelected = false, isOpenForSelection = false, remaining = 4, capacity = 24)
        for (preference in listOf(false, true)) {
            val record = course.record(CourseSelectCategory.General, preference)
            assertEquals("余 4 / 24", record.value)
            assertFalse(assertNotNull(record.detail.action).drop)
            assertNotNull(record.detail.cartItem())
            assertNull(course.copy(isDeleted = true).record(CourseSelectCategory.General, preference).detail.action)
        }
    }

    @Test
    fun dropLogsHaveNoAction() = runTest {
        val api = MockAcademicAffairs(0, 0)
        val log = api.courseSystem.getCourseDropLogs().first().detailRoute()
        assertNull(log.action)
        assertTrue(log.sections.flatMap { it.fields }.any { it.label == "退课时间" })
        val route = AdaptiveStudyDetailRoute(log)
        assertEquals(
            route,
            Json.decodeFromString<AdaptiveStudyDetailRoute>(Json.encodeToString(route))
        )
    }

    @Test
    fun dropHistorySearchCombinesFieldsAndKeepsEachRecordReadOnly() = runTest {
        val first = MockAcademicAffairs(0, 0).courseSystem.getCourseDropLogs().first().copy(
            courseName = "程序设计", teacher = "王老师", courseId = "CS01", description = "课程调整",
            dropTime = "2026-12-12 08:00", schedule = listOf("周二 3-4节")
        )
        val logs = listOf(first, first.copy(courseName = "数学", courseId = "M02"))
        assertEquals(logs, logs.matchingDropLogs("  "))
        assertEquals(listOf(first), logs.matchingDropLogs(" cs01  王老师  12-12 "))
        assertEquals(listOf(first), logs.matchingDropLogs("程序 调整 周二"))
        assertTrue(logs.matchingDropLogs("cs01 数学").isEmpty())
        assertTrue(first.detailRoute().isSelectionCourse)
        assertNull(first.detailRoute().action)
    }

    @Test
    fun cardsAndDetailsKeepTheOriginalSchedule() = runTest {
        val course = MockAcademicAffairs(0, 0).courseSystem.searchCourses(CourseSearchParam.General()).items.first()
        listOf("1-16周 星期二 5-6节", "3周 星期四 3-4节", "1-16周(单) 星期二 5-6节", "1-16周 周一 1-2节，周四 5-6节").forEach { time ->
            val record = course.copy(schedule = time).record(CourseSelectCategory.General)
            assertEquals(time, record.supporting)
            assertEquals(time, record.detail.sections.first().fields.single { it.label == "上课时间" }.value)
        }
    }
}
