package com.chow.pomegranate.ui.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import com.chow.pomegranate.service.ImageFile
import java.awt.FileDialog
import java.awt.Frame
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import java.awt.datatransfer.UnsupportedFlavorException
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import javax.imageio.ImageIO
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image

@Composable
internal actual fun rememberImageSaver(chooseLocation: Boolean): suspend (ImageFile, String) -> Boolean =
    remember { ::saveImage }

private suspend fun saveImage(image: ImageFile, title: String): Boolean {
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

internal actual fun ImageBitmap.encodePng(): ByteArray =
    Image.makeFromBitmap(asSkiaBitmap()).use { image ->
        checkNotNull(image.encodeToData(EncodedImageFormat.PNG)).use { it.bytes }
    }

internal actual val shareViaClipboard = true

@Composable
internal actual fun rememberImageSharer(): suspend (ImageFile) -> Unit = remember {
    { file ->
        val image = withContext(Dispatchers.Default) { checkNotNull(ImageIO.read(file.bytes.inputStream())) }
        Toolkit.getDefaultToolkit().systemClipboard.setContents(object : Transferable {
            override fun getTransferDataFlavors() = arrayOf(DataFlavor.imageFlavor)
            override fun isDataFlavorSupported(flavor: DataFlavor) = flavor == DataFlavor.imageFlavor
            override fun getTransferData(flavor: DataFlavor): Any {
                if (!isDataFlavorSupported(flavor)) throw UnsupportedFlavorException(flavor)
                return image
            }
        }, null)
    }
}
