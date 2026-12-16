package com.chow.pomegranate.ui.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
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
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication
import platform.UIKit.UIViewController
import platform.UIKit.popoverPresentationController
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UniformTypeIdentifiers.UTTypeJSON
import platform.darwin.NSObject

@Composable
internal actual fun rememberSchoolFilePicker(exams: Boolean): SchoolFilePicker = remember(exams) {
    val documents = SchoolDocuments(exams)
    SchoolFilePicker(share = documents::share, open = documents::open, save = documents::save)
}

private class SchoolDocuments(private val exams: Boolean) {
    private var delegate: UIDocumentPickerDelegateProtocol? = null

    suspend fun open(): ByteArray? {
        val picker = UIDocumentPickerViewController(forOpeningContentTypes = listOf(if (exams) platform.UniformTypeIdentifiers.UTTypeData else UTTypeJSON), asCopy = true)
        val path = pick(picker)?.path ?: return null
        return withContext(Dispatchers.IO) {
            SystemFileSystem.source(Path(path)).readSchoolFile()
        }
    }

    suspend fun save(name: String, bytes: ByteArray) = withDocument(name, bytes) { url ->
        pick(UIDocumentPickerViewController(forExportingURLs = listOf(url), asCopy = true)) != null
    }

    @OptIn(ExperimentalForeignApi::class)
    suspend fun share(name: String, bytes: ByteArray) = withDocument(name, bytes) { url ->
        val presenter = presenter()
        val controller = UIActivityViewController(listOf(url), null)
        controller.popoverPresentationController?.apply {
            sourceView = presenter.view
            sourceRect = presenter.view.bounds
            permittedArrowDirections = 0uL
        }
        suspendCoroutine<Unit> { continuation ->
            controller.completionWithItemsHandler = { _, _, _, _ -> continuation.resume(Unit) }
            presenter.presentViewController(controller, animated = true, completion = null)
        }
    }

    private suspend fun <T> withDocument(name: String, bytes: ByteArray, action: suspend (NSURL) -> T): T {
        val directory = Path(NSTemporaryDirectory(), NSUUID().UUIDString)
        val file = Path(directory, name)
        try {
            withContext(Dispatchers.IO) {
                SystemFileSystem.createDirectories(directory)
                SystemFileSystem.sink(file).buffered().use { it.write(bytes) }
            }
            val url = NSURL.fileURLWithPath(file.toString())
            return action(url)
        } finally {
            withContext(NonCancellable + Dispatchers.IO) {
                SystemFileSystem.delete(file, mustExist = false)
                SystemFileSystem.delete(directory, mustExist = false)
            }
        }
    }

    private fun presenter(): UIViewController {
        var presenter = checkNotNull(UIApplication.sharedApplication.keyWindow?.rootViewController)
        while (true) presenter = presenter.presentedViewController ?: break
        return presenter
    }

    private suspend fun pick(picker: UIDocumentPickerViewController): NSURL? {
        val presenter = presenter()
        return suspendCoroutine { continuation ->
            delegate = object : NSObject(), UIDocumentPickerDelegateProtocol {
                override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) {
                    delegate = null
                    continuation.resume(didPickDocumentsAtURLs.firstOrNull() as? NSURL)
                }

                override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) {
                    delegate = null
                    continuation.resume(null)
                }
            }
            picker.delegate = delegate
            presenter.presentViewController(picker, animated = true, completion = null)
        }
    }
}
