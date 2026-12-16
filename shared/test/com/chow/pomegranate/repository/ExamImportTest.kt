package com.chow.pomegranate.repository

import com.chow.pomegranate.service.academic.affairs.model.ExamSchedule
import com.chow.pomegranate.service.academic.affairs.model.TimetableCourse
import com.chow.pomegranate.service.foundation.Semester
import kotlinx.datetime.DayOfWeek
import kotlin.test.*

class ExamImportTest {
    private val term = Semester.parse("2026-2027-1")
    private val course = TimetableCourse("微积分 I", "张老师", "", null, DayOfWeek.MONDAY, setOf(1))
    private val header = listOf(
        listOf("2026-2027学年第一学期学校集中考试安排表"),
        listOf("课程编号", "课程名称", "开课院系", "授课教师", "教学班名称", "考场所在校区", "考试日期", "考试时间"),
    )

    private fun row(group: String, day: Int = 4, teacher: String = "张老师") =
        listOf("001", "微积分Ⅰ", "", teacher, group, "", "2027-01-0$day", "08:40~10:40")

    private fun matchExamRows(rows: List<List<String>>, semester: Semester, courses: List<TimetableCourse>) =
        parseExamTable(rows).also { assertEquals(semester, it.first) }.second.match(courses)

    @Test
    fun tableSurvivesNoMatchesAndManualChoicesFollowTheTeacher() {
        val table = parseExamTable(header + listOf(row("甲"), row("乙", 5), row("丙", 6, "李老师"))).second
        assertEquals(3, table.records.size)
        assertTrue(table.match(emptyList()).isEmpty())
        val options = table.match(listOf(course))
        assertTrue(options.all { it.needsReview })
        val saved = table.choose(options[1])
        assertEquals(options[1].exam, saved.match(listOf(course)).single { it.selected }.exam)
        val changed = saved.match(listOf(course.copy(teacher = "李老师")))
        assertEquals(options[2].exam, changed.single { it.selected }.exam)
        val excluded = saved.choose(saved.match(listOf(course)).single { it.selected })
        assertTrue(excluded.match(listOf(course)).none { it.selected || it.needsReview })
        assertEquals(table.records, excluded.records)
    }

    @Test
    fun splitCombinedClassesForDisplayOnly() {
        val cell = "2025软件工程[1-2]班, 2025计算机1班，2025计算机1班"
        val table = parseExamTable(header + listOf(row(cell))).second
        assertEquals(cell, table.records.single().group)
        val option = table.match(listOf(course)).single()
        assertEquals(setOf("2025软件工程[1-2]班", "2025计算机1班"), option.classes["张老师"])
    }

    @Test
    fun repeatedClassesCollapseButAmbiguousTimesNeedSelection() {
        val rows = header + listOf(row("甲"), row("甲"), row("乙"), row("丙", 5))
        val options = matchExamRows(rows, term, listOf(course, course))
        assertEquals(2, options.size)
        assertTrue(options.none { it.recommended })
        assertEquals(setOf("甲", "乙"), options.first().classes["张老师"])
        assertEquals(setOf("丙"), options.last().classes["张老师"])
        assertNull(options.first().exam.campus)
        assertEquals(term, parseExamTable(rows).first)
        val table = parseExamTable(rows).second
        val guest = table.match(emptyList(), browseAll = true)
        assertEquals(2, guest.size)
        assertTrue(guest.none { it.selected || it.needsReview })
        assertEquals(guest.last().exam, table.choose(guest.last()).match(emptyList(), true).single { it.selected }.exam)
    }

    @Test
    fun originalNameComesFromTheSelectedExamEvenWhenTheTimetableSpellingDiffers() {
        val second = row("乙", 5).toMutableList().apply { this[1] = "微积分I" }
        val options = matchExamRows(header + listOf(row("甲"), second), term, listOf(course))
        assertEquals(listOf("微积分 I", "微积分 I"), options.map { it.exam.courseName })
        assertEquals(listOf("微积分Ⅰ", "微积分I"), options.map { it.originalName })
    }

    @Test
    fun teacherTitlesDoNotPreventAMatchOrChangeTheOriginalLabels() {
        val rows = listOf(
            row("甲", teacher = "马岚").toMutableList().apply { this[5] = "佛山校区" },
            row("乙", teacher = "马岚清").toMutableList().apply { this[5] = "广州校区" },
            row("丙", 5, "马岚清"),
        )
        val table = parseExamTable(header + rows).second
        val options = table.match(listOf(course.copy(teacher = "马岚副教授")))
        val match = options.single { it.selected }
        assertTrue(match.recommended)
        assertEquals(listOf("佛山校区"), match.exam.importedCampuses)
        assertTrue(match.matchesTeacher("马岚"))
        assertFalse(match.matchesTeacher("马岚清"))
        assertEquals(setOf("甲"), match.classes["马岚"])
        assertEquals("马岚", table.records.first().teacher)
        val titled = matchExamRows(header + listOf(row("甲", teacher = "马岚（教授）")), term,
            listOf(course.copy(teacher = "马岚"))).single()
        assertTrue(titled.selected)
        assertTrue(titled.matchesTeacher(titled.classes.keys.single()))
    }

