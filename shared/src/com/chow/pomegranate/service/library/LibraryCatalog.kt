package com.chow.pomegranate.service.library

import com.chow.pomegranate.network.ServiceCookieStorage
import com.chow.pomegranate.network.WebVpnSession
import com.chow.pomegranate.network.installServiceTransport
import com.chow.pomegranate.service.foundation.Campus
import com.chow.pomegranate.session.CookieStorage
import com.fleeksoft.ksoup.Ksoup
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.cookies.HttpCookies
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.URLBuilder
import io.ktor.http.content.TextContent
import io.ktor.http.isSuccess
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

internal const val LIBRARY_HOST = "lib.gdufe.edu.cn"
internal const val LIBRARY_SEARCH_PATH = "/meta-local/opac/search/"
private const val LIBRARY_ORIGIN = "https://$LIBRARY_HOST"
private const val PAGE_SIZE = 20

internal enum class LibrarySearchField(val field: String, val operator: String, val websiteField: String) {
    Keyword("all", "*", "keyword"),
    Title("titles", "*", "titles"),
    Author("authors", "*", "authors"),
    Isbn("isbns", "=", "isbns"),
}

internal data class LibrarySearchPage(val books: List<LibraryBook>, val hasMore: Boolean)

internal data class LibraryBook(
    val id: String,
    val title: String,
    val author: String? = null,
    val publisher: String? = null,
    val year: String? = null,
    val available: Int? = null,
)

internal data class LibraryBookDetails(
    val title: String?,
    val author: String?,
    val isbn: String?,
    val publication: String?,
    val edition: String?,
    val description: String?,
    val classification: String?,
    val summary: String?,
)

internal data class LibraryHolding(
    val callNumber: String?,
    val location: String?,
    val shelfMark: String?,
    val status: String?,
    val dueDate: String?,
) {
    val campus: Campus?
        get() = when {
            location == null -> null
            "广州校区" in location || "廣州校區" in location -> Campus.Canton
            "佛山校区" in location || "佛山校區" in location -> Campus.Foshan
            else -> null
        }
}

internal class LibraryRequestException(val statusCode: Int) : IllegalStateException()

internal fun libraryCatalog(webVpn: WebVpnSession): LibraryCatalog = LibraryCatalog(HttpClient {
    install(HttpCookies) {
        storage = ServiceCookieStorage(CookieStorage(), webVpn.cookies, webVpn.router)
    }
    installServiceTransport(
        router = webVpn.router,
        connection = webVpn::connection,
        currentIdentity = { webVpn.identity },
        onDirectUnavailable = webVpn::fallback,
        onExpired = webVpn::expired,
        afterResponse = webVpn::saveCookies,
    )
    install(HttpTimeout) {
        requestTimeoutMillis = 20_000
        connectTimeoutMillis = 8_000
        socketTimeoutMillis = 20_000
    }
})

internal class LibraryCatalog(private val client: HttpClient) {
    suspend fun search(query: String, field: LibrarySearchField, page: Int): LibrarySearchPage {
        val body = buildJsonObject {
            put("indexName", "idx.opac")
            put("sortField", "relevance")
            put("sortType", "desc")
            put("collapseField", "groupId")
            put("page", page)
            put("pageSize", PAGE_SIZE)
            putJsonArray("filterFieldList") {}
            putJsonArray("queryFieldList") {
                add(buildJsonObject {
                    put("logic", 0)
                    put("field", field.field)
                    put("operator", field.operator)
                    putJsonArray("values") { add(JsonPrimitive(query)) }
                })
            }
        }
        val data = client.post("$LIBRARY_ORIGIN$LIBRARY_SEARCH_PATH") {
            setBody(TextContent(body.toString(), ContentType.Application.Json))
        }.opacData()
        val total = data.number("total") ?: data.number("actualTotal")
        val rows = when (val results = data["dataList"]) {
            is JsonArray -> results
            null, JsonNull -> {
                check(total == 0) { "Missing OPAC search results" }
                emptyList()
            }
            else -> error("Invalid OPAC search results")
        }
        val books = rows.mapNotNull { (it as? JsonObject)?.book() }
        check(rows.isEmpty() || books.isNotEmpty()) { "Missing OPAC book identifiers or titles" }
        val offset = data.number("offset") ?: (page - 1) * PAGE_SIZE
        return LibrarySearchPage(
            books,
            hasMore = rows.isNotEmpty() && (total?.let { offset + rows.size < it } ?: (rows.size == PAGE_SIZE)),
        )
    }

