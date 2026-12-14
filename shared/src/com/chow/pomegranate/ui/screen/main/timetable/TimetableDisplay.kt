package com.chow.pomegranate.ui.screen.main.timetable

import com.chow.pomegranate.repository.TimetableCourseCustomization
import com.chow.pomegranate.repository.lessonKey
import com.chow.pomegranate.service.academic.affairs.model.TimetableCourse
import com.chow.pomegranate.service.academic.affairs.model.sameTeachingWeeks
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

/** 卡片底色覆盖完整节次，标题和角标只占未被遮挡的部分。 */
internal data class TimetableLayer(
    val visible: TimetableBlock,
    val first: Int = visible.first,
    val last: Int = visible.last,
)

/**
 * 课表展示模型。
 *
 * 把 [TimetableCourse] 按"星期 + 行"归位，便于网格直接渲染。
 *
 * @property courses 课程，键为行下标，值为该行 7 天的课程
 */
class TimetableDisplay(
    val courses: Map<Int, Map<DayOfWeek, List<TimetableCourse>>>,
    internal val sources: Map<TimetableCourse, List<TimetableCourse>> = emptyMap(),
) {
    internal fun displayCustomizations(values: Map<String, TimetableCourseCustomization>): Map<String, TimetableCourseCustomization> {
        if (values.isEmpty() || sources.isEmpty()) return values
        return values.toMutableMap().apply {
            for ((course, parts) in sources) {
                val key = course.lessonKey()
                val value = values[parts.first().lessonKey()]
                if (value == null) remove(key) else put(key, value)
            }
        }
    }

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

    /** 重叠课程随节次变化时，前景课程仍只画一次。详情保留每门课的真实节次。 */
    internal fun cardsFor(day: DayOfWeek, week: Int): List<TimetableBlock> {
        val cards = mutableListOf<TimetableBlock>()
        for (block in blocksFor(day, week)) {
            val previous = cards.lastOrNull()
            if (previous != null && previous.last + 1 == block.first &&
                previous.courses.first() == block.courses.first()
            ) {
                cards[cards.lastIndex] = previous.copy(
                    last = block.last,
                    courses = (previous.courses + block.courses).distinct().sortedBy { !it.isInWeek(week) },
                )
            } else {
                cards += block
            }
        }
        return cards
    }

    /** 部分可见的非本周课排在底下，只沿连续节次延伸到本周课背后。 */
    internal fun layersFor(day: DayOfWeek, week: Int): List<TimetableLayer> {
        val cards = cardsFor(day, week)
        val (front, back) = cards.partition { it.courses.first().isInWeek(week) }
        if (front.isEmpty() || back.isEmpty()) return cards.map { TimetableLayer(it) }
        val occupied = front.flatMap { it.first..it.last }.toSet()
        val backgrounds = back.map { card ->
            val sections = card.courses.first().sections
            var first = card.first
            var last = card.last
            while (first - 1 in occupied && first - 1 in sections) first--
            while (last + 1 in occupied && last + 1 in sections) last++
            TimetableLayer(card, first, last)
        }
        return backgrounds + front.map { TimetableLayer(it) }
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
            customizations: Map<String, TimetableCourseCustomization> = emptyMap(),
        ): TimetableDisplay {
            val grouped = mutableMapOf<Int, MutableMap<DayOfWeek, MutableList<TimetableCourse>>>()

            val sources = mutableMapOf<TimetableCourse, List<TimetableCourse>>()
            mergeMeetings(courses, customizations, sources).forEach { course ->
                // 按选中周次过滤，避免显示整学期的课
                if (!includeOtherWeeks && !course.isInWeek(week)) return@forEach

                // 单节课和跨多个时间段的课都保留，落在覆盖的每一行。
                course.sections.filter { it in 1..TIMETABLE_ROW_COUNT * SECTIONS_PER_ROW }
                    .map { (it - 1) / SECTIONS_PER_ROW }.distinct().forEach { row ->
                        grouped.getOrPut(row) { mutableMapOf() }
                            .getOrPut(course.dayOfWeek) { mutableListOf() }.add(course)
                    }
            }

            return TimetableDisplay(grouped, sources)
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

/** 只拼接同一上课时段内的连续记录。保留输入顺序，避免改变冲突课程的显示优先级。 */
private fun mergeMeetings(
    courses: List<TimetableCourse>,
    customizations: Map<String, TimetableCourseCustomization>,
    sources: MutableMap<TimetableCourse, List<TimetableCourse>>,
): List<TimetableCourse> {
    val result = courses.toMutableList<TimetableCourse?>()
    val groups = courses.indices.filter { i ->
        val sections = courses[i].sections
        val start = sections.minOrNull() ?: return@filter false
        val end = sections.max()
        start >= 1 && end <= 12 && end - start + 1 == sections.size && (start - 1) / 4 == (end - 1) / 4
    }.groupBy { i ->
        val course = courses[i]
        val customization = if (customizations.isEmpty()) null else customizations[course.lessonKey()]
        val period = (course.sections.min() - 1) / 4
        Triple(course.copy(sections = emptySet(), weeksString = ""), period, customization)
    }
    for (group in groups.values) {
        if (group.size < 2) continue
        // 同一门课可能有交错排列的单双周记录，先按授课周次分开，再判断是否相邻。
        val byWeeks = mutableListOf<MutableList<Int>>()
        for (index in group.sortedBy { courses[it].sections.min() }) {
            val matching = byWeeks.firstOrNull {
                sameTeachingWeeks(courses[it.first()].weeksString, courses[index].weeksString)
            }
            if (matching == null) byWeeks.add(mutableListOf(index)) else matching.add(index)
        }
        for (ordered in byWeeks) {
            var start = 0
            for (end in 1..ordered.size) {
                if (end < ordered.size &&
                    courses[ordered[end - 1]].sections.max() + 1 == courses[ordered[end]].sections.min()
                ) continue
                val indices = ordered.subList(start, end)
                start = end
                if (indices.size < 2) continue
                val parts = indices.map { courses[it] }
                val merged = parts.first().copy(sections = parts.flatMap { it.sections }.toSet())
                if (merged in courses) continue
                indices.forEach { result[it] = null }
                result[indices.min()] = merged
                sources[merged] = parts
            }
        }
    }
    return result.filterNotNull()
}
