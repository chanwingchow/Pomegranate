package com.chow.pomegranate.i18n

import com.chow.pomegranate.Res
import com.chow.pomegranate.app_language
import com.chow.pomegranate.academic_alert_refresh_failed
import com.chow.pomegranate.numeric_full_date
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
