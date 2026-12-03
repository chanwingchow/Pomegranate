package com.chow.pomegranate.repository

import com.chow.pomegranate.service.academic.affairs.api.AcademicAffairs
import com.chow.pomegranate.service.academic.affairs.model.CourseTranscript
import com.chow.pomegranate.service.academic.affairs.model.LevelTranscript
import org.koin.core.annotation.Single

/** 成绩数据仓库。 */
@Single
class TranscriptRepository(
    private val academicAffairs: AcademicAffairs,
) {
    suspend fun getCourseTranscript(): CourseTranscript =
        academicAffairs.enrollment.getCourseTranscript()

    suspend fun getLevelTranscript(): LevelTranscript =
        academicAffairs.enrollment.getLevelTranscript()
}
