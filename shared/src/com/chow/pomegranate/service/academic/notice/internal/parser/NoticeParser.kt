package com.chow.pomegranate.service.academic.notice.internal.parser

import com.chow.pomegranate.service.academic.notice.model.BasicNotice
import com.chow.pomegranate.service.academic.notice.model.Notice
import com.chow.pomegranate.service.utils.resolveUrl
import com.fleeksoft.ksoup.Ksoup
import com.fleeksoft.ksoup.select.Evaluator
import io.ktor.http.Url
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 教务通知解析器。
 */
internal object NoticeParser {
    /**
     * 将 [html] 解析为 [Notice]。
     *
     * @param html HTML
     * @param notice 教务通知
     * @param lazyRequestUrl 懒加载请求 URL
     */
    suspend fun parse(
        html: String,
        notice: BasicNotice,
        lazyRequestUrl: () -> Url,
    ): Notice = withContext(Dispatchers.Default) {
        val document = Ksoup.parse(html, baseUri = lazyRequestUrl().toString())

        val div =
            document.getElementById("d-container") ?: error("未找到通知正文，请在浏览器中查看。")

        // 这里其实是一个 div，有一个 pdfsrc 属性包含 PDF 链接
        val iframe = div.selectFirst(Evaluator.Class("wp_pdf_player"))

        if (iframe == null) {
            // 学校页面的外层还包含标题、发布时间、浏览次数和导航；阅读页已单独呈现标题与日期。
            val content = div.selectFirst(".wp_articlecontent, .v_news_content") ?: div
            // 正文附件通常使用 /_upload/... 相对地址，交给系统前必须补全。
            content.select("a[href]").forEach { link ->
                val absoluteUrl = link.absUrl("href")
                if (absoluteUrl.isNotBlank() && !link.attr("href").startsWith('#')) link.attr("href", absoluteUrl)
            }

            return@withContext Notice.Html(
                title = notice.title,
                date = notice.date,
                urlString = notice.urlString,
                html = content.html(),
            )
        } else {
            return@withContext Notice.Document(
                title = notice.title,
                date = notice.date,
                urlString = notice.urlString,
                pdfUrlString = resolveUrl(iframe.attr("pdfsrc"), lazyRequestUrl = lazyRequestUrl),
            )
        }
    }
}
