package com.chow.pomegranate.repository

import com.chow.pomegranate.service.cet.api.CET
import com.chow.pomegranate.service.cet.model.CetExam
import com.chow.pomegranate.utils.runSuspendCatching
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.koin.core.annotation.Singleton
import kotlin.time.Clock

@Serializable
internal data class SavedCetExam(val exam: CetExam, val syncedAtMillis: Long)

/**
 * [CetExam] 存储库。
 *
 * @property cet CET
 */
@Singleton
class CetExamRepository(
    private val cet: CET,
    private val preferences: AppPreferenceRepository,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val refreshMutex = Mutex()

    internal suspend fun readSavedExam(): SavedCetExam? = runSuspendCatching {
        preferences.get(cacheKey)?.let { json.decodeFromString<SavedCetExam>(it) }
    }.getOrNull()

    /** 获取最新公开考试安排，并替换本机保存的记录。 */
    suspend fun getCetExam(): CetExam = refreshMutex.withLock {
        val exam = cet.getExamSchedule()
        val snapshot = SavedCetExam(exam, Clock.System.now().toEpochMilliseconds())
        runSuspendCatching { preferences.set(cacheKey, json.encodeToString(snapshot)) }
        exam
    }

    /**
     * 返回 CET 考试安排 PDF 内容。
     */
    suspend fun getCetExamPdf(urlString: String): ByteArray {
        return cet.getExamSchedulePdf(urlString)
    }

    private companion object {
        const val cacheKey = "public_cet_exam_schedule"
    }
}
