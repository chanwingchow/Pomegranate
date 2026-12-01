package com.chow.pomegranate.service.update

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.io.files.Path
import okhttp3.ConnectionPool

internal fun updateDirectory(context: Context) =
    Path(File(context.filesDir, "app-updates").absolutePath)

private fun updateDownloadClient() = HttpClient(OkHttp) {
    configureAppUpdateTimeouts()
    // Keep byte ranges on separate connections even when the host offers HTTP/2.
    engine {
        val pool = ConnectionPool()
        config { connectionPool(pool) }
    }
}

internal class AndroidUpdateTransfer(
    val download: PendingUpdateDownload,
    val channelName: String,
    val notificationTitle: String,
) {
    val progress = MutableStateFlow(UpdateDownloadProgress())
    val result = CompletableDeferred<Path>()
    var job: Job? = null

    suspend fun pause() {
        if (active === this) active = null
        job?.cancelAndJoin()
        result.cancel()
    }

    companion object {
        // Service and UI access the active transfer on Main. The transfer's flows are thread safe.
        var active: AndroidUpdateTransfer? = null
    }
}

internal class UpdateDownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val manager = getSystemService(NotificationManager::class.java)
        val transfer = AndroidUpdateTransfer.active
        val appName = applicationInfo.loadLabel(packageManager).toString()
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL,
                transfer?.channelName ?: appName,
                NotificationManager.IMPORTANCE_LOW
            )
        )
        val notification = Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(transfer?.notificationTitle ?: appName)
            .setContentText(transfer?.download?.update?.release?.tag)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setProgress(0, 0, true)
        packageManager.getLaunchIntentForPackage(packageName)?.let { launch ->
            notification.setContentIntent(
                PendingIntent.getActivity(
                    this,
                    0,
                    launch,
                    PendingIntent.FLAG_IMMUTABLE
                )
            )
        }
        startForeground(
            NOTIFICATION,
            notification.build(),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        )
        if (transfer == null) stopSelf(startId)
        else if (transfer.job == null) {
            val job = scope.launch(start = CoroutineStart.LAZY) {
                val updates = AppUpdates(
                    client = updateDownloadClient(),
                    parallelClient = updateDownloadClient()
                )
                try {
                    val asset = transfer.download.asset
                    var lastPercent = -1
                    val path = updates.download(
                        asset,
                        updateDirectory(this@UpdateDownloadService)
                    ) { progress ->
                        transfer.progress.value = progress
                        val percent =
                            (progress.received * 100 / asset.bytes).toInt().coerceIn(0, 100)
                        if (percent != lastPercent) {
                            lastPercent = percent
                            if (manager.areNotificationsEnabled()) {
                                manager.notify(
                                    NOTIFICATION,
                                    notification.setProgress(100, percent, false).build()
                                )
                            }
                        }
                    }
                    transfer.result.complete(path)
                } catch (cancelled: CancellationException) {
                    transfer.result.cancel(cancelled)
                    throw cancelled
                } catch (error: Exception) {
                    transfer.result.completeExceptionally(error)
                } finally {
                    updates.close()
                    if (AndroidUpdateTransfer.active === transfer) AndroidUpdateTransfer.active =
                        null
                    stopSelf()
                }
            }
            transfer.job = job
            job.start()
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        scope.cancel()
        stopSelf(startId)
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private companion object {
        const val CHANNEL = "app_updates"
        const val NOTIFICATION = 1210
    }
}
