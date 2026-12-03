package com.chow.pomegranate.service.academic.affairs.model

import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

/**
 * 等级成绩。
 *
 * @property userId 学号
 * @property items 等级成绩项
 */
@Serializable
data class LevelTranscript(
    val userId: String,
    val items: List<LevelGrade>,
)

/**
 * 等级成绩项。
 *
 * @property name 考试名称
 * @property score 成绩
 * @property date 考试时间
 */
@Serializable
data class LevelGrade(
    val name: String,
    val score: String,
    val date: LocalDate,
)