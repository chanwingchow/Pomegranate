package com.chow.pomegranate.service.academic.affairs.internal.parser

import com.chow.pomegranate.service.academic.affairs.model.CourseExam
import com.chow.pomegranate.service.academic.affairs.model.ExamSchedule
import com.chow.pomegranate.service.foundation.Campus
import com.chow.pomegranate.service.foundation.Semester
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalDateTime.Companion.Format
import kotlinx.datetime.format.char

/**
 * 考试安排解析器。
 */
internal object ExamScheduleParser {
    private val dateTimeFormat by lazy {
        // yyyy-MM-dd HH:mm
        Format {
            year(); char('-')
            monthNumber(); char('-')
            day(); char(' ')
            hour(); char(':')
            minute()
        }
    }

    /**
     * 解析 [html] 为 [ExamSchedule]。
     *
     * @param html HTML
     * @param userId 学号
     * @param semester 学期
     */
    suspend fun parse(
        html: String,
        userId: String,
        semester: Semester,
    ): ExamSchedule = withContext(Dispatchers.Default) {
        val tbody = requireTableBody(html, "dataList")

        // 考试
        val exams = mutableListOf<CourseExam>()

        // 表头可能在 thead 或 tbody。跳过「暂无数据」等合并行和缺列的记录。
        for (tr in tbody.children()) {
            if (tr.childrenSize() < 6) continue
            val timeRange = tr.child(3).text().split('~', '～', limit = 2)
            if (timeRange.size < 2) continue

            val startTime = parseExamTimeOrNull(timeRange[0]) ?: continue
            val endTime = parseExamTimeOrNull(timeRange[1]) ?: continue

            val exam = CourseExam(
                courseId = tr.child(1).text(),
                courseName = tr.child(2).text(),
                startTime = startTime,
                endTime = endTime,
                // 校区文案不认识时按广州校区兜底，不再让整页解析失败
                campus = if (tr.child(4).text().trim() == "佛山校区") {
                    Campus.Foshan
                } else {
                    Campus.Canton
                },
                classroom = tr.child(5).text(),
            )

            exams.add(exam)
        }

        return@withContext ExamSchedule(
            userId = userId,
            semester = semester,
            exams = exams,
        )
    }

    /** 解析考试时间，格式不符时返回 `null` 交由调用方跳过该行。 */
    private fun parseExamTimeOrNull(text: String): LocalDateTime? =
        runCatching { LocalDateTime.parse(text.trim(), dateTimeFormat) }.getOrNull()
}