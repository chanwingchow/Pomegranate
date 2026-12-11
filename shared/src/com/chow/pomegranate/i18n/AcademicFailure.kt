package com.chow.pomegranate.i18n

import org.jetbrains.compose.resources.StringResource

internal open class AcademicStateException(
    val resource: StringResource,
    message: String? = null,
) : IllegalStateException(message)

internal fun checkAcademicState(condition: Boolean, resource: StringResource) {
    if (!condition) throw AcademicStateException(resource)
}

internal class AcademicInputException(
    val resource: StringResource,
    vararg val arguments: String,
) : IllegalArgumentException()

internal suspend fun AppLanguage.academicError(error: Throwable, fallback: StringResource): String =
    when (error) {
        is AcademicInputException -> text(error.resource, *error.arguments)
        is AcademicStateException -> error.message ?: text(error.resource)
        else -> error.loginMessageResource?.let { text(it) } ?: error.message?.takeIf { it.isNotBlank() } ?: text(fallback)
    }
