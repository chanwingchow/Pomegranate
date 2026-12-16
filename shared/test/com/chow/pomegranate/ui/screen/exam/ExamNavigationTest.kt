package com.chow.pomegranate.ui.screen.exam

import androidx.navigation3.runtime.NavKey
import com.chow.pomegranate.repository.ExamOption
import com.chow.pomegranate.service.academic.affairs.model.CourseExam
import com.chow.pomegranate.service.foundation.Semester
import com.chow.pomegranate.ui.navigation.popDestination
import kotlinx.datetime.LocalDateTime
import kotlin.test.*

class ExamNavigationTest {
    private val term = Semester.parse("2026-2027-1")
    private val manager = ExamDataRoute(null)
    private val choices = ExamChoicesRoute(null, term)

    @Test
    fun backPopsOnlyOneOverlayAndSaveReturnsToExams() {
        val stack = mutableListOf<NavKey>(ExamRoute, manager, choices, ExamClassesRoute(null, term, 4))
        assertFalse(stack.finishExamSelection(choices))
        stack.popDestination()
        assertEquals(choices, stack.last())
        stack.popDestination()
        assertEquals(manager, stack.last())
        stack.add(ExamDeleteRoute(null, term, true))
        stack.popDestination()
        assertEquals(manager, stack.last())
        stack.add(choices)
        assertTrue(stack.finishExamSelection(choices))
        assertEquals(listOf<NavKey>(ExamRoute), stack)
        assertFalse(stack.finishExamSelection(choices))
    }

    @Test
    fun semesterListIncludesBothSourcesAndUncachedAndOlderTermsOnce() {
        val oldest = Semester.parse("2017-2018-1")
        val saved = ExamViewModel.SavedExams(term, 3, 1118)
        val entries = examSemesterEntries(term, term, listOf(oldest, term), listOf(saved))
        assertEquals(saved, entries.single { it.term == term })
        assertEquals(oldest, entries.last().term)
        assertTrue(entries.zipWithNext().all { (a, b) -> a.term > b.term })
        assertNull(entries.single { it.term == term.previous() }.officialCount)
    }

    @Test
    fun onlySemestersWithNonEmptySourcesCanExpand() {
        assertFalse(ExamViewModel.SavedExams(term, null, null).hasData)
        assertFalse(ExamViewModel.SavedExams(term, 0, null).hasData)
        assertTrue(ExamViewModel.SavedExams(term, 0, 1118).hasData)
        assertTrue(ExamViewModel.SavedExams(term, 2, null).hasData)
        assertTrue(ExamViewModel.SavedExams(term, 2, 1118).hasData)
    }

    @Test
    fun searchFindsClassOrTeacherAndKeepsOnlyMatchingGroups() {
        val exam = CourseExam("Ab12", "计算机网络", LocalDateTime(2027, 1, 4, 8, 40),
            LocalDateTime(2027, 1, 4, 10, 40), null, "北一201")
        val option = ExamOption(
            exam, mapOf("张老师" to setOf("软件2班", "软件1班"), "陈老师" to setOf("人工智能1班")),
            recommended = true, selected = true, needsReview = false, row = 1, timetableTeachers = setOf("陈老师"),
        )
        assertTrue(exam.matchesExamQuery(" ab12 "))
        assertTrue(exam.matchesExamQuery("北一"))
        assertTrue(option.matchesOption("网络"))
        assertTrue(option.matchesOption("老师"))
        assertEquals("陈老师", option.classGroups("").first().first)
        assertEquals(listOf("软件1班", "软件2班"), option.classGroups("张").single().second)
        assertEquals(listOf("软件2班"), option.classGroups("2班").single().second)
        assertFalse(option.matchesOption("不存在"))
    }

    @Test
    fun numberedClassesPreserveGapsAndCampus() {
        val names = listOf(10, 5, 6, 7, 5).map { "佛山校区-微积分Ⅰ教学班$it" }
        assertEquals("佛山校区 · 教学班5–7、10", compactClasses("微积分Ⅰ", names))
    }

    @Test
    fun differentMajorsAndSpecialClassNamesStayDistinct() {
        val names = listOf("2024软件工程2班", "2024人工智能1班", "2024软件工程1班", "2025商务英语[1-2]班")
        assertEquals("2024软件工程1、2班 · 2024人工智能1班 · 2025商务英语[1-2]班", compactClasses("计算机网络", names))
    }
}
