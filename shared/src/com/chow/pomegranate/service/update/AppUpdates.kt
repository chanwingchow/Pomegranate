package com.chow.pomegranate.service.update

import com.chow.pomegranate.Res
import com.chow.pomegranate.update_app_version_invalid
import com.chow.pomegranate.update_history_unavailable
import com.chow.pomegranate.update_package_download_failed
import com.chow.pomegranate.update_package_interrupted
import com.chow.pomegranate.update_package_invalid
import com.chow.pomegranate.update_release_info_failed
import com.chow.pomegranate.update_release_invalid
import dev.whyoleg.cryptography.CryptographyProvider
import dev.whyoleg.cryptography.algorithms.SHA256
import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.timeout
import io.ktor.client.request.accept
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.encodeURLPathPart
import io.ktor.utils.io.readAvailable
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.readString
import kotlinx.io.writeString
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.jetbrains.compose.resources.StringResource

internal const val PROJECT_URL = "https://github.com/chanwingchow/Pomegranate"
internal const val RELEASES_URL = "$PROJECT_URL/releases"
internal const val RELEASES_API = "https://api.github.com/repos/chanwingchow/Pomegranate/releases"
internal const val UPDATE_API = "$RELEASES_API/latest"
private const val MAX_PACKAGE_SIZE = 512L * 1024 * 1024
private const val MIN_PARALLEL_PACKAGE_SIZE = 8L * 1024 * 1024
private const val DOWNLOAD_BUFFER_SIZE = 256 * 1024
private val SHA256_DIGEST = Regex("sha256:([a-fA-F0-9]{64})")
private val PACKAGE_FILE = Regex("Pomegranate-[A-Za-z0-9.-]+")
private val downloadLock = Mutex()

internal enum class UpdateTarget(val packageSuffixes: List<String>) {
    AndroidArm64(listOf("android-arm64-v8a-release.apk", "android-release.apk")),
    AndroidOther(listOf("android-release.apk")),
    WindowsX64(listOf("windows-x64.msi", "windows-x64-portable.zip")),
    MacArm64(listOf("macos-arm64.dmg")),
    LinuxX64(listOf("linux-x64.deb")),
}

@Serializable
internal data class UpdatePackage(
    val name: String,
    val url: String,
    val bytes: Long,
    val sha256: String
) {
    val portable: Boolean get() = name.endsWith("-portable.zip")
}

@Serializable
internal data class AppRelease(
    val tag: String,
    val notes: String,
    val publishedAt: String?,
    val prerelease: Boolean,
    val downloadUrl: String? = null,
) {
    val version: String get() = tag.removePrefix("v")
    val page: String get() = "$RELEASES_URL/tag/${tag.encodeURLPathPart()}"

    fun isNewerThan(installedVersion: String): Boolean {
        val installed = AppVersion.parse(installedVersion) ?: return false
        return AppVersion.parse(tag)?.let { it > installed } == true
    }
}

@Serializable
internal data class AppUpdate(val release: AppRelease, val packages: List<UpdatePackage>)

internal class UpdateFailure(val reason: StringResource) : Exception(reason.key)

internal fun HttpClientConfig<*>.configureAppUpdateTimeouts() {
    install(HttpTimeout) {
        connectTimeoutMillis = 10_000
        requestTimeoutMillis = 15_000
        socketTimeoutMillis = 20_000
    }
}

