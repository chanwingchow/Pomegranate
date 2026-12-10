package com.chow.pomegranate.service.academic.affairs.internal.parser

import com.chow.pomegranate.service.academic.affairs.model.AcademicProgram
import com.chow.pomegranate.service.academic.affairs.model.AcademicProgramOption
import com.chow.pomegranate.service.academic.affairs.model.AcademicProgramSearchOptions
import com.fleeksoft.ksoup.Ksoup
import com.fleeksoft.ksoup.nodes.Element
import io.ktor.http.Url
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class AcademicProgramSearchPage(
    val program: AcademicProgram?,
    val detailUrls: List<Url> = emptyList(),
    val noResults: Boolean = false,
)

internal object AcademicProgramSearchParser {
    private val QuotedUrl = Regex("""['\"]([^'\"\s<>]*pyfa[^'\"\s<>]*)['\"]""", RegexOption.IGNORE_CASE)
    private val NoResults = Regex("暂无|未查询到|未找到|没有(?:相关|符合|培养方案|数据|记录)|无(?:符合|培养方案|数据|记录)")
    private val CourseName = setOf("课程名称", "课程名")

    suspend fun parseOptions(html: String): AcademicProgramSearchOptions = withContext(Dispatchers.Default) {
        val form = queryForm(html)
        AcademicProgramSearchOptions(grades = form.options("xsnj"), colleges = form.options("xsyx"))
    }

    suspend fun parseMajors(html: String): List<AcademicProgramOption> = withContext(Dispatchers.Default) {
        queryForm(html).options("xszy")
    }

    private fun queryForm(html: String): Element = checkNotNull(Ksoup.parse(html).selectFirst("form#ksapQueryForm")) {
        "无法读取教务系统的培养方案查询表单。"
    }

    private fun Element.options(field: String): List<AcademicProgramOption> {
        val select = checkNotNull(selectFirst("select[name=$field]")) { "培养方案查询表单缺少 $field 下拉框。" }
        return select.select("option[value]:not([disabled])").mapNotNull { option ->
            val label = option.text().trim()
            val value = option.attr("value")
            if (value.isBlank() || value == "-1" || label.isBlank() || "请选择" in label) null
            else AcademicProgramOption(value, label)
        }.distinctBy(AcademicProgramOption::value)
    }

    suspend fun parsePage(html: String, userId: String, url: Url): AcademicProgramSearchPage =
        withContext(Dispatchers.Default) {
            val document = Ksoup.parse(html, baseUri = url.toString())
            val courseHeader = document.select("table tr").firstOrNull { row ->
                val headings = row.children().map { cell -> cell.text().filterNot(Char::isWhitespace) }
                headings.any { it in CourseName } && "学分" in headings
            }
            val nextRow = courseHeader?.nextElementSibling()
                ?: courseHeader?.parent()?.takeIf { it.normalName() == "thead" }
                    ?.nextElementSibling()?.selectFirst("tr")
            val placeholderRow = nextRow?.childrenSize() == 1 && NoResults.containsMatchIn(nextRow.text())
            if (courseHeader != null && nextRow != null && !placeholderRow) {
                val program = courseHeader.closest("form") ?: document.body()
                program.select("select, input, button, textarea").remove()
                return@withContext AcademicProgramSearchPage(AcademicProgramParser.toProgram(document, program, userId))
            }

            val linked = document.select("a[href], iframe[src]").map { element ->
                element.absUrl(if (element.normalName() == "iframe") "src" else "href")
            }
            val scripted = document.select("a[href^=javascript:], [onclick], script:not([src])").flatMap { element ->
                val script = if (element.normalName() == "script") element.data()
                else "${element.attr("href")} ${element.attr("onclick")}"
                QuotedUrl.findAll(script).map { match ->
                    document.createElement("a").attr("href", match.groupValues[1].replace("&amp;", "&")).absUrl("href")
                }.toList()
            }
            val details = (linked + scripted).asSequence().filter(String::isNotBlank)
                .mapNotNull { runCatching { Url(it) }.getOrNull() }
                .filter { candidate ->
                    val path = candidate.encodedPath
                    candidate.protocol == url.protocol && candidate.host == url.host && candidate.port == url.port &&
                        (path.startsWith("/jsxsd/jspyfa/") || path.startsWith("/jsxsd/pyfa/")) &&
                        path != url.encodedPath && path.substringAfterLast('/') !in setOf(
                            "pyfa_find", "zypyfa_query", "pyfa_query", "pyfazd_query", "topyfamx"
                        )
                }.distinct().take(5).toList()
            AcademicProgramSearchPage(
                program = null,
                detailUrls = details,
                noResults = courseHeader != null || NoResults.containsMatchIn(document.body().text()),
            )
        }
}
