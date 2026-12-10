package com.chow.pomegranate.service.academic.affairs.internal

import com.chow.pomegranate.network.OriginalServiceUrl
import com.chow.pomegranate.service.academic.affairs.api.AcademicAffairs
import com.chow.pomegranate.service.academic.affairs.internal.parser.AcademicAlertParser
import com.chow.pomegranate.service.academic.affairs.internal.parser.AcademicPlanParser
import com.chow.pomegranate.service.academic.affairs.internal.parser.AcademicProgramParser
import com.chow.pomegranate.service.academic.affairs.internal.parser.AcademicProgramSearchParser
import com.chow.pomegranate.service.academic.affairs.internal.parser.AcademicProgressParser
import com.chow.pomegranate.service.academic.affairs.internal.parser.GraduationAuditBatchParser
import com.chow.pomegranate.service.academic.affairs.internal.parser.GraduationAuditParser
import com.chow.pomegranate.service.academic.affairs.model.AcademicAlert
import com.chow.pomegranate.service.academic.affairs.model.AcademicPlan
import com.chow.pomegranate.service.academic.affairs.model.AcademicProgram
import com.chow.pomegranate.service.academic.affairs.model.AcademicProgramOption
import com.chow.pomegranate.service.academic.affairs.model.AcademicProgramSearchOptions
import com.chow.pomegranate.service.academic.affairs.model.AcademicProgramSearchParams
import com.chow.pomegranate.service.academic.affairs.model.AcademicProgress
import com.chow.pomegranate.service.academic.affairs.model.GraduationAudit
import com.chow.pomegranate.session.ACADEMIC_AFFAIRS_URL
import io.ktor.client.HttpClient
import io.ktor.client.plugins.timeout
import io.ktor.client.request.forms.submitForm
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.client.statement.readRawBytes
import io.ktor.client.statement.request
import io.ktor.http.HttpHeaders
import io.ktor.http.isSuccess
import io.ktor.http.parameters
import kotlinx.coroutines.flow.StateFlow

private const val ProgramSearchFormPath = "/jsxsd/jspyfa/pyfa_find"
private const val ProgramSearchQueryPath = "/jsxsd/jspyfa/zypyfa_query"

/**
 * 教务系统学业模块实现。
 */
