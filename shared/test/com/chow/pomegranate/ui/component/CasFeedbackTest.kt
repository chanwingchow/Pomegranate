package com.chow.pomegranate.ui.component

import com.chow.pomegranate.Res
import com.chow.pomegranate.cas_code_delivery_failed
import com.chow.pomegranate.cas_code_sent
import com.chow.pomegranate.cas_code_unconfirmed
import com.chow.pomegranate.network.CasCodeDelivery
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CasFeedbackTest {
    @Test
    fun failedResendReplacesPendingSuccess() = runTest {
        val feedback = CasFeedback()
        feedback.show(CasCodeDelivery.Accepted("验证码已发送"))
        feedback.show(CasCodeDelivery.Rejected("请稍后再试"))
        val message = feedback.messages.first()
        assertEquals(Res.string.cas_code_delivery_failed, message.resource)
        assertEquals("请稍后再试", message.detail)
    }

    @Test
    fun subsequentAttemptsUseTheirOwnMessage() = runTest {
        val feedback = CasFeedback()
        repeat(2) {
            feedback.show(CasCodeDelivery.Accepted(null))
            assertEquals(Res.string.cas_code_sent, feedback.messages.first().resource)
        }
        feedback.show(CasCodeDelivery.Unconfirmed)
        val message = feedback.messages.first()
        assertEquals(Res.string.cas_code_unconfirmed, message.resource)
        assertNull(message.detail)
    }
}
