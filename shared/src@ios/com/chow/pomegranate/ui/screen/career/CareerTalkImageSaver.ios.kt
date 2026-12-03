package com.chow.pomegranate.ui.screen.career

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.chow.pomegranate.service.career.CareerTalkImageFile
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.io.buffered
import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSUUID
import platform.UIKit.UIApplication
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.darwin.NSObject

@OptIn(ExperimentalForeignApi::class)
@Composable
internal actual fun rememberCareerTalkImageSaver(): suspend (CareerTalkImageFile, String) -> Boolean {
    val exporter = remember { CareerTalkImageExporter() }
    return remember(exporter) { { image, _ -> exporter.save(image) } }
}

@OptIn(ExperimentalForeignApi::class)
private class CareerTalkImageExporter {
    // UIKit holds document-picker delegates weakly.
    private var activeDelegate: UIDocumentPickerDelegateProtocol? = null

    suspend fun save(image: CareerTalkImageFile): Boolean {
        val directory = Path(NSTemporaryDirectory(), NSUUID().UUIDString)
        val file = Path(directory, image.name)
        try {
            withContext(Dispatchers.IO) {
                SystemFileSystem.createDirectories(directory)
                SystemFileSystem.sink(file).buffered().use { it.write(image.bytes) }
            }
            val root = checkNotNull(UIApplication.sharedApplication.keyWindow?.rootViewController)
            var presenter = root
            while (true) presenter = presenter.presentedViewController ?: break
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
