package com.chow.pomegranate.ui.screen.main.timetable

import com.chow.pomegranate.service.academic.affairs.model.TimetableCourse
import com.chow.pomegranate.service.academic.affairs.model.parseWeekRanges
import kotlinx.datetime.DayOfWeek

/** 课表行数：每两节一行，完整覆盖 12 节。 */
internal const val TIMETABLE_ROW_COUNT = 6

/** 周次上限，第 0 周表示开学前一周。 */
internal const val TIMETABLE_MAX_WEEK = com.chow.pomegranate.repository.MAX_ACADEMIC_WEEK + 1

/** 每行包含的节数。 */
private const val SECTIONS_PER_ROW = 2

/** 起止节次均从 1 开始，包含最后一节。 */
internal data class TimetableBlock(val first: Int, val last: Int, val courses: List<TimetableCourse>)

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

    /** 只合并课程完全相同的连续节次，避免半格课和另一半的课被当成冲突。 */
    internal fun blocksFor(day: DayOfWeek, week: Int): List<TimetableBlock> {
        val blocks = mutableListOf<TimetableBlock>()
        for (row in 0 until TIMETABLE_ROW_COUNT) {
            val items = coursesAt(row, day).sortedBy { !it.isInWeek(week) }
            if (items.isEmpty()) continue
            for (period in 1..SECTIONS_PER_ROW) {
                val section = row * SECTIONS_PER_ROW + period
                val active = items.filter { section in it.sections }
                if (active.isEmpty()) continue
                val previous = blocks.lastOrNull()
                if (previous != null && previous.last + 1 == section && previous.courses == active) {
                    blocks[blocks.lastIndex] = previous.copy(last = section)
                } else {
                    blocks += TimetableBlock(section, section, active)
                }
            }
        }
        return blocks
    }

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
