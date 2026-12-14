package com.chow.pomegranate.repository

import com.chow.pomegranate.service.academic.affairs.model.CourseTimetable
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

internal const val MAX_SCHOOL_FILE_BYTES = 16 * 1024 * 1024

@Serializable
private data class SchoolTimetableFile(val version: Int, val schoolTimetable: CourseTimetable)

private fun CourseTimetable.validateForTransfer() {
    require(semester.year in 1000..9998 && courses.isNotEmpty())
    require(courses.all { course ->
        course.name.isNotBlank() && !course.isAudited && !course.isFromSelection &&
            course.sections.all { it in 1..99 }
    })
}

internal fun CourseTimetable.exportSchoolFile(): ByteArray {
    validateForTransfer()
    return Json.encodeToString(SchoolTimetableFile(1, this)).encodeToByteArray().also {
        require(it.size <= MAX_SCHOOL_FILE_BYTES)
    }
}

internal fun decodeSchoolFile(bytes: ByteArray): CourseTimetable {
    require(bytes.size <= MAX_SCHOOL_FILE_BYTES)
    val file = Json.decodeFromString<SchoolTimetableFile>(bytes.decodeToString(throwOnInvalidSequence = true))
    require(file.version == 1)
    return file.schoolTimetable.also { it.validateForTransfer() }
}
