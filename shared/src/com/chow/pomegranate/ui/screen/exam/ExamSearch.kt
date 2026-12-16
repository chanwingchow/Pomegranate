package com.chow.pomegranate.ui.screen.exam

import com.chow.pomegranate.repository.ExamOption
import com.chow.pomegranate.service.academic.affairs.model.CourseExam
import com.chow.pomegranate.service.foundation.Semester

internal fun CourseExam.matchesExamQuery(query: String): Boolean {
    val text = query.trim()
    return text.isEmpty() || courseName.contains(text, true) || courseId.contains(text, true) ||
        classroom.contains(text, true) || startTime.date.toString().contains(text)
}

internal fun ExamOption.classGroups(query: String): List<Pair<String, List<String>>> {
    val text = query.trim()
    return classes.mapNotNull { (teacher, groups) ->
        val matching = if (text.isEmpty() || teacher.contains(text, true)) groups
            else groups.filter { it.contains(text, true) }
        if (matching.isEmpty()) null else teacher to matching.sorted()
    }.sortedWith(compareBy({ !matchesTeacher(it.first) }, { it.first }))
}

internal fun ExamOption.matchesOption(query: String) =
    exam.matchesExamQuery(query) || classGroups(query).isNotEmpty()

internal fun examSemesterEntries(
    current: Semester,
    selected: Semester,
    available: List<Semester>,
    saved: List<ExamViewModel.SavedExams>,
): List<ExamViewModel.SavedExams> {
    val byTerm = saved.associateBy { it.term }
    val recent = generateSequence(current.next()) { it.previous() }.take(12).toList()
    return (recent + selected + available + byTerm.keys).distinct().sortedDescending().map {
        byTerm[it] ?: ExamViewModel.SavedExams(it, null, null)
    }
}

private val teachingClass = Regex("""^(.+?校区)[-－](.+)教学班([1-9][0-9]{0,4})$""")
private val majorClass = Regex("""^(.+?)([1-9][0-9]{0,4})班$""")

internal fun compactClasses(course: String, names: Iterable<String>): String {
    val groups = linkedMapOf<Pair<String, String>, MutableSet<Int>>()
    val other = linkedSetOf<String>()
    for (name in names) {
        val teaching = teachingClass.matchEntire(name)
        val major = majorClass.matchEntire(name)
        when {
            teaching != null -> {
                val (campus, subject, number) = teaching.destructured
                val prefix = if (subject == course) "$campus · 教学班" else "$campus · ${subject}教学班"
                groups.getOrPut(prefix to "") { mutableSetOf() }.add(number.toInt())
            }
            major != null -> {
                val (prefix, number) = major.destructured
                groups.getOrPut(prefix to "班") { mutableSetOf() }.add(number.toInt())
            }
            else -> other.add(name)
        }
    }
    val labels = groups.map { (label, numbers) ->
        val sorted = numbers.sorted()
        val ranges = mutableListOf<String>()
        var start = 0
        for (i in sorted.indices) {
            if (i < sorted.lastIndex && sorted[i + 1] == sorted[i] + 1) continue
            ranges += if (i - start >= 2) "${sorted[start]}–${sorted[i]}"
                else sorted.subList(start, i + 1).joinToString("、")
            start = i + 1
        }
        label.first + ranges.joinToString("、") + label.second
    }
    return (labels + other).joinToString(" · ")
}
