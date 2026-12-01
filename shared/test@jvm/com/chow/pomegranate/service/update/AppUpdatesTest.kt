package com.chow.pomegranate.service.update

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import kotlinx.io.files.Path
import java.nio.file.Files
import java.security.MessageDigest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AppUpdatesTest {
    @Test
    fun comparesVersionNumbersAndOffersStableReleaseToSameVersionPrerelease() = runTest {
        val service = mockUpdates(release())
        try {
            assertNull(service.latestUpdate("1.10.0", UpdateTarget.AndroidArm64))
            assertNull(service.latestUpdate("1.11.0", UpdateTarget.AndroidArm64))
            assertNotNull(service.latestUpdate("1.9.9", UpdateTarget.AndroidArm64))
            assertNotNull(service.latestUpdate("1.10.0-beta.2", UpdateTarget.AndroidArm64))
        } finally {
            service.close()
        }
    }

    @Test
    fun listsPublishedVersionsAcrossPagesIncludingCurrentAndPrerelease() = runTest {
        val requestedPages = mutableListOf<String>()
        val service = AppUpdates(HttpClient(MockEngine) {
            engine {
                addHandler { request ->
                    val page = requireNotNull(request.url.parameters["page"])
                    requestedPages += page
                    assertEquals("100", request.url.parameters["per_page"])
                    val body = when (page) {
                        "1" -> listOf(release(), release(tag = "v1.11.0-beta.1", prerelease = true))
                        "2" -> listOf(
                            release(tag = "v1.9.0"),
                            release(tag = "v1.12.0", draft = true)
                        )

                        else -> error("Unexpected page $page")
                    }.joinToString(",", "[", "]")
                    val headers = if (page == "1") {
                        headersOf(HttpHeaders.Link, "<$RELEASES_API?page=2>; rel=\"next\"")
                    } else headersOf()
                    respond(body, HttpStatusCode.OK, headers)
                }
            }
        })
        try {
            val releases = service.releases()
            assertEquals(listOf("1", "2"), requestedPages)
            assertEquals(
                listOf("v1.10.0", "v1.11.0-beta.1", "v1.9.0"),
                releases.map(AppRelease::tag)
            )
            assertEquals("测试发布", releases.first().notes)
            assertEquals("2026-11-16T14:32:00Z", releases.first().publishedAt)
            assertTrue(releases[1].prerelease)
            assertFalse(releases[2].prerelease)
            assertEquals("$RELEASES_URL/tag/v1.9.0", releases[2].page)
        } finally {
            service.close()
        }
    }

    @Test
    fun onlyOffersMatchingAssetsWithTrustedUrlAndChecksum() = runTest {
        val service = mockUpdates(
            release(
                asset("android-arm64-v8a-release.apk"),
                asset("android-release.apk"),
                asset("windows-x64.msi"),
                asset("windows-x64-portable.zip"),
                asset("macos-arm64.dmg", root = "https://example.org"),
                asset("linux-x64.deb", digest = ""),
            )
        )
        try {
            suspend fun names(target: UpdateTarget?) =
                assertNotNull(
                    service.latestUpdate(
                        "1.9.0",
                        target
                    )
                ).packages.map(UpdatePackage::name)
            assertEquals(
                listOf("Pomegranate-1.10.0-android-arm64-v8a-release.apk"),
                names(UpdateTarget.AndroidArm64)
            )
            assertEquals(
                listOf("Pomegranate-1.10.0-android-release.apk"),
                names(UpdateTarget.AndroidOther)
            )
            assertEquals(2, names(UpdateTarget.WindowsX64).size)
            assertTrue(names(UpdateTarget.MacArm64).isEmpty())
            assertTrue(names(UpdateTarget.LinuxX64).isEmpty())
            assertTrue(names(null).isEmpty())
        } finally {
            service.close()
        }
    }

    @Test
    fun doesNotOfferArm64PackageToOtherAndroidDevices() = runTest {
        val service = mockUpdates(release(asset("android-arm64-v8a-release.apk")))
        try {
            val update = assertNotNull(service.latestUpdate("1.9.0", UpdateTarget.AndroidOther))
            assertTrue(update.packages.isEmpty())
        } finally {
            service.close()
        }
    }

    @Test
    fun verifiesContentAndNeverPromotesCorruptOrIncompleteDownloads() = runTest {
        val bytes = "test update".encodeToByteArray()
        val file = "Pomegranate-1.10.0-android-arm64-v8a-release.apk"
        val asset = UpdatePackage(
            file,
            "$PROJECT_URL/releases/download/v1.10.0/$file",
            bytes.size.toLong(),
            sha256(bytes)
        )
        val temp = Files.createTempDirectory("pomegranate-test-update").toFile()
        var responseBytes = bytes.dropLast(1).toByteArray()
        val service =
            AppUpdates(HttpClient(MockEngine) { engine { addHandler { respond(responseBytes) } } })
        try {
            val directory = Path(temp.absolutePath)
            val target = temp.resolve(file)
            assertFailsWith<UpdateFailure> { service.download(asset, directory) {} }
            assertFalse(target.exists())
            assertEquals((bytes.size - 1).toLong(), temp.resolve("$file.part").length())

            responseBytes = ByteArray(bytes.size)
            assertFailsWith<UpdateFailure> { service.download(asset, directory) {} }
            assertFalse(target.exists())
            assertFalse(temp.resolve("$file.part").exists())

            responseBytes = bytes
            val path = service.download(asset, directory) {}
            assertTrue(bytes.contentEquals(target.readBytes()))
            service.verify(path, asset)

            target.writeBytes(ByteArray(bytes.size))
            assertFailsWith<UpdateFailure> { service.verify(path, asset) }
            assertEquals(path, service.download(asset, directory) {})
            assertTrue(bytes.contentEquals(target.readBytes()))
        } finally {
            service.close()
            temp.deleteRecursively()
        }
    }

    @Test
    fun interruptedDownloadRestoresFromDiskAndRequestsOnlyMissingBytes() = runTest {
        val bytes = "test update".encodeToByteArray()
        val offset = 5
        val tag = "v1.10.0"
        val name = "Pomegranate-1.10.0-android-arm64-v8a-release.apk"
        val asset = UpdatePackage(
            name,
            "$PROJECT_URL/releases/download/$tag/$name",
            bytes.size.toLong(),
            sha256(bytes)
        )
        val pending = PendingUpdateDownload(
            AppUpdate(AppRelease(tag, "说明", null, false), listOf(asset)),
            asset
        )
        val temp = Files.createTempDirectory("pomegranate-resume-update").toFile()
        val directory = Path(temp.absolutePath)
        val firstClient = AppUpdates(HttpClient(MockEngine) {
            engine { addHandler { respond(bytes.copyOfRange(0, offset)) } }
        })
        val secondClient = AppUpdates(HttpClient(MockEngine) {
            engine {
                addHandler { request ->
                    assertEquals("bytes=$offset-", request.headers[HttpHeaders.Range])
                    assertEquals("identity", request.headers[HttpHeaders.AcceptEncoding])
                    respond(
                        bytes.copyOfRange(offset, bytes.size), HttpStatusCode.PartialContent,
                        headersOf(
                            HttpHeaders.ContentRange,
                            "bytes $offset-${bytes.lastIndex}/${bytes.size}"
                        )
                    )
                }
            }
        })
        try {
            firstClient.rememberDownload(directory, pending)
            assertFailsWith<UpdateFailure> { firstClient.download(asset, directory) {} }
            firstClient.close()
            assertEquals(pending, secondClient.savedDownload(directory))
            assertEquals(offset.toLong(), secondClient.savedProgress(directory, asset))
            val progress = mutableListOf<UpdateDownloadProgress>()
            val path = secondClient.download(asset, directory, progress::add)
            assertEquals(UpdateDownloadProgress(offset.toLong()), progress.first())
            assertEquals(UpdateDownloadPhase.Verifying, progress.last().phase)
            assertEquals(path, secondClient.savedPackage(directory, asset))
            assertTrue(bytes.contentEquals(temp.resolve(name).readBytes()))
            secondClient.discardDownload(directory, pending)
            assertNull(secondClient.savedDownload(directory))
            assertFalse(temp.resolve(name).exists())
        } finally {
            firstClient.close()
            secondClient.close()
            temp.deleteRecursively()
        }
    }

    @Test
    fun incompatibleRangeStartsFreshBeforePromotingPackage() = runTest {
        val bytes = "replacement".encodeToByteArray()
        val name = "Pomegranate-1.10.0-macos-arm64.dmg"
        val asset = UpdatePackage(
            name,
            "$PROJECT_URL/releases/download/v1.10.0/$name",
            bytes.size.toLong(),
            sha256(bytes)
        )
        val temp = Files.createTempDirectory("pomegranate-range-update").toFile()
        temp.resolve("$name.part").writeText("old")
        val requests = mutableListOf<String?>()
        val service = AppUpdates(HttpClient(MockEngine) {
            engine {
                addHandler { request ->
                    val range = request.headers[HttpHeaders.Range]
                    requests += range
                    if (range != null) respond(
                        bytes, HttpStatusCode.PartialContent,
                        headersOf(
                            HttpHeaders.ContentRange,
                            "bytes 0-${bytes.lastIndex}/${bytes.size}"
                        )
                    )
                    else respond(bytes)
                }
            }
        })
        try {
            service.download(asset, Path(temp.absolutePath)) {}
            assertEquals(listOf("bytes=3-", null), requests)
            assertTrue(bytes.contentEquals(temp.resolve(name).readBytes()))
        } finally {
            service.close()
            temp.deleteRecursively()
        }
    }

    @Test
    fun resumesBothRangesConcurrentlyAndVerifiesTheJoinedPackage() = runTest {
        val bytes = ByteArray(8 * 1024 * 1024) { (it % 251).toByte() }
        val split = bytes.size / 2
        val file = "Pomegranate-1.10.0-android-arm64-v8a-release.apk"
        val asset = UpdatePackage(
            file,
            "$PROJECT_URL/releases/download/v1.10.0/$file",
            bytes.size.toLong(),
            sha256(bytes)
        )
        val temp = Files.createTempDirectory("pomegranate-parallel-update").toFile()
        val directory = Path(temp.absolutePath)
        val prefixStarted = CompletableDeferred<Unit>()
        val suffixStarted = CompletableDeferred<Unit>()
        val prefixOffset = 79
        val suffixOffset = split + 137
        temp.resolve("$file.part").writeBytes(bytes.copyOfRange(0, prefixOffset))
        temp.resolve("$file.part.tail").writeBytes(bytes.copyOfRange(split, suffixOffset))
        val prefixClient = HttpClient(MockEngine) {
            engine {
                addHandler { request ->
                    assertEquals(
                        "bytes=$prefixOffset-${split - 1}",
                        request.headers[HttpHeaders.Range]
                    )
                    prefixStarted.complete(Unit)
                    withTimeout(5_000) { suffixStarted.await() }
                    respond(
                        bytes.copyOfRange(prefixOffset, split), HttpStatusCode.PartialContent,
                        headersOf(
                            HttpHeaders.ContentRange,
                            "bytes $prefixOffset-${split - 1}/${bytes.size}"
                        )
                    )
                }
            }
        }
        val suffixClient = HttpClient(MockEngine) {
            engine {
                addHandler { request ->
                    assertEquals(
                        "bytes=$suffixOffset-${bytes.lastIndex}",
                        request.headers[HttpHeaders.Range]
                    )
                    suffixStarted.complete(Unit)
                    withTimeout(5_000) { prefixStarted.await() }
                    respond(
                        bytes.copyOfRange(suffixOffset, bytes.size), HttpStatusCode.PartialContent,
                        headersOf(
                            HttpHeaders.ContentRange,
                            "bytes $suffixOffset-${bytes.lastIndex}/${bytes.size}"
                        )
                    )
                }
            }
        }
        val service = AppUpdates(prefixClient, suffixClient)
        try {
            val saved = (prefixOffset + suffixOffset - split).toLong()
            assertEquals(saved, service.savedProgress(directory, asset))
            val progress = mutableListOf<UpdateDownloadProgress>()
            val path = service.download(asset, directory, progress::add)
            assertEquals(UpdateDownloadProgress(saved), progress.first())
            assertEquals(path, service.savedPackage(directory, asset))
            assertFalse(temp.resolve("$file.part.tail").exists())
        } finally {
            service.close()
            temp.deleteRecursively()
        }
    }

    @Test
    fun fallsBackToAFullRequestWhenTheServerIgnoresBoundedRanges() = runTest {
        val bytes = ByteArray(8 * 1024 * 1024) { (it % 251).toByte() }
        val file = "Pomegranate-1.10.0-android-release.apk"
        val asset = UpdatePackage(
            file,
            "$PROJECT_URL/releases/download/v1.10.0/$file",
            bytes.size.toLong(),
            sha256(bytes)
        )
        val temp = Files.createTempDirectory("pomegranate-no-ranges").toFile()
        val directory = Path(temp.absolutePath)
        var fullRequests = 0
        val primary = HttpClient(MockEngine) {
            engine {
                addHandler { request ->
                    if (request.headers[HttpHeaders.Range] == null) {
                        fullRequests++
                        respond(bytes)
                    } else respond("")
                }
            }
        }
        val secondary = HttpClient(MockEngine) { engine { addHandler { respond("") } } }
        val service = AppUpdates(primary, secondary)
        try {
            val path = service.download(asset, directory) {}
            assertEquals(1, fullRequests)
            assertEquals(path, service.savedPackage(directory, asset))
            assertFalse(temp.resolve("$file.part.tail").exists())
        } finally {
            service.close()
            temp.deleteRecursively()
        }
    }

    @Test
    fun historyOffersTheMatchingOfficialAssetEvenWithoutAnUpdateChecksum() = runTest {
        val service = AppUpdates(HttpClient(MockEngine) {
            engine {
                addHandler {
                    respond(
                        listOf(
                            release(
                                asset("android-release.apk", digest = ""),
                                asset("macos-arm64.dmg", root = "https://example.org")
                            ),
                            release(asset("windows-x64.msi"), tag = "v1.9.0"),
                        ).joinToString(",", "[", "]")
                    )
                }
            }
        })
        try {
            val releases = service.releases(UpdateTarget.AndroidArm64)
            assertEquals(
                "$PROJECT_URL/releases/download/v1.10.0/Pomegranate-1.10.0-android-release.apk",
                releases[0].downloadUrl
            )
            assertNull(releases[1].downloadUrl)
            assertNull(service.releases(UpdateTarget.MacArm64).first().downloadUrl)
        } finally {
            service.close()
        }
    }

    private fun mockUpdates(body: String) = AppUpdates(HttpClient(MockEngine) {
        engine {
            addHandler { request ->
                assertEquals(UPDATE_API, request.url.toString())
                respond(body, HttpStatusCode.OK)
            }
        }
    })

    private fun release(
        vararg assets: String,
        tag: String = "v1.10.0",
        prerelease: Boolean = false,
        draft: Boolean = false
    ) =
        """{"tag_name":"$tag","body":"测试发布","published_at":"2026-11-16T14:32:00Z","prerelease":$prerelease,"draft":$draft,"assets":[${
            assets.joinToString(
                ","
            )
        }]}"""

    private fun asset(
        suffix: String,
        root: String = PROJECT_URL,
        digest: String = "sha256:${"a".repeat(64)}",
    ): String {
        val name = "Pomegranate-1.10.0-$suffix"
        return """{"name":"$name","size":11,"digest":"$digest","browser_download_url":"$root/releases/download/v1.10.0/$name"}"""
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).toHexString()
}
