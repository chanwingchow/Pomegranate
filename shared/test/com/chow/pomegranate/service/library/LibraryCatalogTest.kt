package com.chow.pomegranate.service.library

import com.chow.pomegranate.network.ConnectionMode
import com.chow.pomegranate.network.ServiceConnection
import com.chow.pomegranate.network.WebVpnLoginRequiredException
import com.chow.pomegranate.network.WebVpnUrlRouter
import com.chow.pomegranate.network.installServiceTransport
import com.chow.pomegranate.service.foundation.Campus
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.encodedPath
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LibraryCatalogTest {
    @Test
    fun searchSendsCatalogQueryAndDecodesThePage() = runTest {
        val engine = MockEngine { request ->
            assertEquals(LIBRARY_HOST, request.url.host)
            assertEquals(LIBRARY_SEARCH_PATH, request.url.encodedPath)
            assertEquals(HttpMethod.Post, request.method)
            val body = request.jsonBody()
            val query = body.getValue("queryFieldList").jsonArray.single().jsonObject
            assertEquals("isbns", query.getValue("field").jsonPrimitive.content)
            assertEquals("=", query.getValue("operator").jsonPrimitive.content)
            assertEquals("978-7-02-013705-3", query.getValue("values").jsonArray.single().jsonPrimitive.content)
            assertEquals("2", body.getValue("page").jsonPrimitive.content)
            respond(
                """{"code":0,"data":{"total":22,"offset":20,"dataList":[
                    {"bibId":"m123","title":"红楼梦<em>纪念版</em>","author":"曹雪芹著",
                    "pub_year":"2018","itemCount":1,"holdings":"[{\"itemsAvailable\":1}]"}]}}""",
            )
        }
        HttpClient(engine).use { client ->
            val page = LibraryCatalog(client).search("978-7-02-013705-3", LibrarySearchField.Isbn, 2)
            assertEquals("红楼梦纪念版", page.books.single().title)
            assertEquals("2018", page.books.single().year)
            assertEquals(1, page.books.single().available)
            assertTrue(page.hasMore)
        }
    }

    @Test
    fun distinguishesAnEmptyCatalogResultFromARejectedRequest() = runTest {
        var response = """{"code":0,"data":{"total":0,"dataList":null}}"""
        HttpClient(MockEngine { respond(response) }).use { client ->
            val catalog = LibraryCatalog(client)
            val empty = catalog.search("测试", LibrarySearchField.Keyword, 1)
            assertTrue(empty.books.isEmpty())
            assertFalse(empty.hasMore)
            response = """{"code":0,"data":{"total":1,"dataList":null}}"""
            assertFailsWith<IllegalStateException> { catalog.search("测试", LibrarySearchField.Keyword, 1) }
            response = """{"code":403,"data":null}"""
            assertFailsWith<IllegalStateException> { catalog.search("测试", LibrarySearchField.Keyword, 1) }
        }
    }

    @Test
    fun detailAndHoldingsUseTheOfficialResponseShapes() = runTest {
        val engine = MockEngine { request ->
            assertEquals(HttpMethod.Get, request.method)
            when (request.url.encodedPath) {
                "/meta-local/opac/bibs/m123/infos" -> {
                    assertEquals("true", request.url.parameters["detail"])
                    respond(
                        """{"code":0,"data":{"map":{
                            "baseInfo":{"map":{"author":"曹雪芹,高鹗著","title":"红楼梦:纪念版"}},
                            "detailInfo":{"map":{"出版发行项":"北京:<a href='url'>人民文学出版社</a>,2018"}}
                        }}}""",
                    )
                }
                "/meta-local/opac/bibs/m123/holdings" -> {
                    assertEquals("1", request.url.parameters["relateStat"])
                    respond(
                        """{"code":0,"data":{"holdings":"[
                            {\"callNo\":\"I242.47/87\",\"locationName\":\"广州校区文艺图书区\",
                            \"status\":\"借出 应还时间:2027-02-08\",\"shelfMark\":\"5楼南\",
                            \"dueDate\":\"2027-02-08\"},
                            {\"locationName\":\"佛山校区文艺图书阅览区\",\"status\":\"可借\"}]"}}"""
                            .replace("\n", ""),
                    )
                }
                else -> error("Unexpected request: ${request.url}")
            }
        }
        HttpClient(engine).use { client ->
            val catalog = LibraryCatalog(client)
            assertEquals("北京:人民文学出版社,2018", catalog.details("m123").publication)
            val holdings = catalog.holdings("m123")
            assertEquals(listOf(Campus.Canton, Campus.Foshan), holdings.map(LibraryHolding::campus))
            assertEquals("5楼南", holdings.first().shelfMark)
            assertEquals("2027-02-08", holdings.first().dueDate)
            assertEquals("可借", holdings.last().status)
        }
    }

    @Test
    fun searchCanRetryThroughWebVpnAndReportsAnExpiredGateway() = runTest {
        val router = WebVpnUrlRouter()
        var directBody: String? = null
        var expired = false
        val engine = MockEngine { request ->
            assertEquals(LIBRARY_SEARCH_PATH, router.original(request.url).encodedPath)
            if (!router.isGateway(request.url)) {
                directBody = request.jsonBody().toString()
                throw IOException("Campus network unreachable")
            }
            assertEquals(directBody, request.jsonBody().toString())
            respond(
                "", HttpStatusCode.Found,
                headersOf(HttpHeaders.Location, "/rump_frontend/login/"),
            )
        }
        HttpClient(engine) {
            installServiceTransport(
                router = router,
                connection = { ServiceConnection(ConnectionMode.Direct) },
                onDirectUnavailable = { ServiceConnection(ConnectionMode.WebVpn) },
                onExpired = { expired = true },
            )
        }.use { client ->
            assertFailsWith<WebVpnLoginRequiredException> {
                LibraryCatalog(client).search("红楼梦", LibrarySearchField.Keyword, 1)
            }
            assertTrue(expired)
        }
    }

    @Test
    fun anHttpDenialCanBeReportedWithoutTriggeringTheGateway() = runTest {
        val router = WebVpnUrlRouter()
        var fallbacks = 0
        val engine = MockEngine { respond("", HttpStatusCode.Forbidden, Headers.Empty) }
        HttpClient(engine) {
            installServiceTransport(
                router = router,
                connection = { ServiceConnection(ConnectionMode.Direct) },
                onDirectUnavailable = { fallbacks++; ServiceConnection(ConnectionMode.WebVpn) },
            )
        }.use { client ->
            val error = assertFailsWith<LibraryRequestException> {
                LibraryCatalog(client).search("测试", LibrarySearchField.Keyword, 1)
            }
            assertEquals(403, error.statusCode)
            assertEquals(0, fallbacks)
        }
    }

    private fun HttpRequestData.jsonBody() =
        Json.parseToJsonElement((body as OutgoingContent.ByteArrayContent).bytes().decodeToString()).jsonObject
}
