package com.chow.pomegranate.session

import com.github.javakeyring.Keyring
import com.github.javakeyring.KeyringStorageType
import kotlinx.serialization.json.Json
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.nio.file.StandardOpenOption.CREATE
import java.nio.file.StandardOpenOption.WRITE
import java.util.Base64
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

private const val TRANSFORMATION = "AES/GCM/NoPadding"
private const val TAG_LENGTH_BITS = 128
private const val IV_LENGTH_BYTES = 12
private const val KEY_ID_LENGTH_BYTES = 16
private const val KEYRING_SERVICE = "com.chow.pomegranate.secure_store"

actual fun createSecureStore(): SecureStore = JvmSecureStore(
    directory = Path.of(System.getProperty("user.home"), ".pomegranate"),
    keyring = SystemDesktopKeyring,
)

internal interface DesktopKeyring {
    fun read(id: UUID): SecretKey
    fun write(id: UUID, key: SecretKey)
}

private object SystemDesktopKeyring : DesktopKeyring {
    override fun read(id: UUID): SecretKey = withKeyring { keyring ->
        val bytes = Base64.getDecoder().decode(keyring.getPassword(KEYRING_SERVICE, id.toString()))
        require(bytes.size == 32) { "Invalid credential store key." }
        SecretKeySpec(bytes, "AES")
    }

    override fun write(id: UUID, key: SecretKey) {
        withKeyring { keyring ->
            keyring.setPassword(KEYRING_SERVICE, id.toString(), Base64.getEncoder().encodeToString(key.encoded))
        }
    }

    private fun <T> withKeyring(action: (Keyring) -> T): T {
        // 使用 macOS 登录钥匙串，兼容尚未配置 Developer ID 的桌面发行包。
        val keyring = if (System.getProperty("os.name").startsWith("Mac", ignoreCase = true)) {
            Keyring.create(KeyringStorageType.LEGACY_OSX_KEYCHAIN)
        } else {
            Keyring.create()
        }
        return keyring.use(action)
    }
}

/** 凭据密文保存在应用目录，AES 密钥由系统凭据库保管。 */
internal class JvmSecureStore(
    private val directory: Path,
    private val keyring: DesktopKeyring,
) : SecureStore {
    private val dataFile = directory.resolve("secure_store.v2.dat")
    private val legacyData = directory.resolve("secure_store.dat")
    private val legacyKey = directory.resolve("secure_store.key")

    override fun put(key: String, value: String) = putAll(mapOf(key to value))

    override fun putAll(values: Map<String, String>) = locked {
        if (values.isEmpty()) return@locked
        val current = load()
        val entries = current?.entries.orEmpty() + values
        if (current == null) {
            newStore(entries)
            deleteLegacyFiles()
        } else if (current.entries != entries) {
            write(current.copy(entries = entries))
        }
    }

    override fun get(key: String): String? = try {
        locked { load()?.entries?.get(key) }
    } catch (_: SecureStoreUnavailableException) {
        null
    }

    override fun remove(key: String) = locked {
        val current = load()
        if (current != null && key in current.entries) write(current.copy(entries = current.entries - key))
    }

    private fun load(): StoredCredentials? {
        if (!Files.notExists(dataFile)) {
            val current = readStore()
            // 上次可能在提交新文件后退出。确认能读取新文件后再继续清理旧文件。
            deleteLegacyFiles()
            return current
        }
        if (Files.notExists(legacyData)) return null

        val oldKey = SecretKeySpec(Files.readAllBytes(legacyKey), "AES")
        val plainText = decrypt(Files.readAllBytes(legacyData), oldKey, offset = 0)
        val entries = plainText.lineSequence().filter(String::isNotBlank).associate { line ->
            val separator = line.indexOf('\t')
            require(separator > 0) { "Invalid legacy credential entry." }
            line.substring(0, separator) to Base64.getDecoder()
                .decode(line.substring(separator + 1)).decodeToString()
        }

        val current = newStore(entries)
        check(readStore().entries == entries) { "Credential migration verification failed." }
        deleteLegacyFiles()
        return current
    }

    private fun deleteLegacyFiles() {
        Files.deleteIfExists(legacyKey)
        Files.deleteIfExists(legacyData)
        Files.deleteIfExists(directory.resolve("secure_store.dat.tmp"))
    }

    private fun newStore(entries: Map<String, String>): StoredCredentials {
        val id = UUID.randomUUID()
        val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        keyring.write(id, key)
        val storedKey = keyring.read(id)
        check(storedKey.encoded.contentEquals(key.encoded)) { "Credential store key verification failed." }
        return StoredCredentials(id, storedKey, entries).also(::write)
    }

    private fun readStore(): StoredCredentials {
        val payload = Files.readAllBytes(dataFile)
        require(payload.size >= KEY_ID_LENGTH_BYTES + IV_LENGTH_BYTES + TAG_LENGTH_BITS / 8)
        val header = ByteBuffer.wrap(payload)
        val id = UUID(header.long, header.long)
        val key = keyring.read(id)
        val entries = Json.decodeFromString<Map<String, String>>(decrypt(payload, key, KEY_ID_LENGTH_BYTES))
        return StoredCredentials(id, key, entries)
    }

    private fun decrypt(payload: ByteArray, key: SecretKey, offset: Int): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        val nonce = GCMParameterSpec(TAG_LENGTH_BITS, payload, offset, IV_LENGTH_BYTES)
        cipher.init(Cipher.DECRYPT_MODE, key, nonce)
        val start = offset + IV_LENGTH_BYTES
        return cipher.doFinal(payload, start, payload.size - start).decodeToString()
    }

    private fun write(credentials: StoredCredentials) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, credentials.key)
        val header = ByteBuffer.allocate(KEY_ID_LENGTH_BYTES)
            .putLong(credentials.id.mostSignificantBits)
            .putLong(credentials.id.leastSignificantBits)
            .array()
        val encrypted = cipher.doFinal(Json.encodeToString(credentials.entries).encodeToByteArray())
        val payload = ByteBuffer.wrap(header + cipher.iv + encrypted)

        val temporary = Files.createTempFile(directory, "secure_store.v2.", ".tmp")
        try {
            FileChannel.open(temporary, WRITE).use { channel ->
                while (payload.hasRemaining()) channel.write(payload)
                channel.force(true)
            }
            Files.move(temporary, dataFile, ATOMIC_MOVE, REPLACE_EXISTING)
        } finally {
            Files.deleteIfExists(temporary)
        }
    }

    private fun <T> locked(action: () -> T): T = synchronized(processLock) {
        try {
            Files.createDirectories(directory)
            FileChannel.open(directory.resolve("secure_store.lock"), CREATE, WRITE).use { channel ->
                channel.lock().use { action() }
            }
        } catch (failure: Exception) {
            throw SecureStoreUnavailableException(failure)
        } catch (failure: LinkageError) {
            throw SecureStoreUnavailableException(failure)
        }
    }

    private data class StoredCredentials(
        val id: UUID,
        val key: SecretKey,
        val entries: Map<String, String>,
    )

    private companion object {
        val processLock = Any()
    }
}
