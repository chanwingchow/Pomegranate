package com.chow.pomegranate.session

import com.chow.pomegranate.repository.TimetableTestSession
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class SessionClientTest {
    @Test
    fun queriesReplayOnceAndCourseMutationsNeverReplay() = runTest {
        var calls = 0
        var renewals = 0
        val session = object : SessionManager by TimetableTestSession() {
            override suspend fun refreshIfCurrent(owner: String, revision: Long) {
                renewals++
            }
        }
        val client = HttpClient(MockEngine {
            calls++
            respond(if (calls == 2) "exam data" else "<form action='LoginToXk'></form>")
        }) {
            installSessionCheck(lazyOf(session))
        }
        try {
            val base = "https://example.test/jsxsd"
            assertEquals("exam data", client.get("$base/xsks/xsksap_list").bodyAsText())
            assertEquals(2, calls)
            assertEquals(1, renewals)
            assertFailsWith<SessionExpiredException> { client.get("$base/xsxkkc/ggxxxkOper") }
            assertFailsWith<SessionExpiredException> { client.get("$base/xsxkjg/xstkOper") }
            assertEquals(4, calls)
            assertEquals(1, renewals)
            // 选课查询必须等仓库重新进入批次，不能在新的空会话里直接重放。
            assertFailsWith<SessionExpiredException> { client.get("$base/xsxk/xsxk_tzsm") }
            assertEquals(5, calls)
            assertEquals(2, renewals)
            assertFailsWith<SessionExpiredException> { client.get("$base/xsks/xsksap_list") }
            assertEquals(7, calls)
            assertEquals(3, renewals)
        } finally {
            client.close()
        }
    }
}
