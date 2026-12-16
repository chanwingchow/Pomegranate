package com.chow.pomegranate.repository

import com.chow.pomegranate.service.academic.affairs.model.CourseExam
import com.chow.pomegranate.service.academic.affairs.model.ExamSchedule
import com.chow.pomegranate.service.academic.affairs.model.TimetableCourse
import com.chow.pomegranate.service.foundation.Semester
import kotlinx.datetime.LocalDateTime
import kotlinx.serialization.Serializable

internal data class ExamOption(
    val exam: CourseExam,
    val classes: Map<String, Set<String>>,
    val recommended: Boolean,
    val selected: Boolean,
    val needsReview: Boolean,
    val row: Int,
    val timetableTeachers: Set<String>,
    val originalName: String = exam.courseName,
    val departments: Set<String> = emptySet(),
    val classCampuses: Map<Pair<String, String>, Set<String>> = emptyMap(),
) {
    val campuses get() = classCampuses.values.flatten().toSet()
    fun matchesTeacher(name: String) = name.teacherKey() in timetableTeachers
}

// Only compare normalized names. Keep the spreadsheet labels for display and class lookups.
private val teacherTitle = Regex(
    """(?:[（(]\s*)?(?:副教授|教授|讲师|助教|(?:助理|特聘|副)?研究员|研究实习员)\s*[）)]?$"""
)
private val teacherSeparator = Regex("""[、,，;；/\r\n]+""")

// Compare the whole teaching team so a solo class cannot match a jointly taught one.
private fun String.teacherKey(): String = split(teacherSeparator)
    .map { raw ->
        val name = raw.trim()
        name.replace(teacherTitle, "").trimEnd().ifEmpty { name }
    }
    .filter(String::isNotBlank)
    .distinct()
    .sorted()
    .joinToString(",")

private fun String.courseKey() = filterNot { it.isWhitespace() }
    .replace('（', '(').replace('）', ')')
    .replace("Ⅰ", "I").replace("Ⅱ", "II").replace("Ⅲ", "III").replace("Ⅳ", "IV")

private val title = Regex("""(\d{4})-(\d{4})学年第([一二])学期""")
private val header = listOf("课程编号", "课程名称", "开课院系", "授课教师", "教学班名称", "考场所在校区", "考试日期", "考试时间")

/** Keep every school row, including courses absent from the current personal timetable. */
@Serializable
internal data class ExamTable(
    val records: List<ExamRecord>,
    val choices: Map<String, ExamChoice> = emptyMap(),
) {
    fun choose(option: ExamOption): ExamTable {
        val key = option.exam.courseName.courseKey()
        val choice = ExamChoice(option.timetableTeachers, option.row.takeUnless { option.selected })
        return copy(choices = choices + (key to choice))
    }
}

// Row references are scoped to one file. A replacement file starts with no overrides.
@Serializable
internal data class ExamChoice(val teachers: Set<String>, val row: Int?)

@Serializable
internal data class ExamRecord(
    val id: String,
    val name: String,
    val department: String,
    val teacher: String,
    val group: String,
    val campus: String,
    val start: LocalDateTime,
    val end: LocalDateTime,
)

internal fun parseExamTable(rows: List<List<String>>): Pair<Semester, ExamTable> {
    val (year, endYear, term) = requireNotNull(title.find(rows.first().first())).destructured
    val semester = Semester.parse("$year-$endYear-${if (term == "一") 1 else 2}")
    require(rows[1] == header && rows.size > 2)
    val records = rows.drop(2).map { row ->
        require(row[1].isNotBlank())
        val range = row[7].replace('～', '~').split('~')
        require(range.size == 2)
        val start = LocalDateTime.parse("${row[6]}T${range.first().trim()}")
        val end = LocalDateTime.parse("${row[6]}T${range.last().trim()}")
        require(start < end && start.year in semester.year..semester.year + 1)
        ExamRecord(row[0], row[1], row[2], row[3], row[4], row[5], start, end)
    }
    return semester to ExamTable(records)
}

