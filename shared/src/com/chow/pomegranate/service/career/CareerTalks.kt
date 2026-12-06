package com.chow.pomegranate.service.career

import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.bodyAsText
import io.ktor.client.statement.request
import io.ktor.http.Url
import io.ktor.http.contentType
import io.ktor.utils.io.readBuffer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import kotlinx.io.readByteArray
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

internal enum class CareerTalkCampus(val parameter: String) {
    OnCampus("inner"),
    OffCampus("outer"),
}

internal enum class CareerTalkStatus(val parameter: String) {
    All(""),
    Upcoming("not_started"),
    InProgress("ongoing"),
    Ended("ended"),
}

internal data class CareerTalk(
    val id: Long,
    val title: String,
    val schedule: CareerTalkSchedule,
    val location: String,
    val isOnCampus: Boolean,
    val company: String,
    val cancelled: Boolean,
)

internal data class CareerTalkPage(val talks: List<CareerTalk>, val hasNextPage: Boolean)

internal data class CareerTalkSchedule(val date: LocalDate?, val time: String)

internal data class CareerTalkVenue(val label: String, val campusMapLocation: String?)

internal data class CareerTalkImageFile(val name: String, val mimeType: String, val bytes: ByteArray)

internal data class CareerTalkDetail(
    val title: String,
    val schedule: CareerTalkSchedule,
    val venue: CareerTalkVenue,
    val company: String,
    val brochure: List<CareerTalkBrochureBlock>,
)

