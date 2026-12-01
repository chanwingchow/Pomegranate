package com.chow.pomegranate.ui.screen.main.me

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import com.chow.pomegranate.Res
import com.chow.pomegranate.avatar_save_failed
import com.chow.pomegranate.selected_image_unreadable
import java.io.File
import java.net.URI
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource

@Composable
actual fun rememberAvatarPicker(onResult: (AvatarPickResult) -> Unit): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val unreadable = stringResource(Res.string.selected_image_unreadable)
    val saveFailed = stringResource(Res.string.avatar_save_failed)
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching {
                        val directory = File(context.filesDir, "avatars").apply { mkdirs() }
                        val bytes =
                            context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                                ?: error(unreadable)
                        // 保留原始格式（PNG/JPEG/WebP），不重编码，避免有损压缩和透明通道丢失
                        val target =
                            File(directory, newLocalAvatarFileName(detectImageExtension(bytes)))
                        target.writeBytes(bytes)
                        AvatarPickResult.Selected(target.toURI().toString())
                    }.getOrElse { AvatarPickResult.Failed(saveFailed) }
                }
                onResult(result)
            }
        }
    return remember(launcher) {
        { launcher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
    }
}

actual suspend fun deleteLocalAvatar(uri: String) {
    runCatching { File(URI(uri)).delete() }
}