internal fun ExamTable.match(
    courses: List<TimetableCourse>,
    browseAll: Boolean = false,
    autoMatch: Boolean = true,
): List<ExamOption> {
    val enrolled = courses.filterNot { it.isAudited }.groupBy { it.name.courseKey() }
    if (!browseAll && enrolled.isEmpty()) return emptyList()
    val times = mutableMapOf<CourseExam, MutableMap<String, MutableSet<String>>>()
    val departments = mutableMapOf<CourseExam, MutableSet<String>>()
    val campuses = mutableMapOf<CourseExam, MutableMap<Pair<String, String>, MutableSet<String>>>()
    val firstRow = mutableMapOf<CourseExam, Int>()
    val names = mutableMapOf<String, String>()
    for ((index, record) in records.withIndex()) {
        val key = record.name.courseKey()
        val lesson = enrolled[key]?.first()
        if (!browseAll && lesson == null) continue
        val name = names.getOrPut(key) { lesson?.name ?: record.name }
        val exam = CourseExam(record.id, name, record.start, record.end, null, "", imported = true)
        if (record.department.isNotBlank()) departments.getOrPut(exam) { mutableSetOf() }.add(record.department)
        firstRow.getOrPut(exam) { index }
        // Some cells list multiple classes. Keep the original cell in ExamRecord.
        val groups = times.getOrPut(exam) { mutableMapOf() }.getOrPut(record.teacher) { mutableSetOf() }
        val namesInCell = record.group.split(',', '，', ';', '；', '\n').map { it.trim() }.filter { it.isNotEmpty() }
        groups.addAll(namesInCell)
        val campus = record.campus.trim()
        if (campus.isNotEmpty()) {
            val locations = campuses.getOrPut(exam) { mutableMapOf() }
            for (group in namesInCell.ifEmpty { listOf("") }) {
                locations.getOrPut(record.teacher to group) { mutableSetOf() }.add(campus)
            }
        }
    }
    return times.keys.groupBy { it.courseName }.flatMap { (name, options) ->
        val lessons = enrolled[name.courseKey()].orEmpty()
        val teachers = lessons.mapNotNull { it.teacher?.teacherKey() }.filter(String::isNotBlank).toSet()
        val byTeacher = options.filter { exam -> times.getValue(exam).keys.any { it.teacherKey() in teachers } }
        val preferred = when {
            !autoMatch || lessons.isEmpty() -> null
            teachers.isEmpty() -> options.singleOrNull()
            else -> byTeacher.singleOrNull()
        }
        val choice = choices[name.courseKey()]?.takeIf { saved ->
            saved.teachers.map { it.teacherKey() }.toSet() == teachers
        }
        options.map { exam ->
            val classes = times.getValue(exam).entries.sortedByDescending { it.key.teacherKey() in teachers }
                .associate { it.key to it.value }
            val row = firstRow.getValue(exam)
            val locations = campuses[exam].orEmpty()
            val matching = locations.filterKeys { it.first.teacherKey() in teachers }.ifEmpty { locations }
            ExamOption(
                exam.copy(importedCampuses = matching.values.flatten().distinct()), classes,
                originalName = records[row].name, recommended = exam == preferred,
                departments = departments[exam].orEmpty(), classCampuses = locations,
                selected = if (choice == null) exam == preferred else choice.row == row,
                needsReview = autoMatch && lessons.isNotEmpty() && preferred == null && choice == null,
                row = row, timetableTeachers = teachers,
            )
        }
    }.sortedWith(compareBy({ it.exam.startTime }, { it.exam.courseName }, { it.exam.courseId }))
}

internal fun CourseExam.sameCourse(other: CourseExam) =
    (courseId.isNotBlank() && courseId == other.courseId) || courseName.courseKey() == other.courseName.courseKey()

internal fun CourseExam.coveredBy(displayed: List<CourseExam>) = displayed.any { !it.imported && sameCourse(it) }

internal fun ExamSchedule.withImports(imports: List<CourseExam>): ExamSchedule =
    copy(exams = exams + imports.filterNot { it.coveredBy(exams) })
