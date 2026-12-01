package com.chow.pomegranate.service.academic.affairs.internal.parser

import com.chow.pomegranate.service.academic.affairs.model.GraduationAudit
import com.chow.pomegranate.service.academic.affairs.model.GraduationAuditItem
import com.chow.pomegranate.service.utils.resolveUrl
import com.fleeksoft.ksoup.Ksoup
import io.ktor.http.Url
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 毕业审核解析器。
 */
internal object GraduationAuditParser {
    /** 内嵌 JavaScript 代码首个字符串参数正则 */
    private val insetJavaScriptUrlRegex = Regex("\\('([^']*)'\\)")

    /**
     * 解析 [html] 为 [GraduationAudit]。
     *
     * @param html HTML
     * @param userId 学号
     */
    suspend fun parse(
        html: String,
        userId: String,
        lazyRequestUrl: () -> Url,
    ): GraduationAudit = withContext(Dispatchers.Default) {
        val document = Ksoup.parse(html)

        // #Form1 > table.Nsb_r_list.Nsb_table > tbody
        // 这里有两个 table，应该选第二个
        val tbody = document.getElementsByClass("Nsb_r_list Nsb_table")[1]
            .firstElementChild()!!

        // 毕业审核项
        val items = mutableListOf<GraduationAuditItem>()

        val rowLastIndex = tbody.childrenSize() - 1

        // #Form1 > table.Nsb_r_list.Nsb_table > tbody > tr，跳过表头
        for (rowIndex in 1..rowLastIndex) {
            val tr = tbody.child(rowIndex)

            if (tr.childrenSize() < 8) continue
            val href = tr.children().getOrNull(8)?.selectFirst("a[href]")?.attr("href").orEmpty()
            val urlString = insetJavaScriptUrlRegex.find(href)?.groupValues?.get(1)
                ?: href.takeUnless {
                    it.startsWith(
                        "javascript:",
                        ignoreCase = true
                    ) || it.startsWith("#")
                }.orEmpty()

            items += GraduationAuditItem(
                year = tr.child(0).text(),
                batchName = tr.child(1).text(),
                category = tr.child(2).text(),
                enrollmentMethod = tr.child(3).text(),
                degreeGpa = tr.child(4).text().toDoubleOrNull(),
                completionRate = tr.child(5).text(),
                enrollmentRate = tr.child(6).text(),
                note = tr.child(7).text().ifBlank { null },
                reportUrlString = if (urlString.isBlank()) "" else resolveUrl(
                    urlString,
                    lazyRequestUrl = lazyRequestUrl
                ),
            )
        }

        return@withContext GraduationAudit(
            userId = userId,
            items = items,
        )
    }
}