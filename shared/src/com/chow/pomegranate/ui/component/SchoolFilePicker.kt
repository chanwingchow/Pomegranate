package com.chow.pomegranate.ui.component

import androidx.compose.runtime.Composable
import com.chow.pomegranate.repository.MAX_SCHOOL_FILE_BYTES
import kotlinx.io.RawSource
import kotlinx.io.buffered
import kotlinx.io.readByteArray

internal class SchoolFilePicker(
    val copiesToClipboard: Boolean = false,
    val share: suspend (String, ByteArray) -> Unit,
    val open: suspend () -> ByteArray?,
    val save: suspend (String, ByteArray) -> Boolean,
)

@Composable
internal expect fun rememberSchoolFilePicker(exams: Boolean = false): SchoolFilePicker

internal fun RawSource.readSchoolFile() = buffered().use {
    require(!it.request(MAX_SCHOOL_FILE_BYTES.toLong() + 1))
    it.readByteArray()
}
