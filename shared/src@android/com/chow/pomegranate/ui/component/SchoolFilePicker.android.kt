package com.chow.pomegranate.ui.component

import android.content.ClipData
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.io.asSource

@Composable
internal actual fun rememberSchoolFilePicker(exams: Boolean): SchoolFilePicker {
    val context = LocalContext.current
    val resolver = context.contentResolver
    val request = remember { DocumentRequest() }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument(), request::complete)
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json"), request::complete)
    return SchoolFilePicker(
        share = { name, bytes ->
            val uri = withContext(Dispatchers.IO) {
                val directory = File(context.cacheDir, "shared-timetables")
                directory.mkdirs()
                val cutoff = System.currentTimeMillis() - 86_400_000L
                directory.listFiles()?.filter { it.lastModified() < cutoff }?.forEach { it.deleteRecursively() }
                // Some receivers use the last URI segment instead of the display name.
                val folder = Files.createTempDirectory(directory.toPath(), "share-").toFile()
                val file = File(folder, name)
                file.writeBytes(bytes)
                FileProvider.getUriForFile(context, "${context.packageName}.timetables", file)
            }
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/json"
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newUri(resolver, name, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, null))
        },
        open = {
            val types = if (exams) arrayOf("application/vnd.ms-excel", "application/octet-stream")
            else arrayOf("application/json", "text/plain", "application/octet-stream")
            request.pick { open.launch(types) }?.let {
                withContext(Dispatchers.IO) { checkNotNull(resolver.openInputStream(it)).asSource().readSchoolFile() }
            }
        },
        save = { name, bytes ->
            request.pick { save.launch(name) }?.let {
                withContext(Dispatchers.IO) {
                    checkNotNull(resolver.openOutputStream(it, "wt")).use { stream -> stream.write(bytes) }
                }
                true
            } ?: false
        },
    )
}

internal class SchoolTimetableProvider : FileProvider()