    @Test
    fun researchTitlesMatchAsWholeSuffixesOnEitherSide() {
        val lesson = course.copy(teacher = "蔡卫星")
        for (title in listOf("研究员", "副研究员", "助理研究员", "特聘研究员", "研究实习员")) {
            val titled = "蔡卫星$title"
            val raw = header + listOf(row("甲", teacher = "蔡卫星"))
            assertTrue(matchExamRows(raw, term, listOf(lesson.copy(teacher = titled))).single().selected)
            val rows = header + listOf(row("甲", teacher = "蔡卫星（$title）"))
            assertTrue(matchExamRows(rows, term, listOf(lesson)).single().selected)
        }
        val institute = header + listOf(row("甲", teacher = "蔡卫星研究院"))
        assertFalse(matchExamRows(institute, term, listOf(lesson)).single().selected)
    }

    @Test
    fun teachingTeamsMatchRegardlessOfOrderAndTitlesButNotSoloClasses() {
        val rows = header + listOf(
            row("单独", teacher = "王少林").toMutableList().apply { this[5] = "广州校区" },
            row("联合", teacher = "王少林,蔡卫星").toMutableList().apply { this[5] = "佛山校区" },
            row("另一场", 5, "王少林"),
        )
        val table = parseExamTable(rows).second
        for (separator in listOf(",", "，", "、", ";", "；", "/", "\n")) {
            val lesson = course.copy(teacher = "蔡卫星研究员$separator 王少林教授")
            val option = table.match(listOf(lesson)).single { it.selected }
            assertTrue(option.recommended)
            assertTrue(option.matchesTeacher("王少林,蔡卫星"))
            assertFalse(option.matchesTeacher("王少林"))
            assertEquals("王少林,蔡卫星", option.classes.keys.first())
            assertEquals(listOf("佛山校区"), option.exam.importedCampuses)
            val reversed = lesson.copy(teacher = "王少林、蔡卫星")
            assertTrue(table.choose(option).match(listOf(reversed)).none { it.selected })
        }
        val ambiguous = parseExamTable(rows + listOf(row("联合二", 5, "蔡卫星、王少林"))).second
        assertTrue(ambiguous.match(listOf(course.copy(teacher = "王少林,蔡卫星"))).all { it.needsReview })
    }

    @Test
    fun titlesStillRequireAChoiceForMultipleTimesAndRespectOldOverrides() {
        val table = parseExamTable(header + listOf(row("甲", teacher = "马岚"), row("乙", 5, "马岚教授"))).second
        val courses = listOf(course.copy(teacher = "马岚 副教授"))
        assertTrue(table.match(courses).all { it.needsReview && !it.selected })
        val saved = table.copy(choices = mapOf("微积分I" to ExamChoice(setOf("马岚副教授"), 1)))
        assertEquals(1, saved.match(courses).single { it.selected }.row)
        assertTrue(saved.match(listOf(course.copy(teacher = "马岚清"))).none { it.selected })
    }

    @Test
    fun matchOnlyEnrolledNamesAndUseTeacherToResolveTime() {
        val rows = header + listOf(row("甲"), row("乙", 5, "李老师"))
        assertTrue(matchExamRows(rows, term, listOf(course.copy(name = "微积分Ia"), course.copy(isAudited = true))).isEmpty())
        val options = matchExamRows(rows, term, listOf(course))
        assertEquals(listOf(true, false), options.map { it.recommended })
        assertFalse(matchExamRows(rows, term, listOf(course.copy(teacher = null))).any { it.recommended })
        assertTrue(matchExamRows(rows.take(3), term, listOf(course.copy(teacher = null))).single().recommended)
        assertFalse(matchExamRows(rows.take(3), term, listOf(course.copy(teacher = "李老师"))).single().recommended)
    }

    @Test
    fun officialExamWinsEvenAfterTimeChange() {
        val local = matchExamRows(header + listOf(row("甲"), row("乙", 5)), term, listOf(course))
        val official = local.last().exam.copy(imported = false, courseName = "微积分Ⅰ", courseId = "", classroom = "101")
        val other = local.first().exam.copy(courseName = "金融学", courseId = "002")
        val schedule = ExamSchedule("user", term, listOf(official))
        assertEquals(listOf(official, other), schedule.withImports(listOf(local.first().exam, other)).exams)
        assertEquals(listOf(official), schedule.exams)
    }

    @Test
    fun rejectsNonWorkbook() {
        assertFails { readExamRows(ByteArray(512)) }
    }

    @Test
    fun campusesFollowTeachersAndKeepAmbiguousLocations() {
        fun at(group: String, teacher: String, campus: String) =
            row(group, teacher = teacher).toMutableList().apply { this[5] = campus }
        val table = parseExamTable(header + listOf(
            at("甲", "张老师", "广州校区"), at("乙", "张老师", "佛山校区"), at("丙", "李老师", "广州校区"),
        )).second
        val option = table.match(listOf(course)).single()
        assertEquals(listOf("广州校区", "佛山校区"), option.exam.importedCampuses)
        assertEquals(setOf("佛山校区"), option.classCampuses["张老师" to "乙"])
        val other = table.match(listOf(course.copy(teacher = "李老师"))).single()
        assertEquals(listOf("广州校区"), other.exam.importedCampuses)
        assertEquals(2, other.campuses.size)
        assertEquals(2, table.match(emptyList(), browseAll = true).single().exam.importedCampuses.size)
    }
}
