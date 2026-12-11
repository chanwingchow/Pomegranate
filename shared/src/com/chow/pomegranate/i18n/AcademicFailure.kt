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
