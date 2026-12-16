package com.chow.pomegranate.repository

import com.chow.pomegranate.data.local.PreferenceKeys
import com.chow.pomegranate.service.academic.affairs.api.AcademicAffairs
import com.chow.pomegranate.service.academic.affairs.model.ExamSchedule
import com.chow.pomegranate.service.foundation.Semester
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.koin.core.annotation.Single

/** 考试安排数据仓库。 */
@Single
class ExamRepository(
    private val academicAffairs: AcademicAffairs,
) {
    /**
     * 返回 [semester] 的考试安排。
     *
     * @param semester 学期，默认为当前学期
     */
    suspend fun getExamSchedule(semester: Semester = Semester.now()): ExamSchedule {
        return academicAffairs.enrollment.getExamSchedule(semester)
    }
}

interface ExamDisplayPreferences {
    val autoMatch: Flow<Boolean>
    suspend fun setAutoMatch(enabled: Boolean)

    val showImportsWithOfficial: Flow<Boolean>
    suspend fun setShowImportsWithOfficial(enabled: Boolean)
}

@Single(binds = [ExamDisplayPreferences::class])
class SavedExamDisplayPreferences(private val preferences: AppPreferenceRepository) : ExamDisplayPreferences {
    override val autoMatch = preferences.observe(PreferenceKeys.EXAM_AUTO_MATCH).map { it != "false" }

    override suspend fun setAutoMatch(enabled: Boolean) {
        preferences.set(PreferenceKeys.EXAM_AUTO_MATCH, enabled.toString())
    }

    override val showImportsWithOfficial = preferences.observe(PreferenceKeys.EXAM_SHOW_IMPORTS_WITH_OFFICIAL)
        .map { it == "true" }

    override suspend fun setShowImportsWithOfficial(enabled: Boolean) {
        preferences.set(PreferenceKeys.EXAM_SHOW_IMPORTS_WITH_OFFICIAL, enabled.toString())
    }
}
