package com.chow.pomegranate.ui.component

import android.content.ClipData
import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.os.Environment
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import com.chow.pomegranate.service.ImageFile
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal actual fun rememberImageSaver(chooseLocation: Boolean): suspend (ImageFile, String) -> Boolean {
    val resolver = LocalContext.current.applicationContext.contentResolver
    if (chooseLocation) {
        val request = remember { DocumentRequest() }
        val picker = rememberLauncherForActivityResult(
            ActivityResultContracts.CreateDocument("image/png"), request::complete,
        )
        return { image, _ ->
            request.pick { picker.launch(image.name) }?.let { uri ->
                withContext(Dispatchers.IO) {
                    checkNotNull(resolver.openOutputStream(uri, "wt")).use { it.write(image.bytes) }
                }
                true
            } ?: false
        }
    }
    return remember(resolver) {
        { image, _ ->
            withContext(Dispatchers.IO) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, image.name)
                    put(MediaStore.Images.Media.MIME_TYPE, image.mimeType)
                    put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Pomegranate")
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val uri = checkNotNull(resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values))
                var published = false
                try {
                    checkNotNull(resolver.openOutputStream(uri)).use { it.write(image.bytes) }
                    val visible = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
                    check(resolver.update(uri, visible, null, null) == 1)
                    published = true
                } finally {
                    if (!published) runCatching { resolver.delete(uri, null, null) }
                }
                true
            }
        }
    }
}

internal actual fun ImageBitmap.encodePng(): ByteArray = ByteArrayOutputStream().use { output ->
    check(asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, output))
    output.toByteArray()
}

internal class SharedImageProvider : FileProvider()

internal actual val shareViaClipboard = false

@Composable
internal actual fun rememberImageSharer(): suspend (ImageFile) -> Unit {
    val context = LocalContext.current
    return remember(context) {
        { image ->
            val uri = withContext(Dispatchers.IO) {
                val directory = File(context.cacheDir, "shared-images")
                directory.mkdirs()
                val cutoff = System.currentTimeMillis() - 86_400_000L
                directory.listFiles()?.filter { it.lastModified() < cutoff }?.forEach { it.delete() }
                val file = File.createTempFile("Timetable-", ".png", directory)
                file.writeBytes(image.bytes)
                FileProvider.getUriForFile(context, "${context.packageName}.images", file)
            }
            val send = Intent(Intent.ACTION_SEND).apply {
                type = image.mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newUri(context.contentResolver, image.name, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(send, null))
        }
    }
}