    suspend fun details(id: String): LibraryBookDetails {
        val data = client.get("${bibUrl(id)}/infos?detail=true&isMobile=0").opacData()
        val properties = data["map"] as? JsonObject ?: error("Missing OPAC book details")
        val base = (properties["baseInfo"] as? JsonObject)?.get("map") as? JsonObject
        val details = (properties["detailInfo"] as? JsonObject)?.get("map") as? JsonObject
        check(base != null || details != null) { "Missing OPAC book metadata" }
        return LibraryBookDetails(
            title = base?.text("title"),
            author = base?.text("author"),
            isbn = base?.text("isbn"),
            publication = details?.plainText("出版发行项"),
            edition = details?.plainText("版本说明"),
            description = details?.plainText("载体形态项"),
            classification = details?.plainText("中图法分类号"),
            summary = details?.plainText("提要文摘附注"),
        )
    }

    suspend fun holdings(id: String): List<LibraryHolding> =
        client.get("${bibUrl(id)}/holdings?isMobile=0&relateStat=1").opacData()["holdings"]
            .holdingRows().map { row ->
                LibraryHolding(
                    callNumber = row.text("callNo"),
                    location = row.text("locationName") ?: row.text("location"),
                    shelfMark = row.text("shelfMark"),
                    status = row.text("status"),
                    dueDate = row.text("dueDate"),
                )
            }

    private suspend fun HttpResponse.opacData(): JsonObject {
        if (!status.isSuccess()) throw LibraryRequestException(status.value)
        val envelope = Json.parseToJsonElement(bodyAsText()) as? JsonObject
            ?: error("Invalid OPAC response")
        check(envelope.number("code") == 0) { "OPAC request was rejected" }
        return envelope["data"] as? JsonObject ?: error("Missing OPAC response data")
    }

    private fun JsonObject.book(): LibraryBook? {
        val id = text("bibId")?.takeIf(bibIdPattern::matches) ?: return null
        val title = plainText("title") ?: return null
        val copies = number("itemCount")
        val available = number("itemsAvailable") ?: (this["holdings"]?.let { encoded ->
            runCatching { encoded.holdingRows() }.getOrNull()
                ?.takeIf { holdings -> holdings.size == copies }
                ?.mapNotNull { row -> row.number("itemsAvailable") }
                ?.takeIf { values -> values.size == copies }
                ?.sum()
        })
        return LibraryBook(
            id = id,
            title = title,
            author = plainText("author"),
            publisher = plainText("publisher"),
            year = text("pub_year"),
            available = available,
        )
    }

    companion object {
        private val bibIdPattern = Regex("[A-Za-z0-9_-]{1,100}")

        private fun bibUrl(id: String): String {
            require(bibIdPattern.matches(id))
            return "$LIBRARY_ORIGIN/meta-local/opac/bibs/$id"
        }

        fun detailPageUrl(id: String): String {
            require(bibIdPattern.matches(id))
            return "$LIBRARY_ORIGIN/space/searchDetailLocal/$id"
        }

        fun searchPageUrl(query: String, field: LibrarySearchField): String =
            URLBuilder("$LIBRARY_ORIGIN/space/searchList").apply {
                parameters.append("strSearchType", field.websiteField)
                parameters.append("strText", query)
            }.buildString()
    }
}

private fun JsonElement?.holdingRows(): List<JsonObject> {
    val rows = if (this is JsonPrimitive && isString) Json.parseToJsonElement(content) else this
    check(rows is JsonArray) { "Invalid OPAC holdings" }
    return rows.map { it as? JsonObject ?: error("Invalid OPAC holding") }
}

private fun JsonObject.number(key: String): Int? =
    (this[key] as? JsonPrimitive)?.intOrNull?.takeIf { it >= 0 }

private fun JsonObject.text(key: String): String? = when (val value = this[key]) {
    is JsonPrimitive -> value.contentOrNull?.trim()?.takeIf { it.isNotEmpty() && it != "null" }
    is JsonArray -> value.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim() }
        .filter(String::isNotEmpty).joinToString(" · ").takeIf(String::isNotEmpty)
    else -> null
}

private fun JsonObject.plainText(key: String): String? = text(key)?.let { value ->
    Ksoup.parse(value).text().takeIf(String::isNotBlank)
}
