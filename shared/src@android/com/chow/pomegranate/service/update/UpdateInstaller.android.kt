package com.chow.pomegranate.service.update

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import com.chow.pomegranate.Res
import com.chow.pomegranate.allow_install_from_app
import com.chow.pomegranate.confirm_system_installation
import com.chow.pomegranate.i18n.AppLanguage
import com.chow.pomegranate.i18n.LocalAppLanguage
import com.chow.pomegranate.i18n.text
import com.chow.pomegranate.install_update
import com.chow.pomegranate.update_android_package_invalid
import com.chow.pomegranate.update_background_start_failed
import com.chow.pomegranate.update_installed_signature_mismatch
import com.chow.pomegranate.update_notification_title
import com.chow.pomegranate.update_notifications
import com.chow.pomegranate.update_package_mismatch
import com.chow.pomegranate.update_system_installer_missing
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.io.files.Path

@Composable
internal actual fun rememberUpdateInstaller(): UpdateInstaller? {
    val context = LocalContext.current.applicationContext
    val language = rememberUpdatedState(LocalAppLanguage.current)
    return remember(context) { AndroidUpdateInstaller(context) { language.value } }
}

internal class UpdateFileProvider : FileProvider()

private class AndroidUpdateInstaller(
    private val context: Context,
    private val language: () -> AppLanguage
) : UpdateInstaller {
    override val target = if ("arm64-v8a" in Build.SUPPORTED_ABIS) {
        UpdateTarget.AndroidArm64
    } else {
        UpdateTarget.AndroidOther
    }
    override val directory = updateDirectory(context)
    override val openLabel = Res.string.install_update

    override suspend fun activeDownload(): PendingUpdateDownload? =
        withContext(Dispatchers.Main.immediate) {
            AndroidUpdateTransfer.active?.download
        }

    override suspend fun download(
        updates: AppUpdates,
        download: PendingUpdateDownload,
        onProgress: (UpdateDownloadProgress) -> Unit,
    ): Path = coroutineScope {
        val transfer = withContext(Dispatchers.Main.immediate) {
            AndroidUpdateTransfer.active?.takeIf { it.download == download }
                ?: AndroidUpdateTransfer(
                    download,
                    language().text(Res.string.update_notifications),
                    language().text(Res.string.update_notification_title),
                ).also {
                    check(AndroidUpdateTransfer.active == null)
                    AndroidUpdateTransfer.active = it
                    try {
                        context.startForegroundService(
                            Intent(
                                context,
                                UpdateDownloadService::class.java
                            )
                        )
                    } catch (error: RuntimeException) {
                        AndroidUpdateTransfer.active = null
                        throw UpdateFailure(Res.string.update_background_start_failed)
                    }
                }
        }
        val observer = launch { transfer.progress.collect(onProgress) }
        try {
            transfer.result.await()
        } finally {
            observer.cancel()
        }
    }

    override suspend fun pauseDownload() {
        withContext(Dispatchers.Main.immediate) { AndroidUpdateTransfer.active?.pause() }
    }

    override suspend fun open(path: Path): UpdateFeedback {
        val manager = context.packageManager
        val file = File(path.toString())
        withContext(Dispatchers.IO) { validateApk(manager, file) }

        if (!manager.canRequestPackageInstalls()) {
            context.startActivity(
                Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.fromParts("package", context.packageName, null)
                )
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            return UpdateFeedback(Res.string.allow_install_from_app)
        }

        val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", file)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, APK_MIME)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)

        @Suppress("DEPRECATION")
        val installer = manager.queryIntentActivities(
            intent,
            PackageManager.MATCH_SYSTEM_ONLY or PackageManager.MATCH_DEFAULT_ONLY
        )
            .firstOrNull()?.activityInfo
            ?: throw UpdateFailure(Res.string.update_system_installer_missing)
        intent.component = ComponentName(installer.packageName, installer.name)
        context.startActivity(intent)
        return UpdateFeedback(Res.string.confirm_system_installation)
    }

    @Suppress("DEPRECATION")
    private fun validateApk(manager: PackageManager, file: File) {
        val installed =
            manager.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        val update = manager.getPackageArchiveInfo(
            file.absolutePath,
            PackageManager.GET_SIGNING_CERTIFICATES
        )
            ?: throw UpdateFailure(Res.string.update_android_package_invalid)
        val updateSignatures = update.signingInfo?.apkContentsSigners.orEmpty().toSet()
        if (update.packageName != context.packageName || update.longVersionCode <= installed.longVersionCode) {
            throw UpdateFailure(Res.string.update_package_mismatch)
        }
        val signatures = installed.signingInfo?.apkContentsSigners.orEmpty().toSet()
        if (signatures.isEmpty() || updateSignatures != signatures) {
            throw UpdateFailure(Res.string.update_installed_signature_mismatch)
        }
    }
}

private const val APK_MIME = "application/vnd.android.package-archive"
