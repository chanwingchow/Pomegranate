package com.chow.pomegranate.ui.screen.feature

import com.chow.pomegranate.repository.AcademicFeature
import com.chow.pomegranate.repository.AcademicFeatureItem
import com.chow.pomegranate.repository.ClassroomReplacements
import com.chow.pomegranate.repository.FeatureDataModel
import com.chow.pomegranate.repository.StudyGroup
import com.chow.pomegranate.ui.component.StudyRecord
import com.chow.pomegranate.ui.component.classroomFieldLabels

/** Features whose API response can contain enough records to merit local lookup. */
internal val AcademicFeature.supportsLocalSearch: Boolean
    get() = this in setOf(
        AcademicFeature.CourseTimetable,
        AcademicFeature.AcademicPlan,
    )

/**
 * 是否需要展示搜索框。
 *
 * 分页功能的关键词直接上送服务端，一次全量返回的功能在本地过滤。
 */
internal val AcademicFeature.isSearchable: Boolean
    get() = supportsLocalSearch || dataModel == FeatureDataModel.Paged

/** Searches all fields already returned by the API, without issuing another request. */
internal fun List<AcademicFeatureItem>.filterByKeyword(keyword: String): List<AcademicFeatureItem> {
    val normalized = keyword.trim()
    if (normalized.isEmpty()) return this
    return filter { item ->
        sequenceOf(item.title, item.supportingText)
            .plus(item.details.asSequence().flatMap { sequenceOf(it.first, it.second) })
            .any { it.contains(normalized, ignoreCase = true) }
    }
}

internal fun List<StudyGroup>.academicPlanRecords(page: Int): List<StudyRecord> {
    if (size <= 1) return getOrNull(page)?.records.orEmpty()
    if (page > 0) return getOrNull(page - 1)?.records.orEmpty()
    return flatMap { group ->
        group.records.map { record ->
            val supporting = listOf(group.title, record.supporting)
                .filter(String::isNotBlank).joinToString(" · ")
            record.copy(supporting = supporting)
        }
    }
}

internal fun StudyRecord.matchesStudyKeyword(keyword: String, classroomRules: ClassroomReplacements): Boolean =
    sequenceOf(title, subtitle, supporting)
        .plus(detail.sections.asSequence().flatMap { it.fields }.flatMap { field ->
            if (field.label in classroomFieldLabels) sequenceOf(field.value, classroomRules.format(field.value))
            else sequenceOf(field.value)
        })
        .any { it.contains(keyword, ignoreCase = true) }
