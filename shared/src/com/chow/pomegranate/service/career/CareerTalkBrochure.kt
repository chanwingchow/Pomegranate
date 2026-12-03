package com.chow.pomegranate.service.career

import com.fleeksoft.ksoup.Ksoup
import com.fleeksoft.ksoup.nodes.Element
import com.fleeksoft.ksoup.nodes.Node

internal sealed interface CareerTalkBrochureBlock {
    data class Html(val text: String) : CareerTalkBrochureBlock
    data class Image(val url: String, val description: String) : CareerTalkBrochureBlock
}

internal fun parseCareerTalkBrochure(html: String, baseUrl: String): List<CareerTalkBrochureBlock> {
    val body = Ksoup.parse(html, baseUri = baseUrl).body()
    body.select("script, style, iframe").forEach { it.remove() }
    body.select("a[href]").forEach { link ->
        val url = link.webUrl("href")
        if (url != null) link.attr("href", url) else link.removeAttr("href")
    }
    if (body.selectFirst("img") == null) {
        return body.html().takeIf(String::isNotBlank)?.let { listOf(CareerTalkBrochureBlock.Html(it)) }.orEmpty()
    }

    return buildList {
        val ancestors = mutableListOf<Element>()
        var fragment = body.shallowClone()
        var destination = fragment

        fun flushText() {
            if (fragment.hasText()) add(CareerTalkBrochureBlock.Html(fragment.html()))
            fragment = body.shallowClone()
            destination = fragment
            // Keep formatting, including enclosing links, when text continues after an image.
            for (ancestor in ancestors) {
                val wrapper = ancestor.shallowClone()
                destination.appendChild(wrapper)
                destination = wrapper
            }
        }

        fun visit(node: Node) {
            if (node is Element && node.normalName() == "img") {
                val url = node.webUrl("data-src") ?: node.webUrl("src")
                val description = node.attr("alt").trim()
                if (url != null) {
                    flushText()
                    add(CareerTalkBrochureBlock.Image(url, description))
                } else if (description.isNotEmpty()) destination.appendText(description)
            } else if (node is Element && node.selectFirst("img") != null) {
                ancestors.add(node)
                val wrapper = node.shallowClone()
                destination.appendChild(wrapper)
                destination = wrapper
                node.childNodes().forEach(::visit)
                destination = checkNotNull(destination.parent())
                ancestors.removeAt(ancestors.lastIndex)
            } else {
                destination.appendChild(node.clone())
            }
        }

        body.childNodes().forEach(::visit)
        if (fragment.hasText()) add(CareerTalkBrochureBlock.Html(fragment.html()))
    }
}

private fun Element.webUrl(attribute: String): String? = absUrl(attribute).takeIf {
    it.startsWith("https://", ignoreCase = true) || it.startsWith("http://", ignoreCase = true)
}
