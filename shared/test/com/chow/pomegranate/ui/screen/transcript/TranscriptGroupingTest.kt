package com.chow.pomegranate.ui.screen.transcript

import com.chow.pomegranate.service.academic.affairs.demo.MockAcademicAffairs
import com.chow.pomegranate.service.academic.affairs.model.CourseGrade
import com.chow.pomegranate.service.foundation.Semester
import kotlinx.coroutines.test.runTest
import kotlin.test.*

class TranscriptGroupingTest {
    private val current = Semester(2026, Semester.Term.First)
    private fun grade(
        id: String = "CS101",
        name: String = "程序设计",
        score: String = "54",
        term: Semester = current.previous(),
        category: String = "正常考试"
    ) =
        CourseGrade(
            term,
            id,
            name,
            null,
            null,
            score,
            score,
            3.0,
            48.0,
            "考试",
            "必修",
            "专业课",
            null,
            category,
            null,
            null
        )

    @Test
    fun groupsByCodeAndKeepsFailedAndSuccessfulAttemptsAcrossSemesters() {
        val fail = grade()
        val retake =
            grade(name = "程序设计（新名称）", score = "82", term = current, category = "重修")
        val sameNameDifferentCode = grade(id = "CS102", score = "96", term = current)
        val groups = listOf(fail, retake, sameNameDifferentCode).courseGradeGroups(
            "CS101",
            current.toString(),
        )
        assertEquals(1, groups.size)
        assertEquals(listOf(fail, retake), groups.single().attempts.map { it.grade })
        assertEquals(retake.name, groups.single().latest.name)
        val detail = groups.single().detailRoute()
        val history = detail.history.single()
        assertNotEquals(detail.detail.id, history.detail.id)
        assertEquals("82", detail.score)
        assertEquals("54", history.score)
        assertFalse(detail.failed)
        assertTrue(history.failed)
        assertEquals(listOf("成绩构成"), history.detail.sections.map { it.title })
        assertTrue(detail.detail.sections.any { it.title == "课程信息" })
        assertEquals(2, listOf(fail, retake, sameNameDifferentCode).courseGradeGroups().size)
    }

    @Test
    fun failedFilterMatchesNumericAndTextScoresWithoutTreatingPendingAsFailure() {
        listOf("0", "59.5", "59 分", "不合格", "未通过", "缺考").forEach {
            assertTrue(
                grade(
                    score = it
                ).isFailed, it
            )
        }
        listOf(
            "60",
            "60 分",
            "100",
            "及格",
            "合格",
            "通过",
            "待录入",
            "缓考",
            "-1",
            "",
            "优",
            "良",
            "中",
            "优秀"
        ).forEach { assertFalse(grade(score = it).isFailed, it) }
        assertEquals(emptyList(), listOf(grade(score = "90")).courseGradeGroups(failedOnly = true))
    }

    @Test
    fun blankGradeUsesExplicitExamMarksAndDeferredZeroStaysPending() {
        assertTrue(grade(score = "").copy(mark = "缺考").isFailed)
        assertTrue(grade(score = "").copy(note = "缺考").isFailed)
        assertFalse(grade(score = "0").copy(mark = "缓考").isFailed)
        assertFalse(grade(score = "").copy(note = "成绩待公布").isFailed)
    }

    @Test
    fun failedFilterUsesTheLatestAttemptEvenWhenViewingAnOlderSemester() {
        val grades = listOf(
            grade(id = "initial-fail"),
            grade(id = "retake-fail"),
            grade(id = "retake-fail", score = "57", term = current, category = "补考"),
            grade(id = "retake-pass"),
            grade(id = "retake-pass", score = "优", term = current, category = "补考"),
            grade(id = "retake-pending"),
            grade(id = "retake-pending", score = "待录入", term = current, category = "补考"),
        )
        val groups = grades.courseGradeGroups(semester = current.previous().toString(), failedOnly = true)
        assertEquals(mapOf("initial-fail" to "54", "retake-fail" to "57"), groups.associate { it.id to it.latest.score })
        assertEquals(listOf("54", "57"), groups.first { it.id == "retake-fail" }.attempts.map { it.grade.score })
    }

    @Test
    fun semesterDefaultsToCurrentOnlyWhenPresentAndUnknownCodesDoNotMergeUnrelatedCourses() {
        assertNull(listOf(grade()).defaultTranscriptSemester(current))
        assertNull(emptyList<CourseGrade>().defaultTranscriptSemester(current))
        assertEquals(
            current.toString(),
            listOf(grade(term = current)).defaultTranscriptSemester(current)
        )
        val unknown = listOf(grade(id = "", name = "数学"), grade(id = "", name = "英语"))
        assertEquals(2, unknown.courseGradeGroups().size)
        val duplicate = listOf(grade(), grade())
        assertEquals(
            2,
            duplicate.courseGradeGroups().single().attempts.map { it.id }.distinct().size
        )
    }

    @Test
    fun demoIncludesCurrentSemesterFailuresAndSeparateRetakeDetails() = runTest {
        val grades = MockAcademicAffairs(0, 0).enrollment.getCourseTranscript().items
        assertEquals(Semester.now().toString(), grades.defaultTranscriptSemester())
        assertEquals(
            setOf("优", "良", "中"),
            grades.map { it.score }.filter { it.toDoubleOrNull() == null }.toSet(),
        )
        val groups = grades.courseGradeGroups()
        val sample = groups.single { it.id == "DEMO1" }.detailRoute()
        assertEquals("76", sample.score)
        val breakdown = sample.detail.sections.single { it.title == "成绩构成" }
        assertEquals(listOf("平时成绩", "实验成绩", "期末成绩"), breakdown.fields.map { it.label })
        assertEquals("88", breakdown.fields.single { it.label == "实验成绩" }.value)
        assertEquals(listOf("57", "54"), sample.history.map { it.score })
        assertTrue(groups.any { it.attempts.any { a -> a.grade.isFailed } && it.attempts.any { a -> !a.grade.isFailed } })
        assertTrue(groups.any { it.attempts.size == 2 && it.attempts.all { a -> a.grade.isFailed } })
    }
}