internal class AppUpdates(
    private val client: HttpClient = HttpClient { configureAppUpdateTimeouts() },
    private val parallelClient: HttpClient? = null,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val files = SystemFileSystem
    private val sha256 by lazy { CryptographyProvider.Default.get(SHA256).hasher() }

    suspend fun latestUpdate(currentVersion: String, target: UpdateTarget?): AppUpdate? {
        val current = AppVersion.parse(currentVersion)
            ?: throw UpdateFailure(Res.string.update_app_version_invalid)
        val response = client.get(UPDATE_API) {
            accept(ContentType.parse("application/vnd.github+json"))
            header(HttpHeaders.CacheControl, "no-cache")
        }
        if (response.status == HttpStatusCode.NotFound) return null
        if (response.status != HttpStatusCode.OK) {
            throw UpdateFailure(Res.string.update_release_info_failed)
        }

        val release = json.decodeFromString<GitHubRelease>(response.bodyAsText())
        val version = AppVersion.parse(release.tag)
        if (version == null || version.prerelease || release.prerelease || release.draft) {
            throw UpdateFailure(Res.string.update_release_invalid)
        }
        if (version <= current) return null

        val packages = release.compatibleAssets(target).mapNotNull { asset ->
            val digest = asset.digest?.let(SHA256_DIGEST::matchEntire)?.groupValues?.get(1)
                ?: return@mapNotNull null
            UpdatePackage(asset.name, asset.url, asset.size, digest.lowercase())
        }
        // Prefer the new ABI-specific name while still recognizing existing releases.
        val compatible = if (target == UpdateTarget.AndroidArm64) packages.take(1) else packages
        return AppUpdate(release.toAppRelease(), compatible)
    }

    suspend fun releases(target: UpdateTarget? = null): List<AppRelease> {
        val releases = mutableListOf<AppRelease>()
        var page = 1
        do {
            val response = client.get(RELEASES_API) {
                accept(ContentType.parse("application/vnd.github+json"))
                parameter("per_page", 100)
                parameter("page", page++)
            }
            if (response.status != HttpStatusCode.OK) {
                throw UpdateFailure(Res.string.update_history_unavailable)
            }
            json.decodeFromString<List<GitHubRelease>>(response.bodyAsText())
                .filterNot { it.draft || it.tag.isBlank() }
                .mapTo(releases) {
                    it.toAppRelease(
                        downloadUrl = it.compatibleAssets(target).firstOrNull()?.url
                    )
                }
        } while (response.headers[HttpHeaders.Link]?.contains("rel=\"next\"") == true)
        return releases.distinctBy(AppRelease::tag).sortedByDescending(AppRelease::publishedAt)
    }

    suspend fun download(
        asset: UpdatePackage,
        directory: Path,
        onProgress: (UpdateDownloadProgress) -> Unit
    ): Path =
        downloadLock.withLock {
            withContext(Dispatchers.IO) {
                files.createDirectories(directory)
                val target = Path(directory, asset.name)
                if (files.metadataOrNull(target)?.size == asset.bytes) {
                    onProgress(UpdateDownloadProgress(asset.bytes, UpdateDownloadPhase.Verifying))
                    if (matches(target, asset)) {
                        files.delete(suffixPath(directory, asset), mustExist = false)
                        return@withContext target
                    }
                    files.delete(target)
                }

                val partial = partialPath(directory, asset)
                val suffix = suffixPath(directory, asset)
                completePartial(asset, partial, suffix, onProgress)
                onProgress(UpdateDownloadProgress(asset.bytes, UpdateDownloadPhase.Verifying))
                if (!matches(partial, asset)) {
                    files.delete(partial, mustExist = false)
                    files.delete(suffix, mustExist = false)
                    throw invalidPackage()
                }
                files.atomicMove(partial, target)
                files.delete(suffix, mustExist = false)
                target
            }
        }

    private suspend fun completePartial(
        asset: UpdatePackage,
        partial: Path,
        suffix: Path,
        onProgress: (UpdateDownloadProgress) -> Unit,
    ) {
        val saved = partBytes(partial, asset.bytes)
        if (saved == asset.bytes) return

        val split = asset.bytes / 2
        val savedSuffix = partBytes(suffix, asset.bytes - split)
        if (saved >= split && savedSuffix == asset.bytes - split) {
            appendSuffix(partial, suffix, saved - split, asset.bytes - saved)
            return
        }
        val secondClient = parallelClient
        if (secondClient != null && asset.bytes >= MIN_PARALLEL_PACKAGE_SIZE && saved <= split &&
            fetchParts(asset, partial, suffix, saved, savedSuffix, split, secondClient, onProgress)
        ) {
            appendSuffix(partial, suffix, 0, asset.bytes - split)
            return
        }

        val offset = partBytes(partial, asset.bytes)
        if (offset == asset.bytes) return
        val full = DownloadRange(partial, 0, asset.bytes)
        if (!fetch(client, asset, full, offset, DownloadProgress(offset, onProgress))) {
            if (!fetch(client, asset, full, 0, DownloadProgress(0, onProgress))) {
                throw UpdateFailure(Res.string.update_package_download_failed)
            }
        }
    }

    private suspend fun fetchParts(
        asset: UpdatePackage,
        partial: Path,
        suffix: Path,
        saved: Long,
        savedSuffix: Long,
        split: Long,
        secondClient: HttpClient,
        onProgress: (UpdateDownloadProgress) -> Unit,
    ): Boolean = try {
        coroutineScope {
            val progress = DownloadProgress(saved + savedSuffix, onProgress)
            val tail = async {
                if (!fetch(
                        secondClient,
                        asset,
                        DownloadRange(suffix, split, asset.bytes),
                        savedSuffix,
                        progress
                    )
                ) {
                    throw RangesUnavailable()
                }
            }
            if (!fetch(
                    client,
                    asset,
                    DownloadRange(partial, 0, split),
                    saved,
                    progress
                )
            ) throw RangesUnavailable()
            tail.await()
            true
        }
    } catch (_: RangesUnavailable) {
        // A completed prefix can still be resumed with a normal open-ended range.
        false
    }

    private suspend fun appendSuffix(partial: Path, suffix: Path, offset: Long, bytes: Long) {
        val coroutine = currentCoroutineContext()
        files.source(suffix).buffered().use { input ->
            input.skip(offset)
            files.sink(partial, append = true).buffered().use { output ->
                var remaining = bytes
                while (remaining > 0) {
                    coroutine.ensureActive()
                    val count = minOf(remaining, DOWNLOAD_BUFFER_SIZE.toLong())
                    output.write(input, count)
                    remaining -= count
                }
            }
        }
    }

    private suspend fun fetch(
        client: HttpClient,
        asset: UpdatePackage,
        part: DownloadRange,
        offset: Long,
        progress: DownloadProgress,
    ): Boolean {
        if (offset == part.length) return true
        val start = part.start + offset
        val bounded = part.length != asset.bytes
        val wantsRange = bounded || offset > 0
        return client.prepareGet(asset.url) {
            timeout { requestTimeoutMillis = Long.MAX_VALUE }
            header(HttpHeaders.AcceptEncoding, "identity")
            if (wantsRange) header(
                HttpHeaders.Range,
                if (bounded) "bytes=$start-${part.end - 1}" else "bytes=$start-"
            )
        }.execute { response ->
            val partialResponse = wantsRange && response.status == HttpStatusCode.PartialContent &&
                    response.headers[HttpHeaders.ContentRange] == "bytes $start-${part.end - 1}/${asset.bytes}"
            val fullResponse = !bounded && response.status == HttpStatusCode.OK
            if (!partialResponse && !fullResponse && wantsRange && response.status in RANGE_FALLBACK_STATUSES) {
                return@execute false
            }
            if (!partialResponse && !fullResponse) throw UpdateFailure(Res.string.update_package_download_failed)

            val input = response.bodyAsChannel()
            val buffer = ByteArray(DOWNLOAD_BUFFER_SIZE)
            var received = if (partialResponse) offset else 0L
            progress.received(received - offset, started = true)
            val coroutine = currentCoroutineContext()
            try {
                files.sink(part.file, append = received > 0).buffered().use { output ->
                    while (true) {
                        coroutine.ensureActive()
                        val read = input.readAvailable(buffer)
                        if (read < 0) break
                        received += read
                        if (received > part.length) throw invalidPackage()
                        output.write(buffer, 0, read)
                        progress.received(read.toLong())
                    }
                }
            } finally {
                if (received > part.length) files.delete(part.file, mustExist = false)
            }
            if (received < part.length) throw UpdateFailure(Res.string.update_package_interrupted)
            true
        }
    }

    suspend fun rememberDownload(directory: Path, download: PendingUpdateDownload) =
        withContext(Dispatchers.IO) {
            val previous = readDownload(directory)
            if (previous == download) return@withContext
            if (previous != null && previous.asset != download.asset) deletePackage(
                directory,
                previous.asset
            )
            files.createDirectories(directory)
            val temporary = Path(directory, "pending.tmp")
            files.sink(temporary).buffered().use { it.writeString(json.encodeToString(download)) }
            files.atomicMove(temporary, Path(directory, "pending.json"))
        }

    suspend fun savedDownload(directory: Path): PendingUpdateDownload? =
        withContext(Dispatchers.IO) { readDownload(directory) }

    suspend fun savedProgress(directory: Path, asset: UpdatePackage): Long =
        withContext(Dispatchers.IO) {
            val prefix = partBytes(partialPath(directory, asset), asset.bytes)
            val split = asset.bytes / 2
            val suffix = partBytes(suffixPath(directory, asset), asset.bytes - split)
            maxOf(prefix, minOf(prefix, split) + suffix)
        }

    suspend fun savedPackage(directory: Path, asset: UpdatePackage): Path? =
        withContext(Dispatchers.IO) {
            val target = Path(directory, asset.name)
            target.takeIf { matches(it, asset) }
        }

    suspend fun discardDownload(directory: Path, download: PendingUpdateDownload) =
        withContext(Dispatchers.IO) {
            if (readDownload(directory)?.asset == download.asset) {
                deletePackage(directory, download.asset)
                files.delete(Path(directory, "pending.json"), mustExist = false)
            }
        }

    private fun readDownload(directory: Path): PendingUpdateDownload? {
        val record = Path(directory, "pending.json")
        if (!files.exists(record)) return null
        val encoded = files.source(record).buffered().use { it.readString() }
        return runCatching { json.decodeFromString<PendingUpdateDownload>(encoded) }.getOrNull()
            ?.takeIf { download ->
                val asset = download.asset
                asset in download.update.packages && PACKAGE_FILE.matches(asset.name) && asset.bytes in 1..MAX_PACKAGE_SIZE &&
                        SHA256_DIGEST.matches("sha256:${asset.sha256}") &&
                        asset.url == "$PROJECT_URL/releases/download/${download.update.release.tag}/${asset.name}"
            }
    }

    private fun partialPath(directory: Path, asset: UpdatePackage) =
        Path(directory, "${asset.name}.part")

    private fun suffixPath(directory: Path, asset: UpdatePackage) =
        Path(directory, "${asset.name}.part.tail")

    private fun partBytes(path: Path, expectedSize: Long): Long =
        files.metadataOrNull(path)?.takeIf { it.isRegularFile && it.size in 1..expectedSize }?.size
            ?: 0L

    private fun deletePackage(directory: Path, asset: UpdatePackage) {
        files.delete(partialPath(directory, asset), mustExist = false)
        files.delete(suffixPath(directory, asset), mustExist = false)
        files.delete(Path(directory, asset.name), mustExist = false)
    }

    suspend fun verify(path: Path, asset: UpdatePackage) = withContext(Dispatchers.IO) {
        if (!matches(path, asset)) throw invalidPackage()
    }

    private fun matches(path: Path, asset: UpdatePackage): Boolean {
        val metadata = files.metadataOrNull(path) ?: return false
        if (!metadata.isRegularFile || metadata.size != asset.bytes) return false
        return sha256.createHashFunction().use { hash ->
            files.source(path).use(hash::update)
            hash.hashToByteArray().toHexString() == asset.sha256
        }
    }

    private fun invalidPackage() = UpdateFailure(Res.string.update_package_invalid)

    fun close() {
        client.close()
        parallelClient?.close()
    }
}

