package com.chow.pomegranate.ui.screen.transcript

import androidx.compose.runtime.Composable
import com.chow.pomegranate.Res
import com.chow.pomegranate.not_passed
import com.chow.pomegranate.transcript_course_retake
import com.chow.pomegranate.transcript_deferred_exam
import com.chow.pomegranate.transcript_elective
import com.chow.pomegranate.transcript_grade_absent
import com.chow.pomegranate.transcript_grade_average
import com.chow.pomegranate.transcript_grade_average_short
import com.chow.pomegranate.transcript_grade_cheating
import com.chow.pomegranate.transcript_grade_excellent
import com.chow.pomegranate.transcript_grade_excellent_short
import com.chow.pomegranate.transcript_grade_good
import com.chow.pomegranate.transcript_grade_good_short
import com.chow.pomegranate.transcript_grade_pass
import com.chow.pomegranate.transcript_grade_passed
import com.chow.pomegranate.transcript_grade_pending
import com.chow.pomegranate.transcript_grade_qualified
import com.chow.pomegranate.transcript_grade_unqualified
import com.chow.pomegranate.transcript_makeup_exam
import com.chow.pomegranate.transcript_regular_exam
import com.chow.pomegranate.transcript_required
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun transcriptLabel(value: String): String {
    val resource = when (value) {
        "正常考试" -> Res.string.transcript_regular_exam
        "补考" -> Res.string.transcript_makeup_exam
        "重修" -> Res.string.transcript_course_retake
        "缓考" -> Res.string.transcript_deferred_exam
        "必修" -> Res.string.transcript_required
        "选修" -> Res.string.transcript_elective
        "优" -> Res.string.transcript_grade_excellent_short
        "优秀" -> Res.string.transcript_grade_excellent
        "良" -> Res.string.transcript_grade_good_short
        "良好" -> Res.string.transcript_grade_good
        "中" -> Res.string.transcript_grade_average_short
        "中等" -> Res.string.transcript_grade_average
        "及格" -> Res.string.transcript_grade_pass
        "合格" -> Res.string.transcript_grade_qualified
        "不合格" -> Res.string.transcript_grade_unqualified
        "通过" -> Res.string.transcript_grade_passed
        "未通过", "不通过" -> Res.string.not_passed
        "缺考" -> Res.string.transcript_grade_absent
        "作弊" -> Res.string.transcript_grade_cheating
        "待录入" -> Res.string.transcript_grade_pending
        else -> return value
    }
    return stringResource(resource)
}

@Composable
internal fun courseGradeSummary(semester: String, examCategory: String): String =
    if (examCategory.isBlank()) semester else "$semester · ${transcriptLabel(examCategory)}"

@Composable
internal fun localizedCourseGradeSummary(summary: String): String = courseGradeSummary(
    summary.substringBefore(" · "),
    summary.substringAfter(" · ", missingDelimiterValue = ""),
)
