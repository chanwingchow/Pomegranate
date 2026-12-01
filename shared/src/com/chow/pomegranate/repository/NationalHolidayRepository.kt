package com.chow.pomegranate.repository

import com.chow.pomegranate.utils.runSuspendCatching
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.koin.core.annotation.Single

@Serializable
internal data class NationalHoliday(val name: String, val date: LocalDate, val isOffDay: Boolean)

@Serializable
internal data class NationalHolidayYear(
    val year: Int,
    val papers: List<String>,
    val days: List<NationalHoliday>
)

@Single
internal class NationalHolidayRepository(private val preferences: AppPreferenceRepository) {
    private val json = Json { ignoreUnknownKeys = true }
    private val client = HttpClient {
        expectSuccess = true
        install(HttpTimeout) { requestTimeoutMillis = 5_000 }
    }

    suspend fun cached(year: Int): NationalHolidayYear? {
        val payload = runSuspendCatching { preferences.get(cacheKey(year)) }.getOrNull()
        return payload?.let { decode(it, year) } ?: bundledNationalHoliday(year)
    }

    suspend fun refresh(year: Int): NationalHolidayYear? {
        val sources = listOf(
            "https://cdn.jsdelivr.net/gh/NateScarlet/holiday-cn@master/$year.json",
            "https://raw.githubusercontent.com/NateScarlet/holiday-cn/master/$year.json",
        )
        for (source in sources) {
            val file =
                runSuspendCatching { decode(client.get(source).bodyAsText(), year) }.getOrNull()
                    ?: continue
            runSuspendCatching { preferences.set(cacheKey(year), json.encodeToString(file)) }
            return file
        }
        return null
    }

    private fun decode(payload: String, year: Int): NationalHolidayYear? =
        runCatching { json.decodeFromString<NationalHolidayYear>(payload) }.getOrNull()
            ?.takeIf { file ->
                file.year == year && file.papers.isNotEmpty() && file.days.isNotEmpty() &&
                        file.days.all { day -> day.name.isNotBlank() && day.date.year in year - 1..year + 1 }
            }

    private fun cacheKey(year: Int) = "national_holidays_$year"
}

// 首次离线启动的已公布数据。联网后由按年同步的数据更新。
internal fun bundledNationalHoliday(year: Int): NationalHolidayYear? = when (year) {
    2026 -> NationalHolidayYear(
        year,
        papers = listOf("https://www.gov.cn/zhengce/zhengceku/202511/content_7047091.htm"),
        days = holiday(year, "元旦", 1, 1, 3, 1 to 4) +
                holiday(year, "春节", 2, 15, 23, 2 to 14, 2 to 28) +
                holiday(year, "清明节", 4, 4, 6) +
                holiday(year, "劳动节", 5, 1, 5, 5 to 9) +
                holiday(year, "端午节", 6, 19, 21) +
                holiday(year, "中秋节", 9, 25, 27) +
                holiday(year, "国庆节", 10, 1, 7, 9 to 20, 10 to 10),
    )

    2027 -> NationalHolidayYear(
        year,
        papers = listOf("https://chinajob.mohrss.gov.cn/h5/c/2026-11-09/635850.shtml"),
        days = holiday(year, "元旦", 1, 1, 3) +
                holiday(year, "春节", 2, 5, 13, 1 to 31, 2 to 14) +
                holiday(year, "清明节", 4, 3, 5) +
                holiday(year, "劳动节", 5, 1, 5, 5 to 8) +
                holiday(year, "端午节", 6, 9, 9) +
                holiday(year, "中秋节", 9, 15, 15) +
                holiday(year, "国庆节", 10, 1, 7, 9 to 26, 10 to 9),
    )

    else -> null
}

private fun holiday(
    year: Int,
    name: String,
    month: Int,
    first: Int,
    last: Int,
    vararg workdays: Pair<Int, Int>,
): List<NationalHoliday> =
    (first..last).map { day -> NationalHoliday(name, LocalDate(year, month, day), true) } +
            workdays.map { (workMonth, day) ->
                NationalHoliday(
                    name,
                    LocalDate(year, workMonth, day),
                    false
                )
            }

/** 次年的元旦安排可能包含当年十二月，以较晚发布的年度安排为准。 */
internal fun holidayMarkers(schedules: Collection<NationalHolidayYear>): Map<LocalDate, NationalHoliday> =
    schedules.sortedBy { it.year }.flatMap { it.days }.associateBy { it.date }
