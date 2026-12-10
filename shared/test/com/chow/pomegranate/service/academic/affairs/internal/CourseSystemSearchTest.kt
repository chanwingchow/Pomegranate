package com.chow.pomegranate.service.academic.affairs.internal

import com.chow.pomegranate.service.academic.affairs.model.CourseSearchParam
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CourseSystemSearchTest {
    @Test
    fun searchKeepsCoursesWhenOptionalDetailsAreMissingOrNull() = runTest {
        val rows = listOf(
            courseRow("missing"),
            courseRow("null", """, "ctsm":null,"zxs":null,"jg0101id":null,"skdd":null,"kkapList":null"""),
            courseRow("empty", ", \"ctsm\":\"\", \"jg0101id\":\"\""),
            courseRow(
                "present",
                """, "ctsm":"与已选课程冲突", "zxs":32, "jg0101id":"01,02", "skdd":"教学楼 101",
                   "isdel":"1", "kkapList":[{"kkzc":"1-16","xq":3,"skjcmc":"3-4","jsmc":"教学楼 101"}]""",
            ),
        )
        val client = HttpClient(MockEngine { request ->
            assertEquals("/jsxsd/xsxkkc/xsxkGgxxkxk", request.url.encodedPath)
            respond(
                """{"aaData":[${rows.joinToString()}],"sEcho":"1","iTotalRecords":24,"iTotalDisplayRecords":4}""",
                headers = headersOf(HttpHeaders.ContentType, ContentType.Text.Html.toString()),
            )
        }) {
            defaultRequest { url("https://academic.example.test") }
            install(ContentNegotiation) {
                json(Json {
                    ignoreUnknownKeys = true
                    isLenient = true
                }, contentType = ContentType.Text.Html)
            }
        }

        val response = try {
            CourseSystemImpl(client, MutableStateFlow("student")).searchCourses(CourseSearchParam.General())
        } finally {
            client.close()
        }

        assertEquals("1", response.echo)
        assertEquals(24, response.totalCount)
        assertEquals(4, response.filteredCount)
        val (missing, explicitNull, empty, present) = response.items
        assertEquals(listOf("missing", "null", "empty", "present"), response.items.map { it.id })
        for (course in listOf(missing, explicitNull)) {
            assertNull(course.conflictDescription)
            assertNull(course.totalHours)
            assertNull(course.teacherIds)
            assertNull(course.classroom)
            assertNull(course.schedules)
            assertTrue(course.isOpenForSelection)
            assertFalse(course.isDeleted)
        }
        assertEquals("", empty.conflictDescription)
        assertEquals("", empty.teacherIds)
        assertEquals("与已选课程冲突", present.conflictDescription)
        assertEquals(32, present.totalHours)
        assertEquals("01,02", present.teacherIds)
        assertEquals("教学楼 101", present.classroom)
        assertEquals("教学楼 101", present.schedules?.single()?.classroom)
        assertTrue(present.isDeleted)
    }

    private fun courseRow(id: String, optionalFields: String = "") = """
        {"jx0404id":"$id", "kch":"001", "kcmc":"测试课程", "xf":2, "skls":"测试教师",
         "sksj":"1-16周 星期三 3-4节", "xqid":1, "xxrs":45, "syrs":5,
         "dwmc":"测试学院", "sfkfxk":"1", "sfYx":"0", "ksfs":"01" $optionalFields}
    """.trimIndent()
}
