@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package com.chow.pomegranate.i18n

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalDensity
import com.chow.pomegranate.Res
import com.chow.pomegranate.data.local.PreferenceKeys
import com.chow.pomegranate.language_english
import com.chow.pomegranate.language_simplified_chinese
import com.chow.pomegranate.language_traditional_chinese
import com.chow.pomegranate.repository.AppPreferenceRepository
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import org.jetbrains.compose.resources.ComposeEnvironment
import org.jetbrains.compose.resources.DensityQualifier
import org.jetbrains.compose.resources.InternalResourceApi
import org.jetbrains.compose.resources.LanguageQualifier
import org.jetbrains.compose.resources.LocalComposeEnvironment
import org.jetbrains.compose.resources.RegionQualifier
import org.jetbrains.compose.resources.ResourceEnvironment
import org.jetbrains.compose.resources.ScriptQualifier
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.ThemeQualifier
import org.jetbrains.compose.resources.getString
import org.koin.core.annotation.Single

internal enum class AppLanguage(val tag: String, val title: StringResource) {
    SimplifiedChinese("zh-Hans", Res.string.language_simplified_chinese),
    TraditionalChinese("zh-Hant", Res.string.language_traditional_chinese),
    English("en", Res.string.language_english),
}

@Single
internal class AppLanguageSettings(private val preferences: AppPreferenceRepository) {
    val language = preferences.observe(PreferenceKeys.APP_LANGUAGE)
        .map { tag ->
            AppLanguage.entries.firstOrNull { it.tag == tag } ?: AppLanguage.SimplifiedChinese
        }
        .distinctUntilChanged()

    suspend fun set(language: AppLanguage) =
        preferences.set(PreferenceKeys.APP_LANGUAGE, language.tag)
}

internal val LocalAppLanguage = staticCompositionLocalOf { AppLanguage.SimplifiedChinese }

// Compose currently keeps its environment provider internal. Scope the language to this
// composition so switching it cannot change server requests, parsers, or process-wide locales.
@Composable
internal fun ProvideAppLanguage(language: AppLanguage, content: @Composable () -> Unit) {
    val environment = remember(language) {
        object : ComposeEnvironment {
            @Composable
            override fun rememberEnvironment(): ResourceEnvironment {
                val density = LocalDensity.current.density
                val dark = isSystemInDarkTheme()
                return remember(language, dark, density) { language.environment(dark, density) }
            }
        }
    }
    CompositionLocalProvider(
        LocalComposeEnvironment provides environment,
        LocalAppLanguage provides language,
        content = content
    )
}

internal suspend fun AppLanguage.text(resource: StringResource, vararg args: Any): String =
    getString(environment(), resource, *args)

@OptIn(InternalResourceApi::class)
private fun AppLanguage.environment(dark: Boolean = false, density: Float = 1f) =
    ResourceEnvironment(
        LanguageQualifier(tag.substringBefore('-')),
        ScriptQualifier(tag.substringAfter('-', "")),
        RegionQualifier(if (this == AppLanguage.TraditionalChinese) "TW" else ""),
        ThemeQualifier.selectByValue(dark),
        DensityQualifier.selectByDensity(density),
    )