internal class AcademicImpl(
    private val httpClient: HttpClient,
    private val userId: StateFlow<String?>,
) : AcademicAffairs.Academic {
    override suspend fun getAcademicPlan(): AcademicPlan {
        val html = httpClient.get("/jsxsd/pyfa/pyfa_query")
            .bodyAsText()

        return AcademicPlanParser.parse(html, userId = userId.requireAcademicUserId())
    }

    override suspend fun getAcademicProgress(isPrimary: Boolean): AcademicProgress {
        val html = httpClient.submitForm(
            "jsxsd/pyfa/xyjdcx",
            parameters {
                // 主修 0 或辅修 1
                append("xdlx", if (isPrimary) "0" else "1")
            },
        ) {
            parameter("type", "cx")
        }.bodyAsText()

        return AcademicProgressParser.parse(
            html,
            userId = userId.requireAcademicUserId(),
            isPrimary = isPrimary,
        )
    }

    override suspend fun getAcademicAlert(pageIndex: Int): AcademicAlert {
        val html = httpClient.submitForm(
            "/jsxsd/xsxj/xsyjxx.do",
            parameters {
                append("pageIndex", "$pageIndex")
            },
        ).bodyAsText()

        return AcademicAlertParser.parse(
            html,
            userId = userId.requireAcademicUserId(),
            requestedPageIndex = pageIndex
        )
    }

    override suspend fun getAcademicProgram(): AcademicProgram {
        val response = httpClient.get("/jsxsd/pyfa/pyfazd_query")
        return AcademicProgramParser.parse(
            html = response.bodyAsText(),
            userId = userId.requireAcademicUserId(),
            baseUrl = response.request.url.toString(),
        )
    }

    override suspend fun getAcademicProgramSearchOptions(): AcademicProgramSearchOptions {
        val response = httpClient.get(ProgramSearchFormPath)
        check(response.status.isSuccess()) { "培养方案查询表单请求失败（HTTP ${response.status.value}）。" }
        return AcademicProgramSearchParser.parseOptions(response.bodyAsText())
    }

    override suspend fun getAcademicProgramMajors(grade: String, college: String): List<AcademicProgramOption> {
        val response = submitProgramSearch(ProgramSearchFormPath, grade, college, major = "")
        check(response.status.isSuccess()) { "专业列表请求失败（HTTP ${response.status.value}）。" }
        return AcademicProgramSearchParser.parseMajors(response.bodyAsText())
    }

    override suspend fun searchAcademicProgram(params: AcademicProgramSearchParams): AcademicProgram {
        val response = submitProgramSearch(ProgramSearchQueryPath, params.grade, params.college, params.major)
        check(response.status.isSuccess()) { "培养方案查询失败（HTTP ${response.status.value}）。" }
        val owner = userId.requireAcademicUserId()
        val resultUrl = response.programServiceUrl()
        val page = AcademicProgramSearchParser.parsePage(response.bodyAsText(), owner, resultUrl)
        page.program?.let { return it }

        var noResults = page.noResults
        for (url in page.detailUrls) {
            val detail = httpClient.get(url) { header(HttpHeaders.Referrer, resultUrl.toString()) }
            if (!detail.status.isSuccess()) continue
            val parsed = AcademicProgramSearchParser.parsePage(detail.bodyAsText(), owner, detail.programServiceUrl())
            parsed.program?.let { return it }
            noResults = noResults || parsed.noResults
        }
        check(noResults) { "未能读取教务系统返回的培养方案。" }
        return AcademicProgram(owner, "")
    }

    private suspend fun submitProgramSearch(path: String, grade: String, college: String, major: String) =
        httpClient.submitForm(path, parameters {
            append("xsyx", college)
            append("xsnj", grade)
            append("xszy", major)
        }) {
            header(HttpHeaders.Referrer, "$ACADEMIC_AFFAIRS_URL$ProgramSearchFormPath")
        }

    private fun HttpResponse.programServiceUrl() = request.attributes.getOrNull(OriginalServiceUrl) ?: request.url

    override suspend fun getGraduationAudit(isPrimary: Boolean): GraduationAudit {
        val batchHtml = httpClient.get("/jsxsd/bygl/bybm")
            .bodyAsText()

        // 毕业审核批次
        val batches = GraduationAuditBatchParser.parse(batchHtml)
            .filter { it.id.isNotBlank() && it.id != "-1" && "请选择" !in it.name }
            .sortedByDescending { it.name }
        val minorBatches = batches.filter { "辅修" in it.name || "双学位" in it.name }
        val primaryBatches = (batches - minorBatches.toSet()).filter { "主修" in it.name }
        val batch = when {
            primaryBatches.isNotEmpty() || minorBatches.isNotEmpty() ->
                if (isPrimary) (batches - minorBatches.toSet()).firstOrNull() else minorBatches.firstOrNull()

            batches.size == 1 -> batches.first().takeIf { isPrimary }
            else -> batches.getOrNull(if (isPrimary) 1 else 0)
        } ?: return GraduationAudit(userId.requireAcademicUserId(), emptyList())

        val response = httpClient.submitForm(
            "/jsxsd/bygl/bybmcz.do",
            parameters {
                append("bybm", batch.id)
            },
        )
        val html = response.bodyAsText()

        return GraduationAuditParser.parse(html, userId = userId.requireAcademicUserId()) {
            response.request.url
        }
    }

    override suspend fun getGraduationAuditReport(urlString: String): ByteArray {
        return httpClient.get(urlString) {
            timeout {
                requestTimeoutMillis = 3000
            }
        }.readRawBytes()
    }
}
