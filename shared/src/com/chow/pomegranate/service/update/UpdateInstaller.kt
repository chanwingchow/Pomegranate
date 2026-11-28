package com.chow.pomegranate.service.update

import androidx.compose.runtime.Composable
import com.chow.pomegranate.Res
import kotlinx.io.files.Path
import kotlinx.serialization.Serializable
import org.jetbrains.compose.resources.StringResource

internal enum class UpdateDownloadPhase { Connecting, Transferring, Verifying }

internal data class UpdateDownloadProgress(
    val received: Long = 0,
    val phase: UpdateDownloadPhase = UpdateDownloadPhase.Connecting,
    val bytesPerSecond: Long = 0,
)

@Serializable
internal data class PendingUpdateDownload(val update: AppUpdate, val asset: UpdatePackage)

internal data class UpdateFeedback(val resource: StringResource, val argument: String? = null)

internal interface UpdateInstaller {
    val target: UpdateTarget
    val directory: Path
    val openLabel: StringResource

    suspend fun download(
        updates: AppUpdates,
        download: PendingUpdateDownload,
        onProgress: (UpdateDownloadProgress) -> Unit,
    ): Path = updates.download(download.asset, directory, onProgress)

    suspend fun activeDownload(): PendingUpdateDownload? = null

    suspend fun pauseDownload() {}

    suspend fun open(path: Path): UpdateFeedback
}

@Composable
internal expect fun rememberUpdateInstaller(): UpdateInstaller?
