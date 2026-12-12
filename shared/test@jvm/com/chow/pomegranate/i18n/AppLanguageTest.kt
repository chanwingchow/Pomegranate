package com.chow.pomegranate.i18n

import com.chow.pomegranate.Res
import com.chow.pomegranate.app_language
import com.chow.pomegranate.academic_alert_refresh_failed
import com.chow.pomegranate.audit_course_badge
import com.chow.pomegranate.course_selection
import com.chow.pomegranate.numeric_full_date
import com.chow.pomegranate.refresh
import com.chow.pomegranate.selection_course_badge
import com.chow.pomegranate.selection_timetable_refresh_hint
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class AppLanguageTest {
    @Test
    fun selectsBothTranslationsAndPreservesTheSimplifiedDefault() = runTest {
        assertEquals("语言", AppLanguage.SimplifiedChinese.text(Res.string.app_language))
        assertEquals("語言", AppLanguage.TraditionalChinese.text(Res.string.app_language))
        assertEquals("Language", AppLanguage.English.text(Res.string.app_language))
        assertNotEquals(
            AppLanguage.SimplifiedChinese.text(Res.string.academic_alert_refresh_failed),
            AppLanguage.TraditionalChinese.text(Res.string.academic_alert_refresh_failed),
        )
    }

    @Test
    fun selectionHintUsesLocalizedModuleAndButtonNames() = runTest {
        val messages = mapOf(
            AppLanguage.SimplifiedChinese to "请在「选课系统」中点击「刷新」，同步已选课程。",
            AppLanguage.TraditionalChinese to "請在「選課系統」中點選「重新整理」，同步已選課程。",
            AppLanguage.English to "Tap Refresh in Course registration to sync your registered courses.",
        )
        for ((language, message) in messages) {
            assertEquals(
                message,
                language.text(
                    Res.string.selection_timetable_refresh_hint,
                    language.text(Res.string.course_selection),
                    language.text(Res.string.refresh),
                ),
            )
            assertEquals(1, language.text(Res.string.selection_course_badge).length)
            assertEquals(1, language.text(Res.string.audit_course_badge).length)
        }
    }

    @Test
    fun EnglishDateFormatCanReorderArguments() = runTest {
        assertEquals(
            "2026年11月29日",
            AppLanguage.SimplifiedChinese.text(Res.string.numeric_full_date, 2026, 11, 29)
        )
        assertEquals(
            "11/29/2026",
            AppLanguage.English.text(Res.string.numeric_full_date, 2026, 11, 29)
        )
    }
}
