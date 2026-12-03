package com.chow.pomegranate.service.academic.affairs.model
import kotlinx.serialization.Serializable

/**
 * 培养方案。
 *
 * @property userId 学号
 * @property html 培养方案 HTML
 */
@Serializable
data class AcademicProgram(
    val userId: String,
    val html: String,
)