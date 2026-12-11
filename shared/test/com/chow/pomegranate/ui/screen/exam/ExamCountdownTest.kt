package com.chow.pomegranate.ui.screen.exam

import com.chow.pomegranate.i18n.AppLanguage
import com.chow.pomegranate.i18n.text
import kotlinx.coroutines.test.runTest
import com.chow.pomegranate.service.academic.affairs.model.CourseExam
import com.chow.pomegranate.service.foundation.Campus
import kotlinx.datetime.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ExamCountdownTest {
    private val exam = CourseExam(
        "A", "高数", LocalDateTime(2026, 1, 1, 9, 0), LocalDateTime(2026, 1, 1, 10, 20),
        Campus.Canton, "101",
    )

    private suspend fun CourseExam.countdownAt(now: LocalDateTime, language: AppLanguage) =
        countdownAt(now)?.let { language.text(it.label, language.text(it.duration, *it.values)) }

    @Test
    fun switchesTargetsAndNeverShowsZeroMinutes() = runTest {
        suspend fun at(hour: Int, minute: Int, second: Int = 0) =
            exam.countdownAt(LocalDateTime(2026, 1, 1, hour, minute, second), AppLanguage.SimplifiedChinese)

        assertEquals("1小时20分钟后开考", at(7, 40))
        assertEquals("15分钟后开考", at(8, 45, 30))
        assertEquals("1分钟后开考", at(8, 59, 59))
        assertEquals("1小时20分钟后结束", at(9, 0))
        assertEquals("1分钟后结束", at(10, 19, 23))
        assertNull(at(10, 20))
        assertNull(at(11, 0))
    }

    @Test
    fun usesAppLanguageAndKeepsDaysAcrossYears() = runTest {
        val now = LocalDateTime(2025, 12, 22, 8, 0)
        assertEquals("Starts in 10d", exam.countdownAt(LocalDateTime(2025, 12, 22, 9, 0), AppLanguage.English))
        assertEquals("Starts in 1h", exam.countdownAt(LocalDateTime(2026, 1, 1, 8, 0), AppLanguage.English))
        assertEquals("Starts in 10d 1h", exam.countdownAt(now, AppLanguage.English))
        assertEquals("10天1小時後開考", exam.countdownAt(now, AppLanguage.TraditionalChinese))
        assertEquals("Ends in 5 min", exam.countdownAt(LocalDateTime(2026, 1, 1, 10, 15), AppLanguage.English))
    }
}