private val RANGE_FALLBACK_STATUSES = setOf(
    HttpStatusCode.OK, HttpStatusCode.PartialContent, HttpStatusCode.RequestedRangeNotSatisfiable,
)

private class RangesUnavailable : Exception()

private data class DownloadRange(val file: Path, val start: Long, val end: Long) {
    val length: Long get() = end - start
}

private class DownloadProgress(
    initial: Long,
    private val onProgress: (UpdateDownloadProgress) -> Unit
) {
    private val mutex = Mutex()
    private var total = initial
    private var sampledBytes = initial
    private var sampledAt = TimeSource.Monotonic.markNow()
    private var transferring = false

    init {
        onProgress(UpdateDownloadProgress(initial))
    }

    suspend fun received(bytes: Long, started: Boolean = false) = mutex.withLock {
        total += bytes
        val elapsed = sampledAt.elapsedNow()
        if (!transferring || (started && bytes != 0L)) {
            transferring = true
            sampledBytes = total
            sampledAt = TimeSource.Monotonic.markNow()
            onProgress(UpdateDownloadProgress(total, UpdateDownloadPhase.Transferring))
        } else if (elapsed >= 500.milliseconds) {
            val speed = (total - sampledBytes) * 1000 / elapsed.inWholeMilliseconds
            onProgress(UpdateDownloadProgress(total, UpdateDownloadPhase.Transferring, speed))
            sampledBytes = total
            sampledAt = TimeSource.Monotonic.markNow()
        }
    }
}

