package com.chow.pomegranate.ui.screen.exam

import androidx.compose.runtime.*
import com.chow.pomegranate.repository.CetExamRepository
import com.chow.pomegranate.service.cet.model.CetExam
import com.chow.pomegranate.service.foundation.Semester
import com.chow.pomegranate.utils.runSuspendCatching
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.Month
import org.koin.compose.koinInject

internal enum class ExamCet(
    val start: LocalTime? = null,
    val end: LocalTime? = null,
    val language: String? = null,
    val code: String? = null,
) {
    Written4(LocalTime(9, 0), LocalTime(11, 20)),
    Written6(LocalTime(15, 0), LocalTime(17, 25)),
    Speaking4,
    Speaking6,
    Japanese4(LocalTime(9, 0), LocalTime(11, 10), "日语", "cjt4"),
    Japanese6(LocalTime(15, 0), LocalTime(17, 10), "日语", "cjt6"),
    German4(LocalTime(9, 0), LocalTime(11, 10), "德语", "phd4"),
    German6(LocalTime(15, 0), LocalTime(17, 10), "德语", "phd6"),
    Russian4(LocalTime(9, 0), LocalTime(11, 10), "俄语", "crt4"),
    Russian6(LocalTime(15, 0), LocalTime(17, 10), "俄语", "crt6"),
    French4(LocalTime(9, 0), LocalTime(11, 10), "法语", "tfu4");

    fun date(schedule: CetExam, term: Semester): LocalDate? = when (this) {
        Written4, Japanese4, German4, Russian4, French4 -> schedule.cet4Written
        Written6, Japanese6, German6, Russian6 -> schedule.cet6Written
        Speaking4 -> schedule.cet4Speaking
        Speaking6 -> schedule.cet6Speaking
    }.takeIf { item ->
        Semester.at(item.date) == term && (language == null ||
            (item.date.month == Month.JUNE && (language in item.languages || (code != null && item.languages.contains(code, true)))))
    }?.date
}

private val separators = Regex("""[\s()（）\-－–]+""")
internal fun cetName(name: String) = name.lowercase().replace(separators, "")

private val cetPattern = Regex("""(?:cet(set)?([46])|(?:全国)?(?:大学)?(?:英语)?([四六46])级)(?:考试)?(口语|口试|笔试)?(?:考试)?""")

internal fun matchExamCet(name: String): ExamCet? {
    val text = cetName(name)
    val subject = text.removePrefix("全国").removePrefix("大学").removeSuffix("考试")
        .removeSuffix("笔试").removeSuffix("考试")
    ExamCet.entries.firstOrNull { exam ->
        val code = exam.code ?: return@firstOrNull false
        val level = if (code.last() == '4') "四" else "六"
        subject == code || subject == "${exam.language}${level}级" || subject == "${exam.language}${code.last()}级"
    }?.let { return it }
    val (set, digit, level, kind) = cetPattern.matchEntire(text)?.destructured ?: return null
    val four = digit == "4" || level == "四" || level == "4"
    val oral = set.isNotEmpty() || kind == "口语" || kind == "口试"
    return when {
        oral -> if (four) ExamCet.Speaking4 else ExamCet.Speaking6
        four -> ExamCet.Written4
        else -> ExamCet.Written6
    }
}

@Composable
internal fun cetDate(kind: ExamCet, term: Semester): LocalDate? {
    val repository = koinInject<CetExamRepository>()
    val schedule by produceState<CetExam?>(null, term) {
        val saved = repository.readSavedExam()?.exam
        value = saved?.takeIf { Semester.at(it.cet4Written.date) == term }
            ?: runSuspendCatching { repository.getCetExam() }.getOrNull()
    }
    return schedule?.let { kind.date(it, term) }
}
