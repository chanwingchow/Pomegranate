package com.chow.pomegranate.session

import io.ktor.client.HttpClient
import io.ktor.http.Cookie

/**
 * 教务系统的原始 Http 客户端。
 *
 * 与安装了会话校验的 [HttpClient] 区分开：登录、登出与会话校验本身都必须走原始客户端，
 * 否则会在登录失效时递归触发重新登录。
 *
 * @property client 底层客户端
 */
class SessionApiClient(
    val client: HttpClient,
)

/** 手填验证码使用独立的直连 Cookie，提交时交给教务登录客户端。 */
class AcademicCaptchaSession(
    private val cookies: CookieStorage,
    private val fetchCaptcha: suspend () -> ByteArray,
) {
    internal suspend fun getCaptcha(): ByteArray {
        cookies.clear()
        return fetchCaptcha()
    }

    internal suspend fun takeCookies(): List<Cookie> {
        val result = cookies.snapshot()
        cookies.clear()
        return result
    }

    internal suspend fun clear() = cookies.clear()
}
