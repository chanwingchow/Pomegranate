package com.chow.pomegranate.service.career

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpMethod
import io.ktor.http.HttpHeaders
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class CareerTalksTest {
    @Test
    fun listUsesWebsiteQueryAndPagination() = runTest {
        HttpClient(MockEngine { request ->
            assertEquals(HttpMethod.Get, request.method)
            assertEquals("/module/getcareers", request.url.encodedPath)
            val parameters = request.url.parameters
            assertEquals("outer", parameters["type"])
            assertEquals("京东", parameters["k"])
            assertEquals("not_started", parameters["status"])
            assertEquals("1", parameters["start_page"])
            assertEquals("2", parameters["start"])
            assertEquals("15", parameters["count"])
            assertEquals("", parameters["day"])
            assertEquals("1", parameters["with_counts"])
            respond(
                """{"code":1,"data":{"total":30,"list":[{"career_talk_id":"7","meet_name":"校招宣讲",
                    "meet_day":"2026-12-10","meet_time":"14:00","meet_end_time":"16:00",
                    "school_name":"华南师范大学","address":"石牌校区马克思主义学院一楼顺德厅","room":null}]}}"""
            )
        }).use { client ->
            val page = CareerTalks(client).getPage(
                CareerTalkCampus.OffCampus, CareerTalkStatus.Upcoming, "京东", page = 2,
            )
            val talk = page.talks.single()
            assertEquals(7L, talk.id)
            assertEquals(CareerTalkSchedule(LocalDate(2026, 12, 10), "14:00–16:00"), talk.schedule)
            assertEquals("华南师范大学 · 石牌校区马克思主义学院一楼顺德厅", talk.location)
            assertFalse(talk.isOnCampus)
            assertFalse(page.hasNextPage)
        }
    }

    @Test
    fun campusListIdentifiesPhysicalVenuesWhileKeepingTheOriginalLocation() = runTest {
        HttpClient(MockEngine { request ->
            assertEquals("inner", request.url.parameters["type"])
            respond(
                """{"code":1,"data":{"total":4,"list":[
                    {"career_talk_id":1,"address":"乐学楼503"},
                    {"career_talk_id":2,"school_id":114,"address":"立德楼321"},
                    {"career_talk_id":3,"school_id":114,"address":"乐学楼503","is_yun":true},
                    {"career_talk_id":4,"school_id":285,"address":"尚学楼307"}
                ]}}"""
            )
        }).use { client ->
            val talks = CareerTalks(client).getPage(CareerTalkCampus.OnCampus, CareerTalkStatus.All, "", 1).talks
            assertEquals(listOf(true, true, false, false), talks.map { it.isOnCampus })
            assertEquals(listOf("乐学楼503", "立德楼321", "乐学楼503", "尚学楼307"), talks.map { it.location })
        }
    }

    @Test
    fun onlyPhysicalCampusVenuesInDetailsOfferMapLinks() = runTest {
        HttpClient(MockEngine { request ->
            val id = request.url.parameters["id"]?.toLong() ?: error("Missing detail ID")
            val venue = when (id) {
                1L -> """"school_id":114,"address":"勤学楼506室","room":"506""""
                2L -> """"school_name":"广东财经大学","address":"勤学楼","room":"教室506""""
                3L -> """"school_id":114,"address":"勤学楼506","is_yun":true"""
                4L -> """"school_id":285,"address":"勤学楼506""""
                else -> error("Unexpected detail ID $id")
            }
            respond(
                """
                <script>
                    window.PAGE_DATA = {"career":{"career_talk_id":$id,$venue}};
                </script>
                """.trimIndent()
            )
        }).use { client ->
            val api = CareerTalks(client)
            val locations = (1L..4L).map { api.getDetail(it).venue.campusMapLocation }
            assertEquals(listOf("勤学楼506室", "勤学楼 506", null, null), locations)
        }
    }

    @Test
    fun detailReadsInjectedBrochureAndResolvesRelativeLinks() = runTest {
        HttpClient(MockEngine { request ->
            assertEquals("grad.gdufe.edu.cn", request.url.host)
            assertEquals("/detail/career", request.url.encodedPath)
            assertEquals("7", request.url.parameters["id"])
            respond(
                """
                <script>
                    window.PAGE_DATA = {"career":{"career_talk_id":7,"meet_name":"校招宣讲","school_id":114,"school_name":"广东财经大学","address":"勤学楼506","meet_time":"2026年12月2日 19:00","remark":"<p>岗位；详情 <a href='/docs/recruit.pdf'>附件</a><a href='javascript:void(0)'>关闭</a></p>"}};
                    window.PAGE_TOKEN = "";
                </script>
                """.trimIndent()
            )
        }).use { client ->
            val detail = CareerTalks(client).getDetail(7)
            assertEquals("校招宣讲", detail.title)
            assertEquals(CareerTalkSchedule(LocalDate(2026, 12, 2), "19:00"), detail.schedule)
            assertEquals(CareerTalkVenue("广东财经大学 · 勤学楼506", "勤学楼506"), detail.venue)
            val brochure = assertIs<CareerTalkBrochureBlock.Html>(detail.brochure.single()).text
            assertContains(brochure, "岗位；详情")
            assertContains(brochure, "https://grad.gdufe.edu.cn/docs/recruit.pdf")
            assertTrue("javascript:" !in brochure)
        }
    }

    @Test
    fun brochureKeepsImagesBetweenTheOriginalTextAndPreservesFormatting() {
        val blocks = parseCareerTalkBrochure(
            """
            <p><a href="/apply"><strong>扫码报名<img src="//o.bysjy.com.cn/qr.png" alt="报名二维码">报名说明</strong></a></p>
            <p><img data-src="/docs/poster.jpg" src="/placeholder.png"></p>
            <p>联系方式<img src="javascript:void(0)" alt="补充说明"></p>
            """.trimIndent(),
            "https://grad.gdufe.edu.cn/detail/career?id=7",
        )

        assertEquals(5, blocks.size)
        for ((index, text) in listOf(0 to "扫码报名", 2 to "报名说明")) {
            val html = assertIs<CareerTalkBrochureBlock.Html>(blocks[index]).text
            assertContains(html, "<strong>$text</strong>")
            assertContains(html, "https://grad.gdufe.edu.cn/apply")
        }
        assertEquals(CareerTalkBrochureBlock.Image("https://o.bysjy.com.cn/qr.png", "报名二维码"), blocks[1])
        assertEquals(CareerTalkBrochureBlock.Image("https://grad.gdufe.edu.cn/docs/poster.jpg", ""), blocks[3])
        assertContains(assertIs<CareerTalkBrochureBlock.Html>(blocks[4]).text, "联系方式补充说明")
    }

    @Test
    fun imageDownloadRetainsOriginalBytesAndUsesTheResponseFormat() = runTest {
        val bytes = byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10)
        HttpClient(MockEngine { request ->
            assertEquals("o.bysjy.com.cn", request.url.host)
            respond(bytes, headers = headersOf(HttpHeaders.ContentType, "image/png"))
        }).use { client ->
            val image = CareerTalks(client).downloadImage("https://o.bysjy.com.cn/new_govern/qr?id=4")
            assertEquals("qr.png", image.name)
            assertEquals("image/png", image.mimeType)
            assertContentEquals(bytes, image.bytes)
        }
    }

    @Test
    fun keepsOriginalDetailTimeWhenDateCannotBeParsed() = runTest {
        listOf("时间另行通知", "2026年2月30日 19:00").forEach { time ->
            HttpClient(MockEngine {
                respond("""<script>
                    window.PAGE_DATA = {"career":{"career_talk_id":7,"meet_time":"$time"}};
                    </script>""".trimIndent())
            }).use { client ->
                assertEquals(CareerTalkSchedule(null, time), CareerTalks(client).getDetail(7).schedule)
            }
        }
    }
}
