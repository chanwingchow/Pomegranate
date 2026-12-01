package com.chow.pomegranate.network

import com.chow.pomegranate.repository.AppPreferenceRepository
import com.chow.pomegranate.session.SecureStore
import com.chow.pomegranate.session.SecureStoreUnavailableException

enum class ConnectionPolicy { Automatic, Direct, Proxy }
data class SavedWebVpnConnection(
    val policy: ConnectionPolicy,
    val account: String?,
    val cookies: String?
)

interface WebVpnPersistence {
    suspend fun load(): SavedWebVpnConnection
    suspend fun policy(value: ConnectionPolicy)
    suspend fun save(account: String, cookies: String)
    /** Stop restoring the session. Account deletion also requires removing its stored Cookie. */
    suspend fun forget(account: String?, requireRemoval: Boolean = false)
}

internal class PreferenceWebVpnPersistence(
    private val preferences: AppPreferenceRepository,
    private val secrets: SecureStore
) : WebVpnPersistence {
    private fun cookieKey(account: String) = "webvpn:cookies:$account"
    override suspend fun load(): SavedWebVpnConnection {
        val policy = preferences.get("connection_policy")
            ?.let { runCatching { ConnectionPolicy.valueOf(it) }.getOrNull() }
            ?: ConnectionPolicy.Automatic
        val account = preferences.get("webvpn_account")
        return SavedWebVpnConnection(policy, account, account?.let { secrets.get(cookieKey(it)) })
    }

    override suspend fun policy(value: ConnectionPolicy) {
        preferences.set("connection_policy", value.name)
    }

    override suspend fun save(account: String, cookies: String) {
        try {
            secrets.put(cookieKey(account), cookies)
        } catch (_: SecureStoreUnavailableException) {
            // 系统凭据库不可用时，WebVPN 仍可在当前进程内使用。
            return
        }
        preferences.set("webvpn_account", account)
    }

    override suspend fun forget(account: String?, requireRemoval: Boolean) {
        if (account == null) return
        try {
            secrets.remove(cookieKey(account))
        } catch (failure: SecureStoreUnavailableException) {
            if (requireRemoval) throw failure
        }
        if (preferences.get("webvpn_account") == account) preferences.remove("webvpn_account")
    }
}
