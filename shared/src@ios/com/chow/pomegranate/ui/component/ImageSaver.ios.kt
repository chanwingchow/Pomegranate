package com.chow.pomegranate.ui.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import com.chow.pomegranate.service.ImageFile
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.impl.use
import platform.Foundation.NSData
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSUUID
import platform.Foundation.create
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UIKit.UIImage
import platform.UIKit.UIViewController
import platform.UIKit.popoverPresentationController
import platform.darwin.NSObject

@OptIn(ExperimentalForeignApi::class)
@Composable
internal actual fun rememberImageSaver(chooseLocation: Boolean): suspend (ImageFile, String) -> Boolean {
    val exporter = remember { ImageExporter() }
    return remember(exporter) { { image, _ -> exporter.save(image) } }
}

@OptIn(ExperimentalForeignApi::class)
private class ImageExporter {
    // UIKit holds document-picker delegates weakly.
    private var activeDelegate: UIDocumentPickerDelegateProtocol? = null

    suspend fun save(image: ImageFile): Boolean {
        val directory = Path(NSTemporaryDirectory(), NSUUID().UUIDString)
        val file = Path(directory, image.name)
        try {
            withContext(Dispatchers.IO) {
                SystemFileSystem.createDirectories(directory)
                SystemFileSystem.sink(file).buffered().use { it.write(image.bytes) }
            }
            val presenter = imagePresenter()
            return suspendCoroutine { continuation ->
                val delegate = object : NSObject(), UIDocumentPickerDelegateProtocol {
                    override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) {
                        continuation.resume(didPickDocumentsAtURLs.isNotEmpty())
                    }

                    override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) {
                        continuation.resume(false)
                    }
                }
                activeDelegate = delegate
                val picker = UIDocumentPickerViewController(
                    forExportingURLs = listOf(NSURL.fileURLWithPath(file.toString())),
                    asCopy = true,
                )
                picker.delegate = delegate
                presenter.presentViewController(picker, animated = true, completion = null)
            }
        } finally {
            activeDelegate = null
            withContext(NonCancellable + Dispatchers.IO) {
                SystemFileSystem.delete(file, mustExist = false)
                SystemFileSystem.delete(directory, mustExist = false)
            }
        }
    }
}

internal actual fun ImageBitmap.encodePng(): ByteArray =
    Image.makeFromBitmap(asSkiaBitmap()).use { image ->
        checkNotNull(image.encodeToData(EncodedImageFormat.PNG)).use { it.bytes }
    }

internal actual val shareViaClipboard = false

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
@Composable
internal actual fun rememberImageSharer(): suspend (ImageFile) -> Unit = remember {
    { file ->
        val data = file.bytes.usePinned {
            NSData.create(bytes = it.addressOf(0), length = file.bytes.size.toULong())
        }
        val image = checkNotNull(UIImage.imageWithData(data))
        val controller = UIActivityViewController(listOf(image), null)
        val presenter = imagePresenter()
        controller.popoverPresentationController?.apply {
            sourceView = presenter.view
            sourceRect = presenter.view.bounds
            permittedArrowDirections = 0uL
        }
        presenter.presentViewController(controller, animated = true, completion = null)
    }
}

private fun imagePresenter(): UIViewController {
    var presenter = checkNotNull(UIApplication.sharedApplication.keyWindow?.rootViewController)
    while (true) presenter = presenter.presentedViewController ?: return presenter
}
