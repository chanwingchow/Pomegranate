package com.chow.pomegranate.network

import com.fleeksoft.ksoup.Ksoup

internal class CasPasswordForm(
    val action: String,
    val requiresCaptcha: Boolean,
    val usesSliderCaptcha: Boolean,
    val errorMessage: String,
    private val fields: Map<String, String>,
    private val salt: String,
) {
    suspend fun credentials(account: String, password: String): Map<String, String> = fields + mapOf(
        "username" to account,
        "password" to CasPasswordCipher.encrypt(password, salt),
        "_eventId" to "submit",
        "cllt" to "userNameLogin",
        "dllt" to "generalLogin",
        "captcha" to "",
    )

    companion object {
        private val captchaRequired = Regex("""\bneedCaptcha\s*=\s*["']?(true|1)\b""", RegexOption.IGNORE_CASE)
        private val sliderCaptcha = Regex("""\bcaptchaSwitch\s*=\s*["']?2\b""")

        private val scriptCaptcha = Regex("""needCaptcha\s*=\s*"([^"]*)"""")
        fun parse(html: String, campusCard: Boolean = false): CasPasswordForm? {
            val page = Ksoup.parse(html)
            val form = page.selectFirst("form#pwdFromId") ?: page.selectFirst("form:has(input#pwdEncryptSalt)") ?: return null
            val salt = form.selectFirst("input#pwdEncryptSalt")?.attr("value")?.trim()?.takeIf(String::isNotEmpty)
                ?: return null
            val captcha = form.getElementById("captchaDiv")
            val visible = captcha != null && !captcha.hasClass("hide")
            return CasPasswordForm(
                action = form.attr("action"),
                requiresCaptcha = visible || if (campusCard) {
                    scriptCaptcha.find(html)?.groupValues?.get(1)?.trim()?.lowercase() in setOf("true", "1")
                } else captchaRequired.containsMatchIn(html),
                usesSliderCaptcha = sliderCaptcha.containsMatchIn(html),
                errorMessage = page.select("#showErrorTip, #formErrorTip2, #errorMsg, .auth_error")
                    .firstNotNullOfOrNull { it.text().takeIf(String::isNotBlank) }.orEmpty(),
                fields = form.select("input[type=hidden][name]")
                    .associate { it.attr("name") to it.attr("value") } - setOf("", "passwordText"),
                salt = salt,
            )
        }
    }
}