private val VERSION_PATTERN =
    Regex("""v?(0|[1-9]\d*)\.(0|[1-9]\d*)\.(0|[1-9]\d*)(-[0-9A-Za-z]+(?:[.-][0-9A-Za-z]+)*)?""")

private data class AppVersion(
    val major: Int,
    val minor: Int,
    val patch: Int,
    val prerelease: Boolean
) :
    Comparable<AppVersion> {
    override fun compareTo(other: AppVersion): Int = compareValuesBy(
        this, other, AppVersion::major, AppVersion::minor, AppVersion::patch, { !it.prerelease },
    )

    companion object {
        fun parse(value: String): AppVersion? {
            val parts = VERSION_PATTERN.matchEntire(value)?.groupValues ?: return null
            return AppVersion(
                parts[1].toIntOrNull() ?: return null,
                parts[2].toIntOrNull() ?: return null,
                parts[3].toIntOrNull() ?: return null,
                parts[4].isNotEmpty(),
            )
        }
    }
}

@Serializable
private data class GitHubRelease(
    @SerialName("tag_name") val tag: String,
    @SerialName("body") val notes: String? = null,
    @SerialName("published_at") val publishedAt: String? = null,
    val prerelease: Boolean = false,
    val draft: Boolean = false,
    val assets: List<GitHubAsset> = emptyList(),
) {
    fun toAppRelease(downloadUrl: String? = null) = AppRelease(
        tag,
        notes.orEmpty().trim(),
        publishedAt,
        prerelease || AppVersion.parse(tag)?.prerelease == true,
        downloadUrl,
    )

    fun compatibleAssets(target: UpdateTarget?): List<GitHubAsset> {
        val versionName = tag.removePrefix("v")
        val assetRoot = "$PROJECT_URL/releases/download/$tag"
        return target?.packageSuffixes.orEmpty().mapNotNull { suffix ->
            val name = "Pomegranate-$versionName-$suffix"
            assets.firstOrNull { asset ->
                asset.name == name && asset.url == "$assetRoot/$name" && asset.size in 1..MAX_PACKAGE_SIZE
            }
        }
    }
}

@Serializable
private data class GitHubAsset(
    val name: String,
    val size: Long,
    val digest: String? = null,
    @SerialName("browser_download_url") val url: String,
)