/** 广财就业网的公开宣讲会。使用独立客户端，避免携带教务会话。 */
internal class CareerTalks(
    private val client: HttpClient = HttpClient {
        expectSuccess = true
        defaultRequest { url(SITE) }
        install(HttpTimeout) {
            requestTimeoutMillis = 30_000
            connectTimeoutMillis = 10_000
            socketTimeoutMillis = 30_000
        }
    },
) {
    suspend fun getPage(
        campus: CareerTalkCampus,
        status: CareerTalkStatus,
        keyword: String,
        page: Int,
    ): CareerTalkPage {
        val response = client.get("/module/getcareers") {
            parameter("k", keyword)
            parameter("type", campus.parameter)
            parameter("day", "")
            parameter("panel_name", "")
            parameter("panel_id", "")
            parameter("professionals", "")
            parameter("work_city", "")
            parameter("is_yun_career", "")
            parameter("status", status.parameter)
            parameter("order", "time")
            parameter("start_page", 1)
            parameter("start", page)
            parameter("count", PAGE_SIZE)
            parameter("with_counts", 1)
        }
        val result = Json.parseToJsonElement(response.bodyAsText()).jsonObject
        check(result.getValue("code").jsonPrimitive.int == 1)
        val data = result.getValue("data").jsonObject
        val entries = data.getValue("list").jsonArray
        val total = data.getValue("total").jsonPrimitive.int
        val talks = entries.map { entry ->
            val talk = entry.jsonObject
            val start = talk.text("meet_time")
            val end = talk.text("meet_end_time")
            val hours = listOf(start, end).filter(String::isNotBlank).joinToString("–")
            CareerTalk(
                id = talk.text("career_talk_id").toLong(),
                title = talk.text("meet_name").ifBlank { talk.text("company_name") },
                schedule = schedule(talk.text("meet_day"), hours),
                location = talk.locationLabel(),
                isOnCampus = talk.isPhysicalCampusVenue(defaultOnCampus = campus == CareerTalkCampus.OnCampus),
                company = talk.text("company_name"),
                cancelled = talk.text("career_state") == "1" && talk.text("overdue") != "0",
            )
        }
        return CareerTalkPage(talks, hasNextPage = entries.isNotEmpty() && page * PAGE_SIZE < total)
    }

    suspend fun getDetail(id: Long): CareerTalkDetail {
        val response = client.get(detailUrl(id))
        val html = response.bodyAsText()
        return withContext(Dispatchers.Default) {
            // 详情页将招聘简章作为 JSON 注入，页面上的 Vue 模板不包含正文。
            val pageData = checkNotNull(PAGE_DATA.find(html)).groupValues[1]
            val talk = Json.parseToJsonElement(pageData).jsonObject.getValue("career").jsonObject
            check(talk.text("career_talk_id").toLongOrNull() == id)
            CareerTalkDetail(
                title = talk.text("meet_name").ifBlank { talk.text("company_name") },
                schedule = detailSchedule(talk.text("meet_time")),
                venue = talk.venue(),
                company = talk.text("company_name"),
                brochure = parseCareerTalkBrochure(talk.text("remark"), response.request.url.toString()),
            )
        }
    }

    suspend fun downloadImage(url: String): CareerTalkImageFile {
        val source = Url(url)
        require(source.protocol.name in setOf("http", "https"))
        return client.prepareGet(url).execute { response ->
            val sourceName = response.request.url.encodedPath.substringAfterLast('/')
            val responseType = response.contentType()?.withoutParameters()?.toString()
            val extension = IMAGE_EXTENSIONS[responseType] ?: when (responseType) {
                null, "application/octet-stream" -> sourceName.substringAfterLast('.', "").lowercase()
                    .let { if (it == "jpeg") "jpg" else it }
                    .takeIf { it in IMAGE_EXTENSIONS.values } ?: error("Missing image format")

                else -> error("Unexpected image format")
            }
            val mimeType = IMAGE_EXTENSIONS.entries.first { it.value == extension }.key
            val name = sourceName.substringBeforeLast('.').replace(UNSAFE_FILENAME, "_")
                .take(80).ifBlank { "pomegranate-recruitment-image" }
            val channel = response.bodyAsChannel()
            val bytes = channel.readBuffer(MAX_IMAGE_BYTES + 1).readByteArray()
            channel.closedCause?.let { throw it }
            check(bytes.isNotEmpty() && bytes.size <= MAX_IMAGE_BYTES)
            CareerTalkImageFile("$name.$extension", mimeType, bytes)
        }
    }

    private fun JsonObject.text(key: String): String = get(key)?.jsonPrimitive?.contentOrNull.orEmpty()

    private fun detailSchedule(value: String): CareerTalkSchedule {
        val match = DETAIL_TIME.matchEntire(value.trim()) ?: return CareerTalkSchedule(null, value)
        val (year, month, day, time) = match.destructured
        val date = "$year-${month.padStart(2, '0')}-${day.padStart(2, '0')}"
        return schedule(date, time, fallback = value)
    }

    private fun schedule(
        date: String,
        time: String,
        fallback: String = listOf(date, time).filter(String::isNotBlank).joinToString(" "),
    ): CareerTalkSchedule {
        val parsed = runCatching { LocalDate.parse(date) }.getOrNull()
        return if (parsed != null) CareerTalkSchedule(parsed, time)
        else CareerTalkSchedule(null, fallback)
    }

    private fun JsonObject.locationLabel(): String =
        listOf("school_name", "address", "room")
            .map { text(it).trim() }
            .filter(String::isNotBlank)
            .distinct()
            .joinToString(" · ")

    private fun JsonObject.isPhysicalCampusVenue(defaultOnCampus: Boolean = false): Boolean {
        val school = text("school_name").trim()
        val schoolId = text("school_id").toIntOrNull()?.takeIf { it > 0 }
        val isGdufe = when {
            schoolId != null -> schoolId == GDUFE_SCHOOL_ID
            school.isNotEmpty() -> school.startsWith("广东财经大学") || school.startsWith("廣東財經大學")
            else -> defaultOnCampus
        }
        val online = text("meet_type") in setOf("1", "2") || text("is_yun") in setOf("1", "true")
        return isGdufe && !online
    }

    private fun JsonObject.venue(): CareerTalkVenue {
        val address = text("address").trim()
        val room = text("room").trim()
        val roomNumber = room.removePrefix("教室").removeSuffix("室").trim()
        val mapLocation = address.takeIf { it.isNotEmpty() && isPhysicalCampusVenue() }?.let {
            if (roomNumber.isEmpty() || it.removeSuffix("室").endsWith(roomNumber)) it else "$it $roomNumber"
        }
        return CareerTalkVenue(locationLabel(), mapLocation)
    }

    companion object {
        private const val SITE = "https://grad.gdufe.edu.cn"
        private const val GDUFE_SCHOOL_ID = 114
        private const val PAGE_SIZE = 15
        private const val MAX_IMAGE_BYTES = 32 * 1024 * 1024L
        private val UNSAFE_FILENAME = Regex("[^A-Za-z0-9_-]")
        private val IMAGE_EXTENSIONS = mapOf(
            "image/png" to "png",
            "image/jpeg" to "jpg",
            "image/webp" to "webp",
            "image/gif" to "gif",
            "image/avif" to "avif",
            "image/bmp" to "bmp",
            "image/heic" to "heic",
            "image/heif" to "heif",
            "image/svg+xml" to "svg",
        )
        private val PAGE_DATA = Regex("""(?m)^\s*window\.PAGE_DATA\s*=\s*(\{[^\r\n]*\})\s*;""")
        private val DETAIL_TIME = Regex("""(\d{4})年(\d{1,2})月(\d{1,2})日\s*(.*)""")

        fun detailUrl(id: Long): String = "$SITE/detail/career?id=$id"
    }
}
