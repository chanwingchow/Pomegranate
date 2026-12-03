package com.chow.pomegranate.ui.screen.main.timetable

import com.chow.pomegranate.service.academic.affairs.model.TimetableCourse
import kotlinx.datetime.DayOfWeek

/** 课表行数：每两节一行，完整覆盖 12 节。 */
internal const val TIMETABLE_ROW_COUNT = 6

/** 周次上限，第 0 周表示开学前一周。 */
internal const val TIMETABLE_MAX_WEEK = com.chow.pomegranate.repository.MAX_ACADEMIC_WEEK + 1

/** 每行包含的节数。 */
private const val SECTIONS_PER_ROW = 2

/**
 * 课表展示模型。
 *
 * 把 [TimetableCourse] 按"星期 + 行"归位，便于网格直接渲染。
 *
 * @property courses 课程，键为行下标，值为该行 7 天的课程
 */
class TimetableDisplay(
    val courses: Map<Int, Map<DayOfWeek, List<TimetableCourse>>>,
) {
    /** 返回第 [row] 行 [dayOfWeek] 的课程。 */
    fun coursesAt(
        row: Int,
        dayOfWeek: DayOfWeek,
    ): List<TimetableCourse> = courses[row]?.get(dayOfWeek).orEmpty()

    companion object {
        /**
         * 由 [courses] 构建展示模型。
         *
         * @param week 当前周次（第 0 周为开学前一周），课程会按上课周次过滤
         */
        fun of(
            courses: List<TimetableCourse>,
            week: Int = 1,
            includeOtherWeeks: Boolean = false,
        ): TimetableDisplay {
            val grouped = mutableMapOf<Int, MutableMap<DayOfWeek, MutableList<TimetableCourse>>>()

            courses.forEach { course ->
                // 按选中周次过滤，避免显示整学期的课
                if (!includeOtherWeeks && !course.isInWeek(week)) return@forEach

                // 单节课和跨多个时间段的课都保留，落在覆盖的每一行。
                course.sections.filter { it in 1..TIMETABLE_ROW_COUNT * SECTIONS_PER_ROW }
                    .map { (it - 1) / SECTIONS_PER_ROW }.distinct().forEach { row ->
                        grouped.getOrPut(row) { mutableMapOf() }
                            .getOrPut(course.dayOfWeek) { mutableListOf() }.add(course)
                    }
            }

            return TimetableDisplay(grouped)
        }
    }
}

/**
 * 判断课程是否在 [week] 周上课。
 *
 * 参与计算的周次：第 0 周表示开学前一周，与设置页的周次含义保持一致。
 */
internal fun TimetableCourse.isInWeek(week: Int): Boolean {
    val ranges = parseWeekRanges(weeksString)
    return ranges.isEmpty() || ranges.any { week in it }
}

/** 单双周。 */
internal enum class Parity {
    /** 单周 */
    Odd,

    /** 双周 */
    Even,
}

/**
 * 周次解析结果。
 *
 * @property range 周次范围
 * @property parity 单双周限制，`null` 表示每周都上
 */
internal data class WeeksRange(
    val range: IntRange,
    private val parity: Parity?,
) {
    operator fun contains(week: Int): Boolean = week in range && when (parity) {
        Parity.Odd -> week % 2 == 1
        Parity.Even -> week % 2 == 0
        null -> true
    }
}

private val weekSeparators = Regex("""[,，、;；]""")
private const val WEEK_RANGE_SEPARATOR = "[-－–—−~～至到]"
private const val SECTION_NUMBERS = """\s*\d+(?:\s*$WEEK_RANGE_SEPARATOR\s*\d+)*\s*"""
private val weekRangePattern = Regex(
    """(?:第\s*)?(\d+)(?:\s*$WEEK_RANGE_SEPARATOR\s*(?:第\s*)?(\d+))?\s*周?\s*[(（]?\s*([单双])?\s*周?\s*[)）]?""",
)
private val trailingSections = Regex(
    """(?:[\[【]${SECTION_NUMBERS}[\]】]\s*节|[(（]${SECTION_NUMBERS}节\s*[)）])$""",
)

/**
 * 解析教务系统的周次列表，例如 `1-8(周)`、`2,9-15(单)` 或 `1-7周(单)，10-16周(双)`。
 *
 * 每段独立计算单双周。没有可识别的周次时保留课程，避免遗漏缺少周次信息的课次。
 */
internal fun parseWeekRanges(weeksString: String): List<WeeksRange> {
    val normalized = buildString(weeksString.length) {
        for (char in weeksString) {
            append(when (char) {
                in '０'..'９' -> '0' + (char - '０')
                '\u00a0', '\u3000' -> ' '
                else -> char
            })
        }
    }
    return normalized.split(weekSeparators).mapNotNull { part ->
        val weekText = part.trim().replace(trailingSections, "").trimEnd()
        val match = weekRangePattern.matchEntire(weekText.trimStart('(', '（').trimStart())
            ?: return@mapNotNull null
        val (first, last, parity) = match.destructured
        val start = first.toIntOrNull() ?: return@mapNotNull null
        val end = last.ifEmpty { first }.toIntOrNull() ?: return@mapNotNull null
        val range = start..end
        range.takeIf { start > 0 && !it.isEmpty() }?.let { WeeksRange(it, parity.toParity()) }
    }
}

/** 把单双周文本转换为枚举。 */
private fun String.toParity(): Parity? = when (this) {
    "单" -> Parity.Odd
    "双" -> Parity.Even
    else -> null
}
