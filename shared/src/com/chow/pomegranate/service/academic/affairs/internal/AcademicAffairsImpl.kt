package com.chow.pomegranate.service.academic.affairs.internal

import com.chow.pomegranate.service.academic.affairs.api.AcademicAffairs
import com.chow.pomegranate.session.SessionExpiredException
import io.ktor.client.HttpClient
import kotlinx.coroutines.flow.StateFlow

/**
 * 教务系统实现。
 */
internal class AcademicAffairsImpl(
    httpClient: HttpClient,
    userId: StateFlow<String?>,
    override val auth: AcademicAffairs.Auth,
) : AcademicAffairs {

    override val enrollment: AcademicAffairs.Enrollment = EnrollmentImpl(
        httpClient,
        userId = userId,
    )

    override val academic: AcademicAffairs.Academic = AcademicImpl(
        httpClient,
        userId = userId,
    )

    override val courseSystem: AcademicAffairs.CourseSystem = CourseSystemImpl(
        httpClient,
        userId = userId,
    )
}

internal fun StateFlow<String?>.requireAcademicUserId(): String =
    value?.takeIf { it.isNotBlank() } ?: throw SessionExpiredException()