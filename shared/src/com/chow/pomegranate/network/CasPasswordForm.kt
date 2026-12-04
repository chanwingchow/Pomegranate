package com.chow.pomegranate.network

import com.fleeksoft.ksoup.Ksoup

internal class CasPasswordForm(
    val action: String,
    private val fields: Map<String, String>,
    private val salt: String,
    private val execution: String,
) {
    suspend fun credentials(account: String, password: String): Map<String, String> = fields + mapOf(
        "username" to account,
        "password" to CasPasswordCipher.encrypt(password, salt),
        "execution" to execution,
        "_eventId" to "submit",
        "cllt" to "userNameLogin",
        "dllt" to "generalLogin",
        "captcha" to "",
    )

    companion object {
        fun parse(html: String): CasPasswordForm? {
            val form = Ksoup.parse(html).getElementById("pwdFromId") ?: return null
            val salt = form.getElementById("pwdEncryptSalt")?.attr("value") ?: return null
            val execution = form.getElementById("execution")?.attr("value") ?: return null
            return CasPasswordForm(
                action = form.attr("action"),
                fields = form.select("input[type=hidden][name]").associate { it.attr("name") to it.attr("value") },
                salt = salt,
                execution = execution,
            )
        }
    }
}
