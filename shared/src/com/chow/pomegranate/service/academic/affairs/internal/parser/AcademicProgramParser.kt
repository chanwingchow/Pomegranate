package com.chow.pomegranate.service.academic.affairs.internal.parser

import com.chow.pomegranate.service.academic.affairs.model.AcademicProgram
import com.fleeksoft.ksoup.Ksoup
import com.fleeksoft.ksoup.nodes.Document
import com.fleeksoft.ksoup.nodes.Element
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 培养方案解析器。
 */
internal object AcademicProgramParser {
    /**
     * 解析 [html] 为 [AcademicProgram]。
     *
     * @param html HTML
     * @param userId 学号
     * @param baseUrl 培养方案的请求地址，用于解析相对链接
     */
    suspend fun parse(
        html: String,
        userId: String,
        baseUrl: String,
    ): AcademicProgram = withContext(Dispatchers.Default) {
        val document = Ksoup.parse(html, baseUri = baseUrl)
        val program = checkNotNull(document.selectFirst("form"))
        toProgram(document, program, userId)
    }

    internal fun toProgram(document: Document, program: Element, userId: String): AcademicProgram {
        if (program.html().isBlank()) return AcademicProgram(userId, "")

        // Keep the document styles with the cached fragment and resolve relative resources now.
        program.select("a[href], img[src], link[href]").forEach { element ->
            val attribute = if (element.normalName() == "img") "src" else "href"
            if (!element.attr(attribute).startsWith('#')) {
                element.absUrl(attribute).takeIf(String::isNotBlank)?.let { element.attr(attribute, it) }
            }
        }
        val styles = document.head().select("style, link[rel=stylesheet]").joinToString("\n") { style ->
            style.absUrl("href").takeIf(String::isNotBlank)?.let { style.attr("href", it) }
            style.outerHtml()
        }

        val content = if (program == document.body()) program.html() else program.outerHtml()
        return AcademicProgram(
            userId = userId,
            html = "<html><head>$styles</head><body>$content</body></html>",
        )
    }
}
