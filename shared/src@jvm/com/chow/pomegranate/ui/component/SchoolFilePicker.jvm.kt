package com.chow.pomegranate.ui.component

import androidx.compose.runtime.Composable
import java.awt.FileDialog
import java.awt.Frame
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import java.awt.datatransfer.UnsupportedFlavorException
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.io.asSource

@Composable
internal actual fun rememberSchoolFilePicker(exams: Boolean) = SchoolFilePicker(
    copiesToClipboard = true,
    share = { name, bytes ->
        val file = withContext(Dispatchers.IO) {
            val directory = Files.createTempDirectory("pomegranate-timetable-").toFile()
            directory.deleteOnExit()
            File(directory, name).apply {
                deleteOnExit()
                writeBytes(bytes)
            }
        }
        val contents = object : Transferable {
            override fun getTransferDataFlavors() = arrayOf(DataFlavor.javaFileListFlavor)
            override fun isDataFlavorSupported(flavor: DataFlavor) = flavor == DataFlavor.javaFileListFlavor
            override fun getTransferData(flavor: DataFlavor): Any {
                if (!isDataFlavorSupported(flavor)) throw UnsupportedFlavorException(flavor)
                return listOf(file)
            }
        }
        Toolkit.getDefaultToolkit().systemClipboard.setContents(contents, null)
    },
    open = {
        selectDocument(null)?.let { file ->
            withContext(Dispatchers.IO) { file.inputStream().asSource().readSchoolFile() }
        }
    },
    save = { name, bytes ->
        selectDocument(name)?.let { file ->
            withContext(Dispatchers.IO) {
                val temp = Files.createTempFile(file.absoluteFile.parentFile.toPath(), "school-", ".tmp")
                try {
                    Files.write(temp, bytes)
                    Files.move(temp, file.toPath(), REPLACE_EXISTING)
                } finally {
                    Files.deleteIfExists(temp)
                }
            }
            true
        } ?: false
    },
)

private fun selectDocument(name: String?): File? {
    val dialog = FileDialog(null as Frame?, "", if (name == null) FileDialog.LOAD else FileDialog.SAVE)
    return try {
        dialog.file = name
        dialog.isVisible = true
        dialog.file?.let { File(dialog.directory, it) }
    } finally {
        dialog.dispose()
    }
}
