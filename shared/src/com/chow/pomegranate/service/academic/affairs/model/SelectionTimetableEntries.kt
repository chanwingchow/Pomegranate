package com.chow.pomegranate.service.academic.affairs.model

import kotlinx.datetime.DayOfWeek

internal data class SelectionTimetableEntry(val text: String, val course: SelectedCourse?) {
    val title: String get() = course?.name ?: text.lineSequence().first()
    val supporting: String?
        get() = course?.classroom ?: text.lines().drop(1).joinToString("\n")
            .takeIf(String::isNotBlank)
}

/** 保留同一格的多门课；只在唯一匹配已选课程时提供该课程的操作。 */
internal fun selectionTimetableEntries(
    text: String,
    courses: List<SelectedCourse>
): List<SelectionTimetableEntry> {
    fun matches(line: String): List<SelectedCourse> {
        val candidates = courses.filter { course ->
            course.name.isNotBlank() && (line == course.name || line.startsWith(course.name) &&
                    line.getOrNull(course.name.length)?.let { it in " （([【\t" } == true)
        }
        val longest = candidates.maxOfOrNull { it.name.length }
        return candidates.filter { it.name.length == longest }
    }

    val result = mutableListOf<SelectionTimetableEntry>()
    val lines = mutableListOf<String>()
    fun flush() {
        if (lines.isEmpty()) return
        result += SelectionTimetableEntry(
            lines.joinToString("\n"),
            matches(lines.first()).singleOrNull()
        )
        lines.clear()
    }
    text.lines().forEach { raw ->
        val line = raw.trim()
        if (line.isBlank()) flush()
        else {
            if (matches(line).isNotEmpty()) flush()
            lines += line
        }
    }
    flush()
    return result
}

private val sectionPattern = Regex("""\d{1,2}(?:\s*[-－—–,，、]\s*\d{1,2})*""")
private val numberPattern = Regex("""\d+""")
private val meetingPattern = Regex(
    """(?:星期|周)([一二三四五六日天])\s*第?\s*[\[【]?\s*(${sectionPattern.pattern})\s*[\]】]?\s*节?""",
)

internal fun String.parseSections(): Set<Int> {
    val label = trim().removeSuffix("节").trim()
    if (!sectionPattern.matches(label)) return emptySet()
    val numbers = numberPattern.findAll(label).map { it.value.toInt() }.toList()
    if (numbers.any { it !in 1..12 } || numbers.zipWithNext().any { (a, b) -> a >= b }) return emptySet()
    // 逗号分隔的是明确列出的节次，只有区间才补全中间节次。
    return label.split(',', '，', '、').flatMapTo(linkedSetOf()) { part ->
        val values = numberPattern.findAll(part).map { it.value.toInt() }.toList()
        if (values.size == 2) values.first()..values.last() else values
    }
}

/** 以选课网格定位课次，已选明细补充周次和精确节次（单节、跨行连堂）。 */
internal fun SelectedCourseTimetable.toTimetable(
    entrance: CourseSystemEntrance,
    selected: List<SelectedCourse>,
): Timetable {
    val courses = mutableSetOf<TimetableCourse>()
    for (row in rows) {
        val sections = row.sections.parseSections()
        if (sections.isEmpty()) continue
        for ((index, text) in row.days.withIndex()) {
            val day = DayOfWeek.entries.getOrNull(index) ?: continue
            if (text.isBlank()) continue
            for (entry in selectionTimetableEntries(text, selected)) {
                val course = entry.course
                val cellWeeks = entry.text.removePrefix(entry.title).lineSequence()
                    .map { it.trim().removeSurrounding("（", "）").removeSurrounding("(", ")") }
                    .firstOrNull { '周' in it && parseWeekRanges(it).isNotEmpty() }
                val matches = course?.meetings(day, sections).orEmpty()
                if (matches.isEmpty()) {
                    courses += entry.lesson(day, sections, cellWeeks.orEmpty())
                } else {
                    for ((periods, weeks) in matches) {
                        courses += entry.lesson(day, periods, cellWeeks ?: weeks)
                    }
                }
            }
        }
    }
    return Timetable(entrance.userId, entrance.semester, courses.toList(), note = null)
}

private fun SelectedCourse.meetings(day: DayOfWeek, sections: Set<Int>): List<Pair<Set<Int>, String>> {
    val schedule = timeString ?: return emptyList()
    var start = 0
    return meetingPattern.findAll(schedule).mapNotNull { match ->
        val weeks = schedule.substring(start, match.range.first).trim { it.isWhitespace() || it in ";；,，" }
        start = match.range.last + 1
        val (weekday, label) = match.destructured
        val periods = label.parseSections()
        if (weekday.replace('天', '日') != "一二三四五六日"[day.ordinal].toString() ||
            periods.none { it in sections }
        ) return@mapNotNull null
        periods to weeks.takeIf { parseWeekRanges(it).isNotEmpty() }.orEmpty()
    }.toList()
}

private fun SelectionTimetableEntry.lesson(day: DayOfWeek, sections: Set<Int>, weeks: String) =
    TimetableCourse(
        name = title,
        teacher = course?.teacher?.takeIf(String::isNotBlank),
        weeksString = weeks,
        classroom = course?.classroom,
        dayOfWeek = day,
        sections = sections,
        isFromSelection = true,
    )
