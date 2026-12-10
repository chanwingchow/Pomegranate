package com.chow.pomegranate.ui.component

import androidx.compose.ui.graphics.Color
import com.fleeksoft.ksoup.Ksoup
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class DocumentWebViewTest {
    @Test
    fun academicProgramFitButtonsShareOneSwitchForAllWideTables() {
        val row = "<tr>" + "<td>课程</td>".repeat(8) + "</tr>"
        val html = """
            <table id="first-wide">$row</table>
            <table id="small"><tr><td>小表</td></tr></table>
            <table id="second-wide">$row</table>
        """.trimIndent()
        val output = readerHtml(
            html, "", "", "", "",
            useAcademicProgramLayout = true,
            tableFitLabels = ReaderTableFitLabels("适宽", "恢复原宽"),
        )
        val body = Ksoup.parse(output.html).body()
        assertNotNull(body.selectFirst("main.pom-academic-program"))
        val switch = body.select("main > input.pom-fit-switch[type=checkbox]").single()
        val controls = body.select(".pom-program-content .pom-fit-table > label.pom-fit-label")
        assertEquals(listOf(switch.id(), switch.id()), controls.map { it.attr("for") })
        assertEquals(listOf("适宽", "适宽"), controls.map { it.selectFirst(".pom-fit-action")?.text() })
        assertEquals(listOf("恢复原宽", "恢复原宽"), controls.map { it.selectFirst(".pom-fit-restore")?.text() })
        assertContains(output.html, ".pom-fit-switch:checked ~ .pom-program-content .pom-fit-table > .pom-table > table")
        assertEquals(16, body.select(".pom-fit-table > .pom-table > table td").size)
        assertNull(body.getElementById("small")?.closest(".pom-fit-table"))
    }

    @Test
    fun academicProgramReflowsItsProseAndWrapsEachDataTableSeparately() {
        val html = """
            <link rel="stylesheet" href="https://school.example/jsxsd/framework/images/common.css">
            <form>
              <table id="tab1"><tr><td><input type="button" value="返回"></td></tr></table>
              <textarea id="test"></textarea>
              <div id="mxhDiv" style="height:500px"><table width="78%"><tbody>
                <tr><td><table id="nr"><tbody>
                  <tr align="center"><td><p>专业本科教学计划</p></td></tr>
                  <tr align="left"><td>
                    <p id="goals">培养目标</p>
                    <div style="overflow-x:auto"><table id="matrix" style="width:493.9pt">
                      <tr><td rowspan="2">毕业要求</td><td>培养目标</td></tr><tr><td>M</td></tr>
                    </table></div>
                    <p id="requirements">修读要求</p>
                  </td></tr>
                </tbody></table></td></tr>
                <tr><td><table id="mxh"><tr><th colspan="2">课程名称</th></tr></table></td></tr>
              </tbody></table></div>
            </form>
        """.trimIndent()
        val document = Ksoup.parse(readerHtml(html, "", "", "", "", useAcademicProgramLayout = true).html)

        assertNull(document.selectFirst("#mxhDiv, #nr, #tab1, textarea"))
        assertNull(document.selectFirst("link[href*='/jsxsd/framework/images/']"))
        assertNotNull(document.selectFirst("div[style='text-align:center'] > p"))
        assertNull(document.getElementById("goals")?.closest("table"))
        assertNull(document.getElementById("requirements")?.closest("table"))
        assertNotNull(document.selectFirst(".pom-table > #matrix td[rowspan=2]"))
        assertNotNull(document.selectFirst(".pom-table > #mxh th[colspan=2]"))
        assertEquals(2, document.select(".pom-table").size)
    }

    @Test
    fun removesEmptyBodyParagraphsAndPreservesTableStructure() {
        val document = Ksoup.parse(readerHtml(
            html = """
                <p><br></p><p>&nbsp;</p>
                <table><tr><th colspan="2">课程组</th></tr><tr><td rowspan="2">必修<br>选修</td><td>3</td></tr></table>
                <p>说明<br>下一行</p>
            """.trimIndent(),
            baseUrl = "",
            title = "培养方案",
            subtitle = "2025",
            style = "",
        ).html)

        assertEquals("培养方案", document.selectFirst("h1")?.text())
        assertEquals(1, document.select("main p").size)
        assertNotNull(document.selectFirst(".pom-table table th[colspan=2]"))
        assertNotNull(document.selectFirst("table td[rowspan=2] br"))
        assertNotNull(document.selectFirst("main p br"))
    }

    @Test
    fun resolvesResourcesAndKeepsDocumentAnchor() {
        val document = Ksoup.parse(readerHtml(
            html = """
                <link rel="stylesheet" href="/program.css"><p id="section">标题</p>
                <a href="#section">目录</a><a href="attachment.pdf" target="_blank">附件</a>
                <img src="photo.png"><iframe src="https://example.com"></iframe><script>ignored()</script>
            """.trimIndent(),
            baseUrl = "https://example.edu/notices/entry.htm",
            title = "",
            subtitle = "",
            style = "",
        ).html)

        assertEquals("https://example.edu/program.css", document.selectFirst("link")?.attr("href"))
        assertEquals("#section", document.selectFirst("a")?.attr("href"))
        assertEquals("https://example.edu/notices/attachment.pdf", document.select("a")[1].attr("href"))
        assertEquals("https://example.edu/notices/photo.png", document.selectFirst("img")?.attr("src"))
        assertNull(document.selectFirst("iframe, script, a[target]"))
    }

    @Test
    fun noticeSpacingUsesReaderLayoutAndRetainsSpacingInsideTables() {
        val document = Ksoup.parse(
            readerHtml(
                html = "<p style=\"text-align:right;text-indent:4in\"><span>&nbsp; &nbsp; 教务部</span></p>" +
                    "<table><tr><td>&nbsp; &nbsp; 日期</td></tr></table>",
                baseUrl = "",
                title = "通知",
                subtitle = "",
                style = "",
                useNoticeTypography = true,
            ).html,
        )

        val signature = assertNotNull(document.selectFirst(".pom-notice article p"))
        assertEquals("text-align:right;text-indent:4in", signature.attr("style"))
        assertEquals(" 教务部", signature.wholeText())
        assertEquals("\u00a0 \u00a0 日期", document.selectFirst("td")?.wholeText())
    }

    @Test
    fun removesImportedWhiteTextBackgroundAndAdaptsDarkText() {
        val document = Ksoup.parse(
            readerHtml(
                html = """
                    <p><span id="ordinary" style="background:#ffffff;color:#000000">正文</span></p>
                    <p><span id="emphasis" style="color:#c00000;font-weight:bold">注意</span></p>
                    <p><span id="highlight" style="background:#80ff80;color:#000000">标记</span></p>
                    <p><span id="inherited-highlight" style="background:rgb(255, 255, 0)">截止日期</span></p>
                """.trimIndent(),
                baseUrl = "",
                title = "",
                subtitle = "",
                style = "",
                useNoticeTypography = true,
                darkSurface = Color(0xff141318),
            ).html,
        )

        assertEquals("color: inherit", document.getElementById("ordinary")?.attr("style"))
        val emphasized = assertNotNull(document.getElementById("emphasis")).attr("style")
        assertContains(emphasized, "font-weight:bold")
        assertEquals(false, emphasized.contains("#c00000"))
        assertNotNull(document.selectFirst("#emphasis.pom-alert-text"))
        assertEquals("background:#80ff80;color:#000000", document.getElementById("highlight")?.attr("style"))
        assertNotNull(document.selectFirst("#inherited-highlight.pom-highlight"))
    }

    @Test
    fun removesRepeatedNoticeTitleThatSpansTwoSourceParagraphs() {
        val document = Ksoup.parse(
            readerHtml(
                html = "<p>教务〔2026〕1号</p><p><b>关于考试</b></p><p><b>安排的通知</b></p><p>正文。</p>",
                baseUrl = "",
                title = "关于考试安排的通知",
                subtitle = "2026-12-01",
                style = "",
                useNoticeTypography = true,
            ).html,
        )

        assertEquals("关于考试安排的通知", document.selectFirst(".pom-heading h1")?.text())
        assertEquals(listOf("教务〔2026〕1号", "正文。"), document.select("article p").map { it.text() })
    }

    @Test
    fun keepsAttachmentLinkWithTheSameTextAsTheNoticeTitle() {
        val document = Ksoup.parse(
            readerHtml(
                html = "<p><a href=\"/exam.pdf\">考试安排</a></p>",
                baseUrl = "https://example.edu/notice.htm",
                title = "考试安排",
                subtitle = "",
                style = "",
                useNoticeTypography = true,
            ).html,
        )

        assertEquals("https://example.edu/exam.pdf", document.selectFirst("article a")?.attr("href"))
    }

    @Test
    fun previewsStandaloneImagesAndKeepsLinksAndAttachmentIcons() {
        val reader = readerHtml(
            html = """
                <p><img src="/poster.png" alt="海报"></p>
                <a href="/details"><picture><img src="/linked.png"></picture></a>
                <img class="sudy-attachment-icon" src="/icon.gif"><a href="/exam.pdf">附件</a>
            """.trimIndent(),
            baseUrl = "https://example.edu/notice.htm",
            title = "通知",
            subtitle = "",
            style = "",
            useNoticeTypography = true,
            previewImages = true,
        )

        val document = Ksoup.parse(reader.html)
        assertEquals(listOf(DocumentImage("https://example.edu/poster.png", "海报")), reader.images)
        assertEquals("https://reader.pomegranate.invalid/image/0", document.selectFirst("p a")?.attr("href"))
        assertEquals("https://example.edu/details", document.selectFirst("a:has(picture)")?.attr("href"))
        assertNull(document.selectFirst(".sudy-attachment-icon")?.closest("a"))
        assertEquals("https://example.edu/exam.pdf", document.select("article a").last()?.attr("href"))
    }

    @Test
    fun placesPositionedNoticeImageAfterItsParagraphAndKeepsTableLayout() {
        val reader = readerHtml(
            html = """
                <p id="instructions"><span style="position:absolute;margin-left:180px"><img src="/qr.png"></span>扫描下方二维码。</p>
                <p id="signature">教务部</p>
                <table><tr><td><span style="position:absolute"><img src="/cell.png"></span></td></tr></table>
            """.trimIndent(),
            baseUrl = "https://example.edu/notice.htm",
            title = "通知",
            subtitle = "",
            style = "",
            useNoticeTypography = true,
            previewImages = true,
        )

        val document = Ksoup.parse(reader.html)
        val figure = assertNotNull(document.getElementById("instructions")?.nextElementSibling())
        assertEquals("figure", figure.normalName())
        assertNotNull(figure.selectFirst(".pom-positioned-media a img"))
        assertEquals("signature", figure.nextElementSibling()?.id())
        assertNull(document.selectFirst("table .pom-positioned-media"))
        assertEquals("https://example.edu/qr.png", reader.images.first().url)
    }
}
