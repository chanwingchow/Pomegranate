package com.chow.pomegranate.ui.screen.career

import android.content.ContentValues
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.chow.pomegranate.service.career.CareerTalkImageFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal actual fun rememberCareerTalkImageSaver(): suspend (CareerTalkImageFile, String) -> Boolean {
    val resolver = LocalContext.current.applicationContext.contentResolver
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
