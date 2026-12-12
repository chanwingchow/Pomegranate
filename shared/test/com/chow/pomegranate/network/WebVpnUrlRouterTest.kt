package com.chow.pomegranate.network

import io.ktor.http.*
import kotlinx.coroutines.test.runTest
import kotlin.test.*

class WebVpnUrlRouterTest {
    @Test
    fun cardRedirectToGatewayLoginStaysOnTheGateway() = runTest {
        val router = WebVpnUrlRouter()
        val card = Url("https://cardsp.gdufe.edu.cn/plat/")
        val proxy = router.route(card, ConnectionMode.WebVpn)
        val path = "/frontend_static/frontend/login/cas_login.html"
        val login = router.redirect(proxy, path, ConnectionMode.WebVpn)
        assertTrue(router.isLoginPage(login))
        assertEquals(path, login.encodedPath)
        assertEquals(card.host, router.redirect(card, path, ConnectionMode.Direct).host)
    }

    @Test
    fun redirectReplacesPreviousQueryAndKeepsOnlyTheNewTicket() = runTest {
        val router = WebVpnUrlRouter()
        val old = Url("https://cardsp.gdufe.edu.cn/cas/callback?ticket=ST-test&extra=old#previous")
        for (mode in ConnectionMode.entries) {
            val routed = router.route(old, mode)
            for (location in listOf("/plat/?ticket=card-test", "https://cardsp.gdufe.edu.cn/plat/?ticket=card-test")) {
                val next = router.original(router.redirect(routed, location, mode))
                assertEquals(Url("https://cardsp.gdufe.edu.cn/plat/?ticket=card-test"), next)
            }
            val query = router.original(router.redirect(routed, "?a=1&a=2", mode))
            assertEquals(listOf("1", "2"), query.parameters.getAll("a"))
            assertNull(query.parameters["ticket"])
            val fragment = router.original(router.redirect(routed, "#section", mode))
            assertEquals(old.encodedQuery, fragment.encodedQuery)
            assertEquals("section", fragment.fragment)
        }
    }

    @Test
    fun matchesTheGatewaysPublishedVectors() = runTest {
        val router = WebVpnUrlRouter()
        assertEquals("LjIwMy4yMTUuMTY1LjE2MQ==", router.encode("http"))
        assertEquals(
            "LjIwNS4yMTguMTY5LjE2NS45NC4xNTMuMTk5LjE2NS4xOTkuMTUxLjk0LjE1OC4xNTEuMjE5Ljk5LjE0OS4yMTE=",
            router.encode("jwxt.gdufe.edu.cn")
        )
        assertNotEquals(router.encode("http"), WebVpnUrlRouter("sec.gdufe.edu.cn").encode("http"))
    }

    @Test
    fun keepsAbsolutePathsEncodedQueriesAndDuplicateParameters() = runTest {
        val router = WebVpnUrlRouter()
        val url = Url("http://jwxt.gdufe.edu.cn/jsxsd/x?a=%E4%B8%AD&x=a%2Bb%26c&dup=1&dup=2")
        val proxy = router.route(url, ConnectionMode.WebVpn)
        assertEquals("sec.gdufe.edu.cn", proxy.host)
        assertTrue(proxy.encodedPath.endsWith("/jsxsd/x"))
        assertEquals(listOf("1", "2"), proxy.parameters.getAll("dup"))
        assertEquals("a+b&c", proxy.parameters["x"])
        assertEquals(url, router.original(proxy))
        assertEquals(proxy, router.route(proxy, ConnectionMode.WebVpn))
        assertEquals(url, router.route(url, ConnectionMode.Direct))
        assertEquals(
            Url("https://jwc.gdufe.edu.cn/test"),
            router.route(Url("https://jwc.gdufe.edu.cn/test"), ConnectionMode.WebVpn)
        )
    }

    @Test
    fun rewritesRootRelativeRedirectsAgainstTheOriginalSite() = runTest {
        val router = WebVpnUrlRouter()
        val proxy =
            router.route(Url("http://jwxt.gdufe.edu.cn/jsxsd/a/start"), ConnectionMode.WebVpn)
        assertEquals(
            "/jsxsd/login",
            router.original(
                router.redirect(
                    proxy,
                    "/jsxsd/login",
                    ConnectionMode.WebVpn
                )
            ).encodedPath
        )
        assertEquals(
            "/jsxsd/a/next",
            router.original(router.redirect(proxy, "next", ConnectionMode.WebVpn)).encodedPath
        )
        assertEquals(
            "/rump_frontend/login/",
            router.redirect(proxy, "/rump_frontend/login/", ConnectionMode.WebVpn).encodedPath
        )
    }
}
