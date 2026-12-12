package com.chow.pomegranate.service.academic.affairs.internal.parser

import com.chow.pomegranate.service.academic.affairs.model.Timetable
import com.chow.pomegranate.service.academic.affairs.model.TimetableCourse
import com.chow.pomegranate.service.academic.affairs.model.parseSections
import com.chow.pomegranate.service.foundation.Semester
import com.fleeksoft.ksoup.Ksoup
import com.fleeksoft.ksoup.nodes.Element
import com.fleeksoft.ksoup.nodes.TextNode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.datetime.DayOfWeek

internal class TimetableFormatException : IllegalStateException()

/**
 * 课表解析器。
 */
internal object TimetableParser {
    /**
     * 解析 [html] 为 [Timetable]。
     *
     * @param html HTML
     * @param userId 学号
     * @param semester 学期
     */
    suspend fun parse(
        html: String,
        userId: String,
        semester: Semester,
    ): Timetable = withContext(Dispatchers.Default) {
        val table = Ksoup.parse(html).getElementById("kbtable")
            ?.takeIf { it.nameIs("table") }
            ?: throw TimetableFormatException()
        val rows = table.children().flatMap { section ->
            when {
                section.nameIs("tr") -> listOf(section)
                section.nameIs("tbody") || section.nameIs("tfoot") ->
                    section.children().filter { it.nameIs("tr") }
                else -> emptyList()
            }
        }.map { row -> row.children().filter { it.nameIs("td") || it.nameIs("th") } }
        val dayCount = DayOfWeek.entries.size
        val classRows = rows.filter { cells -> cells.count { it.nameIs("td") } >= dayCount }
        if (classRows.isEmpty()) throw TimetableFormatException()

        val courses = ArrayList<TimetableCourse>(24)
        for (cells in classRows) {
            // 每行的末七列为周一到周日，前面的时段或节次标题可以占多列。
            cells.takeLast(dayCount).forEachIndexed { index, cell ->
                val div = cell.children().getOrNull(3)?.takeIf { it.hasClass("kbcontent") }
                    ?: cell.getElementsByClass("kbcontent").firstOrNull()
                if (div != null && div.childrenSize() != 0) {
                    courses.addAllCourses(div, dayOfWeek = DayOfWeek(index + 1))
                }
            }
        }
        val note = rows.lastOrNull()?.takeIf { it.size < dayCount }?.lastOrNull()?.text()
            ?.takeIf { it.isNotBlank() && it != "未安排时间课程：" && it != "未安排时间课程:" }

        return@withContext Timetable(
            userId = userId,
            semester = semester,
            courses = courses.distinct(),
            note = note,
        )
    }

    private fun MutableList<TimetableCourse>.addAllCourses(
        div: Element,
        dayOfWeek: DayOfWeek,
    ) {
        var name: String? = null
        var teacher: String? = null
        var weeks: String? = null
        var classroom: String? = null
        var sections: Set<Int> = emptySet()


        fun reset() {
            name = null
            teacher = null
            weeks = null
            classroom = null
            sections = emptySet()
        }

        fun flush() {
            val courseName = name?.trim().orEmpty()
            // 没课名、也没任何 font 信息 → 跳过（纯 br 残留等）
            if (courseName.isEmpty() && teacher == null && weeks == null && classroom == null) {
                reset()
                return
            }
            add(
                TimetableCourse(
                    name = courseName,
                    teacher = teacher,
                    weeksString = weeks.orEmpty(),
                    classroom = classroom,
                    dayOfWeek = dayOfWeek,
                    sections = sections,
                ),
            )
            reset()
        }

        val nodeSize = div.childNodeSize()

        for (nodeIndex in 0..<nodeSize) {
            when (val node = div.childNode(nodeIndex)) {
                is TextNode -> {
                    val text = node.text().trim()
                    if (text.isEmpty()) continue
                    // 多门课分割线
                    if (text.all { it == '-' }) {
                        flush()
                        continue
                    }
                    // 节次：[03-04]节
                    if (text.startsWith("[") && text.endsWith("]节")) {
                        val raw = text.substring(1, text.length - 2) // 去掉 '[' 和 "]节"
                        sections = raw.parseSections()
                        continue
                    }
                    // 课程名：段内第一个非空、非节次的 TextNode
                    if (name == null) {
                        name = text
                    }
                }

                is Element -> for (font in node.getElementsByTag("font")) {
                    val value = font.text().trim().ifEmpty { null }
                    when (font.attr("title")) {
                        "老师" -> teacher = value
                        "周次(节次)" -> weeks = value.orEmpty()
                        "教室" -> classroom = value
                    }
                }
            }
        }

        // 最后一门课
        flush()
    }
}
