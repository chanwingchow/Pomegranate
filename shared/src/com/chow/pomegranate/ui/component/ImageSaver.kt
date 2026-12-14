package com.chow.pomegranate.ui.component

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ImageBitmap
import com.chow.pomegranate.service.ImageFile

/** Returns false if the user cancels the destination picker. */
@Composable
internal expect fun rememberImageSaver(chooseLocation: Boolean = false): suspend (ImageFile, String) -> Boolean

internal expect fun ImageBitmap.encodePng(): ByteArray

internal expect val shareViaClipboard: Boolean

@Composable
internal expect fun rememberImageSharer(): suspend (ImageFile) -> Unit
