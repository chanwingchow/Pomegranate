package com.chow.pomegranate.ui.component

import com.fleeksoft.ksoup.Ksoup
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FallbackDocumentTest {
    @Test
    fun collapsesBlankLinesOutsideTablesAndKeepsImagePreviewLink() {
        val previewUrl = "${DocumentUrl}image/0"
        val html = """
            <p>正文<br><br><br>第二行</p>
            <table><tr><td>第一行<br><br>第二行</td></tr></table>
            <a href="$previewUrl"><img src="https://example.edu/image.png"></a>
        """.trimIndent()

        val body = Ksoup.parseBodyFragment(fallbackDocumentHtml(html, "图片预览")).body()

        assertEquals(1, body.select("p br").size)
        assertEquals(2, body.select("td br").size)
        assertEquals("图片预览", body.selectFirst("a[href=$previewUrl]")?.text())
        assertNull(body.selectFirst("a img"))
    }
}
