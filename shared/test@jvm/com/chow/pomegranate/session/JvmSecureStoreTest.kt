package com.chow.pomegranate.session

import java.nio.file.Files
import java.nio.file.Path
import java.util.Base64
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull

class JvmSecureStoreTest {
    @Test
    fun newCredentialsAreAvailableAfterRestartWithTheSameKeyring() = withDirectory { directory ->
        val keyring = TestDesktopKeyring()
        JvmSecureStore(directory, keyring).putAll(
            mapOf("student" to "a password with\nmultiple lines", "cookie:student" to "session-cookie")
        )
        val reopened = JvmSecureStore(directory, keyring)
        assertEquals("a password with\nmultiple lines", reopened.get("student"))
        assertEquals("session-cookie", reopened.get("cookie:student"))
        assertFalse(Files.exists(directory.resolve("secure_store.key")))
        assertNull(JvmSecureStore(directory, TestDesktopKeyring()).get("student"))

        reopened.remove("student")
        assertNull(JvmSecureStore(directory, keyring).get("student"))
    }

    @Test
    fun migratesAllCredentialsAndCleansUpLegacyFiles() = withDirectory { directory ->
        writeLegacyStore(directory, mapOf("student" to "password", "cookie:student" to "cookie"))
        Files.writeString(directory.resolve("secure_store.dat.tmp"), "old temporary file")
        val keyring = TestDesktopKeyring()

        assertEquals("password", JvmSecureStore(directory, keyring).get("student"))
        assertEquals("cookie", JvmSecureStore(directory, keyring).get("cookie:student"))
        assertFalse(Files.exists(directory.resolve("secure_store.key")))
        assertFalse(Files.exists(directory.resolve("secure_store.dat")))
        assertFalse(Files.exists(directory.resolve("secure_store.dat.tmp")))
    }

    @Test
    fun lockedKeyringKeepsLegacyFilesForARetry() = withDirectory { directory ->
        writeLegacyStore(directory, mapOf("student" to "password"))
        val legacyKey = directory.resolve("secure_store.key")
        val legacyData = directory.resolve("secure_store.dat")
        val originalKey = Files.readAllBytes(legacyKey)
        val originalData = Files.readAllBytes(legacyData)
        val keyring = TestDesktopKeyring().apply { locked = true }
        val store = JvmSecureStore(directory, keyring)

        assertNull(store.get("student"))
        assertFailsWith<SecureStoreUnavailableException> { store.put("other", "password") }
        assertContentEquals(originalKey, Files.readAllBytes(legacyKey))
        assertContentEquals(originalData, Files.readAllBytes(legacyData))
        assertFalse(Files.exists(directory.resolve("secure_store.v2.dat")))

        keyring.locked = false
        assertEquals("password", store.get("student"))
        assertFalse(Files.exists(legacyKey))
    }

    @Test
    fun unreadableNewFileIsPreservedWhenSavingOrRemoving() = withDirectory { directory ->
        val keyring = TestDesktopKeyring()
        val store = JvmSecureStore(directory, keyring)
        store.put("student", "password")
        val file = directory.resolve("secure_store.v2.dat")
        val damaged = Files.readAllBytes(file).apply {
            this[lastIndex] = (last().toInt() xor 1).toByte()
        }
        Files.write(file, damaged)

        assertNull(store.get("student"))
        assertFailsWith<SecureStoreUnavailableException> { store.put("other", "password") }
        assertFailsWith<SecureStoreUnavailableException> { store.remove("student") }
        assertContentEquals(damaged, Files.readAllBytes(file))
    }

    private fun writeLegacyStore(directory: Path, entries: Map<String, String>) {
        val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key) }
        val content = entries.entries.joinToString("\n") { (name, value) ->
            "$name\t${Base64.getEncoder().encodeToString(value.encodeToByteArray())}"
        }
        Files.write(directory.resolve("secure_store.key"), key.encoded)
        Files.write(directory.resolve("secure_store.dat"), cipher.iv + cipher.doFinal(content.encodeToByteArray()))
    }

    private fun withDirectory(test: (Path) -> Unit) {
        val directory = Files.createTempDirectory("pomegranate-secure-store-test")
        try {
            test(directory)
        } finally {
            directory.toFile().deleteRecursively()
        }
    }

    private class TestDesktopKeyring : DesktopKeyring {
        private val keys = mutableMapOf<UUID, SecretKey>()
        var locked = false

        override fun read(id: UUID): SecretKey {
            check(!locked) { "Keyring is locked." }
            return keys.getValue(id)
        }

        override fun write(id: UUID, key: SecretKey) {
            check(!locked) { "Keyring is locked." }
            keys[id] = key
        }
    }
}
