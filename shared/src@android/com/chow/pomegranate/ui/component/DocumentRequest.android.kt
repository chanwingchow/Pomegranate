package com.chow.pomegranate.ui.component

import android.net.Uri
import kotlinx.coroutines.CompletableDeferred

internal class DocumentRequest {
    private var result: CompletableDeferred<Uri?>? = null

    fun complete(uri: Uri?) {
        result?.complete(uri)
    }

    suspend fun pick(launch: () -> Unit): Uri? {
        val pending = CompletableDeferred<Uri?>()
        check(result == null)
        result = pending
        return try {
            launch()
            pending.await()
        } finally {
            result = null
        }
    }
}
