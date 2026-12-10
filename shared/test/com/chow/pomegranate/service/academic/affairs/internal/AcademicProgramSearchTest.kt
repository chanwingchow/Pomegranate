package com.chow.pomegranate.service.academic.affairs.internal

import com.chow.pomegranate.service.academic.affairs.model.AcademicProgramOption
import com.chow.pomegranate.service.academic.affairs.model.AcademicProgramSearchParams
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.forms.FormDataContent
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class AcademicProgramSearchTest {
    @Test
    fun loadsCascadingOptionsAndDisplaysTheLinkedProgram() = runTest {
        val requests = mutableListOf<Pair<HttpMethod, String>>()
        val client = HttpClient(MockEngine { request ->
            val path = request.url.encodedPath
            requests += request.method to path
            when (path) {
                "/jsxsd/jspyfa/pyfa_find" -> when (request.method) {
                    HttpMethod.Get -> {
                        assertEquals(emptySet(), request.url.parameters.names())
                        respond(form())
                    }

                    HttpMethod.Post -> {
                        val fields = (request.body as FormDataContent).formData
                        assertEquals(setOf("xsyx", "xsnj", "xszy"), fields.names())
                        assertEquals("05", fields["xsyx"])
                        assertEquals("2024", fields["xsnj"])
                        assertEquals("", fields["xszy"])
                        respond(form("<option value='m01'>金融学</option>"))
                    }

                    else -> error("Unexpected request: ${request.method}")
                }

                "/jsxsd/jspyfa/zypyfa_query" -> {
                    assertEquals(HttpMethod.Post, request.method)
                    assertEquals("$origin/jsxsd/jspyfa/pyfa_find", request.headers[HttpHeaders.Referrer])
                    val fields = (request.body as FormDataContent).formData
                    assertEquals(setOf("xsyx", "xsnj", "xszy"), fields.names())
                    assertEquals("05", fields["xsyx"])
                    assertEquals("m01", fields["xszy"])
                    assertEquals("2024", fields["xsnj"])
                    respond("""
                        <a href="https://unrelated.example.test/jsxsd/jspyfa/pyfa_view">忽略站外详情</a>
                        <a href="#" onclick="window.open('pyfa_view?id=program')">查看</a>
                    """.trimIndent())
                }

                "/jsxsd/jspyfa/pyfa_view" -> {
                    assertEquals("program", request.url.parameters["id"])
                    respond("""
                        <html><head><link rel="stylesheet" href="plan.css"></head><body>
                          <h1>金融学培养方案</h1><p>培养目标与修读要求</p>
                          <table><tr><td>课程名称</td><td>学分</td></tr><tr><td>金融学</td><td>3</td></tr></table>
                        </body></html>
                    """.trimIndent())
                }

                else -> error("Unexpected request: ${request.url}")
            }
        }) { defaultRequest { url(origin) } }

        try {
            val academic = AcademicImpl(client, MutableStateFlow("student"))
            val options = academic.getAcademicProgramSearchOptions()
            assertEquals((2026 downTo 2002).map { AcademicProgramOption("$it", "$it") }, options.grades)
            assertEquals(
                listOf(
                    AcademicProgramOption("05", "[20600]金融学院"),
                    AcademicProgramOption("22700", "[22700]数字经济学院"),
                    AcademicProgramOption("lVmobpvXTd", "[23100]广东食品药品职业学院"),
                ),
                options.colleges,
            )
            assertEquals(listOf(AcademicProgramOption("m01", "金融学")), academic.getAcademicProgramMajors("2024", "05"))

            val result = academic.searchAcademicProgram(AcademicProgramSearchParams("2024", "05", "m01"))
            assertEquals("student", result.userId)
            assertContains(result.html, "培养目标与修读要求")
            assertContains(result.html, "$origin/jsxsd/jspyfa/plan.css")
            assertEquals(
                listOf(
                    HttpMethod.Get to "/jsxsd/jspyfa/pyfa_find",
                    HttpMethod.Post to "/jsxsd/jspyfa/pyfa_find",
                    HttpMethod.Post to "/jsxsd/jspyfa/zypyfa_query",
                    HttpMethod.Get to "/jsxsd/jspyfa/pyfa_view",
                ),
                requests,
            )
        } finally {
            client.close()
        }
    }

    @Test
    fun distinguishesAResultFromAnEmptyTableInThePostResponse() = runTest {
        val client = HttpClient(MockEngine { request ->
            assertEquals("/jsxsd/jspyfa/zypyfa_query", request.url.encodedPath)
            assertEquals(HttpMethod.Post, request.method)
            val fields = (request.body as FormDataContent).formData
            assertEquals("2024", fields["xsnj"])
            val row = if (fields["xszy"] == "m01") "<tr><td>金融学</td><td>3</td></tr>" else ""
            respond("""
                <form><input name="lookup" value="only-for-search">
                  <table><thead><tr><th>课程名称</th><th>学分</th></tr></thead><tbody>$row</tbody></table>
                </form>
            """.trimIndent())
        }) { defaultRequest { url(origin) } }

        try {
            val academic = AcademicImpl(client, MutableStateFlow("student"))
            val result = academic.searchAcademicProgram(AcademicProgramSearchParams("2024", "05", "m01"))
            assertContains(result.html, "金融学")
            assertFalse(result.html.contains("only-for-search"))
            assertEquals("", academic.searchAcademicProgram(AcademicProgramSearchParams("2024", "05", "m02")).html)
        } finally {
            client.close()
        }
    }

    // 查询页节选。联动返回同一表单，并填入专业选项。
    private fun form(majors: String = "") = """
        <form id="logout"></form>
        <form action="" name="ksapQueryForm" id="ksapQueryForm" method="post">
          <select id="xsyx" name="xsyx" onchange="loadXzbcx()">
            <option value="">--请选择--</option>
            <option value="05">[20600]金融学院</option>
            <option value="22700">[22700]数字经济学院</option>
            <option value="lVmobpvXTd">[23100]广东食品药品职业学院</option>
          </select>
          <select id="xsnj" name="xsnj" onchange="loadXzbcx()">
            <option value="">--请选择--</option>
            ${(2026 downTo 2002).joinToString("") { "<option value=\"$it\">$it</option>" }}
          </select>
          <select id="xszy" name="xszy" onchange="loadXzbcx()">
            <option value="">--请选择--</option>$majors
          </select>
          <input type="button" id="btn_query" value="查 询" onclick="queryKsap()" />
        </form>
    """.trimIndent()

    private val origin = "http://jwxt.gdufe.edu.cn"
}
