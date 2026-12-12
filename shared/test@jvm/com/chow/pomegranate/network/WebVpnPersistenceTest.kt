package com.chow.pomegranate.network

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.chow.pomegranate.data.local.AppDatabase
import com.chow.pomegranate.repository.AppPreferenceRepository
import com.chow.pomegranate.session.SecureStore
import com.chow.pomegranate.session.SecureStoreUnavailableException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class WebVpnPersistenceTest {
    @Test
    fun lockedKeyringAllowsReconnectingWithoutRestoringTheOldAccount() = runBlocking {
        val database = Room.inMemoryDatabaseBuilder<AppDatabase>()
            .setDriver(BundledSQLiteDriver())
            .setQueryCoroutineContext(Dispatchers.IO)
            .build()
        val store = LockableStore()
        val persistence = PreferenceWebVpnPersistence(AppPreferenceRepository(database), store)
        val gateway = GatewayFixture()
        val vpn = WebVpnSession(persistence, gateway.router, gateway.engine())
        try {
            persistence.policy(ConnectionPolicy.Proxy)
            persistence.save("demo-user", "old-cookie")
            store.locked = true

            assertFailsWith<WebVpnLoginRequiredException> { vpn.connection(NetworkService.Academic) }
            assertEquals(WebVpnStage.Expired, vpn.state.value.stage)
            assertNull(persistence.load().account)

            vpn.begin("demo-user", "fake-password")
            vpn.submitVerification("123456")
            assertEquals(ConnectionMode.WebVpn, vpn.connection(NetworkService.Academic).mode)
            assertNull(persistence.load().account)
            assertFailsWith<SecureStoreUnavailableException> { vpn.forgetAccount("demo-user") }

            store.locked = false
            assertEquals("old-cookie", store.get("webvpn:cookies:demo-user"))
            vpn.forgetAccount("demo-user")
            assertNull(store.get("webvpn:cookies:demo-user"))
        } finally {
            vpn.close()
            database.close()
        }
    }
}

private class LockableStore : SecureStore {
    private val values = mutableMapOf<String, String>()
    var locked = false

    override fun get(key: String): String? = if (locked) null else values[key]

    override fun put(key: String, value: String) {
        if (locked) throw SecureStoreUnavailableException(IllegalStateException("Locked"))
        values[key] = value
    }

    override fun remove(key: String) {
        if (locked) throw SecureStoreUnavailableException(IllegalStateException("Locked"))
        values.remove(key)
    }
}
