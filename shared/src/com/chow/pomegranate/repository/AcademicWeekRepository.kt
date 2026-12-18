package com.chow.pomegranate.repository

import com.chow.pomegranate.data.local.PreferenceKeys
import com.chow.pomegranate.service.foundation.Semester
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.koin.core.annotation.Single
import kotlin.time.Clock

internal const val MAX_ACADEMIC_WEEK = 20
internal fun currentLocalDate(): LocalDate =
    Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date

private fun LocalDate.monday(): LocalDate = minus(DatePeriod(days = dayOfWeek.ordinal))

// 取距校历首日最近的周一。周一至周四归本周，周五至周日归下周。
internal fun LocalDate.firstTeachingMonday(): LocalDate =
    plus(DatePeriod(days = 3)).monday()

@Serializable
internal data class AcademicWeekAnchor(val week: Int, val monday: LocalDate) {
    fun weekOn(date: LocalDate): Int =
        (week + monday.daysUntil(date.monday()) / 7).coerceIn(0, MAX_ACADEMIC_WEEK)
}

internal data class AcademicWeekSelection(val week: Int? = null, val manual: Boolean = false)

@Single
class AcademicWeekRepository(
    private val preferences: AppPreferenceRepository,
    private val calendars: CampusCalendarRepository? = null,
) {
    private val mutex = Mutex()

    private fun decode(value: String?): AcademicWeekAnchor? = value?.let {
        runCatching { Json.decodeFromString<AcademicWeekAnchor>(it) }.getOrNull()
    }

    private fun manualKey(semester: Semester): String = "${PreferenceKeys.WEEK_ANCHOR}:$semester"

    private suspend fun migrateLegacy(date: LocalDate) = mutex.withLock {
        // Older installations also wrote a default anchor. Only a saved numeric week
        // proves that the user actually calibrated it.
        val savedWeek = preferences.get(PreferenceKeys.WEEK)?.toIntOrNull() ?: return@withLock
        val savedAnchor = decode(preferences.get(PreferenceKeys.WEEK_ANCHOR))
        val anchor = savedAnchor ?: AcademicWeekAnchor(
            savedWeek.coerceIn(0, MAX_ACADEMIC_WEEK),
            date.monday()
        )
        val key = manualKey(Semester.at(savedAnchor?.monday ?: date))
        if (preferences.get(key) == null) preferences.set(key, Json.encodeToString(anchor))
        preferences.remove(PreferenceKeys.WEEK)
        preferences.remove(PreferenceKeys.WEEK_ANCHOR)
    }

    suspend fun get(date: LocalDate = currentLocalDate()): Int =
        observeSelection(flowOf(date)).first().week ?: 0

    suspend fun set(week: Int, date: LocalDate = currentLocalDate()) {
        migrateLegacy(date)
        val anchor = AcademicWeekAnchor(week.coerceIn(0, MAX_ACADEMIC_WEEK), date.monday())
        preferences.set(manualKey(Semester.at(date)), Json.encodeToString(anchor))
    }

    suspend fun reset(date: LocalDate = currentLocalDate()) {
        migrateLegacy(date)
        preferences.remove(manualKey(Semester.at(date)))
    }

    fun observe(dates: Flow<LocalDate>): Flow<Int> =
        observeSelection(dates).map { it.week ?: 0 }.distinctUntilChanged()

    @OptIn(ExperimentalCoroutinesApi::class)
    internal fun observeSelection(dates: Flow<LocalDate>): Flow<AcademicWeekSelection> =
        dates.flatMapLatest { date ->
            val semester = Semester.at(date)
            flow {
                migrateLegacy(date)
                emitAll(preferences.observe(manualKey(semester)).flatMapLatest { value ->
                    val manual = decode(value)
                    if (manual != null) flowOf(
                        AcademicWeekSelection(
                            manual.weekOn(date),
                            manual = true
                        )
                    )
                    else (calendars?.observe(semester) ?: flowOf(null)).map { calendar ->
                        val week = calendar?.start?.let { start ->
                            if (date < start) 0
                            else AcademicWeekAnchor(1, start.firstTeachingMonday()).weekOn(date)
                        }
                        AcademicWeekSelection(week)
                    }
                })
            }
        }.distinctUntilChanged()
}
