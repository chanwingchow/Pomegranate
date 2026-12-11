package com.chow.pomegranate.ui.screen.exam

import com.chow.pomegranate.Res
import com.chow.pomegranate.exam_days
import com.chow.pomegranate.exam_days_hours
import com.chow.pomegranate.exam_ends_in
import com.chow.pomegranate.exam_hours
import com.chow.pomegranate.exam_hours_minutes
import com.chow.pomegranate.exam_minutes
import com.chow.pomegranate.exam_starts_in
import org.jetbrains.compose.resources.StringResource
import com.chow.pomegranate.service.academic.affairs.model.CourseExam
import kotlin.time.Duration.Companion.minutes
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant

internal val examZone = TimeZone.of("Asia/Shanghai")

internal class ExamCountdownText(
    val label: StringResource,
    val duration: StringResource,
    vararg val values: Any,
)

/** 与页面的整分钟刷新对齐。开考前倒数到开始，开考后倒数到结束。 */
internal fun CourseExam.countdownAt(now: LocalDateTime): ExamCountdownText? {
    if (now >= endTime) return null
    val upcoming = now < startTime
    val target = if (upcoming) startTime else endTime
    val remaining = target.toInstant(examZone) - now.toInstant(examZone)
    val minutes = remaining.inWholeMinutes
    val rounded = if (remaining > minutes.minutes) minutes + 1 else minutes
    val days = (rounded / 1440).toInt()
    val hours = (rounded / 60 % 24).toInt()
    val mins = (rounded % 60).toInt()
    val label = if (upcoming) Res.string.exam_starts_in else Res.string.exam_ends_in
    return when {
        days > 0 && hours > 0 -> ExamCountdownText(label, Res.string.exam_days_hours, days, hours)
        days > 0 -> ExamCountdownText(label, Res.string.exam_days, days)
        hours > 0 && mins > 0 -> ExamCountdownText(label, Res.string.exam_hours_minutes, hours, mins)
        hours > 0 -> ExamCountdownText(label, Res.string.exam_hours, hours)
        else -> ExamCountdownText(label, Res.string.exam_minutes, mins)
    }
}
