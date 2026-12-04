package com.chow.pomegranate.session

/**
 * 平台安全存储。
 *
 * 用于保存密码等敏感凭据，避免与业务数据一同落库：
 * - Android：`AndroidKeyStore` 生成 AES-GCM 密钥，密文存入 `SharedPreferences`；
 * - iOS：Keychain；
 * - JVM：操作系统凭据库保存 AES-GCM 密钥，应用目录只保存密文。
 */
interface SecureStore {
    /** 保存 [value]。 */
    fun put(
        key: String,
        value: String,
    )

    /** 保存同一次登录产生的凭据。 */
    fun putAll(values: Map<String, String>) {
        for ((key, value) in values) put(key, value)
    }

    /** 返回 [key] 对应的值，不存在或解密失败时返回 `null`。 */
    fun get(key: String): String?

    /** 删除 [key]。 */
    fun remove(key: String)
}

internal class SecureStoreUnavailableException(cause: Throwable) : IllegalStateException(
    "无法访问本地凭据存储。请解锁系统凭据库后重试，或取消保存账号。",
    cause,
)

/** 返回当前平台的安全存储。 */
expect fun createSecureStore(): SecureStore
