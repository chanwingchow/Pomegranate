package com.chow.pomegranate.service.career

import com.fleeksoft.ksoup.Ksoup
import com.fleeksoft.ksoup.nodes.Element
import com.fleeksoft.ksoup.nodes.TextNode

internal data class CareerTalkBrochure(val html: String, val previewImages: List<CareerTalkBrochureImage>)

internal data class CareerTalkBrochureImage(val url: String, val description: String)

internal const val BrochureImageLink = "https://reader.pomegranate.invalid/career-image/"
private val NumberedParagraph = Regex("^\\d+[.．、)）]")
private val SentenceEnd = Regex("[。！？；：.!?;:][”’」』）)]*$")

internal fun parseCareerTalkBrochure(html: String, baseUrl: String): CareerTalkBrochure {
    val document = Ksoup.parse(html, baseUri = baseUrl)
    document.outputSettings().prettyPrint(false)
    val body = document.body()
    body.select("script, style, iframe").remove()
    joinWrappedNumberedParagraphs(body)
    body.select("a[href]").forEach { link ->
        val url = link.attr("href").takeIf { it.startsWith('#') } ?: link.webUrl("href")
        if (url != null) link.attr("href", url) else link.removeAttr("href")
    }
    val previewImages = buildList {
        body.select("img").forEach { image ->
            val url = image.webUrl("data-src") ?: image.webUrl("src")
            val description = image.attr("alt").trim()
            if (url == null) {
                if (description.isNotEmpty()) image.before(TextNode(description))
                image.remove()
            } else {
                image.attr("src", url)
                val link = image.closest("a")
                if (link?.hasAttr("href") != true) {
                    val previewUrl = "$BrochureImageLink$size"
                    if (link == null) image.wrap("<a href=\"$previewUrl\"></a>") else link.attr("href", previewUrl)
                    add(CareerTalkBrochureImage(url, description))
                }
            }
        }
    }
    val fragment = body.html().takeIf { body.hasText() || body.selectFirst("img, table, hr") != null }.orEmpty()
    return CareerTalkBrochure(fragment, previewImages)
}

private fun joinWrappedNumberedParagraphs(body: Element) {
    for (paragraph in body.select("p[style*=text-indent]")) {
        val style = paragraph.attr("style")
        var line = paragraph.text().trim()
        if (!NumberedParagraph.containsMatchIn(line) || paragraph.closest("table") != null) continue
        while (line.length >= 24 && !SentenceEnd.containsMatchIn(line)) {
            val next = paragraph.nextElementSibling() ?: break
            if (next.normalName() != "p" || next.attr("style") != style ||
                next.selectFirst("strong, b, a, img, br, ul, ol, table") != null
            ) break

            val continuation = next.text().trim()
            if (continuation.isEmpty() || NumberedParagraph.containsMatchIn(continuation) ||
                line.last() !in '\u3400'..'\u9fff' || continuation.first() !in '\u3400'..'\u9fff'
            ) break

            next.childNodes().toList().forEach { paragraph.appendChild(it) }
            next.remove()
            line = continuation
        }
    }
}

private fun Element.webUrl(attribute: String): String? = absUrl(attribute).takeIf {
    it.startsWith("https://", ignoreCase = true) || it.startsWith("http://", ignoreCase = true)
}
