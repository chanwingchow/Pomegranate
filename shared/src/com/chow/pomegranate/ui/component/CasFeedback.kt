package com.chow.pomegranate.ui.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.chow.pomegranate.Res
import com.chow.pomegranate.cas_code_delivery_failed
import com.chow.pomegranate.cas_code_sent
import com.chow.pomegranate.cas_code_unconfirmed
import com.chow.pomegranate.i18n.LocalAppLanguage
import com.chow.pomegranate.i18n.text
import com.chow.pomegranate.network.CasCodeDelivery
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.receiveAsFlow
import org.jetbrains.compose.resources.StringResource

internal class CasFeedback {
    class Message(val resource: StringResource, val detail: String?)

    private val events = Channel<Message>(Channel.CONFLATED)
    val messages = events.receiveAsFlow()

    fun show(resource: StringResource, detail: String? = null) {
        events.trySend(Message(resource, detail?.takeIf(String::isNotBlank)))
    }

    fun show(delivery: CasCodeDelivery) {
        when (delivery) {
            is CasCodeDelivery.Accepted -> show(Res.string.cas_code_sent, delivery.message)
            is CasCodeDelivery.Rejected -> show(Res.string.cas_code_delivery_failed, delivery.message)
            CasCodeDelivery.Unconfirmed -> show(Res.string.cas_code_unconfirmed)
        }
    }
}

@Composable
internal fun CasFeedbackEffect(feedback: CasFeedback) {
    val snackbar = LocalSnackbarHostState.current
    val language = LocalAppLanguage.current
    LaunchedEffect(feedback, snackbar, language) {
        feedback.messages.collectLatest { message ->
            val text = message.detail ?: language.text(message.resource)
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(text, withDismissAction = true)
        }
    }
}
