package com.chow.pomegranate.ui.screen.career

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.chow.pomegranate.service.career.CareerTalkImageFile
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal actual fun rememberCareerTalkImageSaver(): suspend (CareerTalkImageFile, String) -> Boolean =
    remember { ::saveCareerTalkImage }

private suspend fun saveCareerTalkImage(image: CareerTalkImageFile, title: String): Boolean {
    val dialog = FileDialog(null as Frame?, title, FileDialog.SAVE).apply { file = image.name }
    val destination = try {
        dialog.isVisible = true
        dialog.file?.let { File(dialog.directory, it).toPath() }
    } finally {
        dialog.dispose()
    } ?: return false

    return withContext(Dispatchers.IO) {
        val temporary = Files.createTempFile(destination.parent, "pomegranate-image-", ".tmp")
        try {
            Files.write(temporary, image.bytes)
            try {
                Files.move(temporary, destination, REPLACE_EXISTING, ATOMIC_MOVE)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temporary, destination, REPLACE_EXISTING)
            }
        } finally {
            Files.deleteIfExists(temporary)
        }
        true
    }
}
