package com.chow.pomegranate.i18n

import com.chow.pomegranate.Res
import com.chow.pomegranate.cas_campus_app_code
import com.chow.pomegranate.cas_dingtalk_code
import com.chow.pomegranate.cas_email_code
import com.chow.pomegranate.cas_security_answer
import com.chow.pomegranate.cas_sms_code
import com.chow.pomegranate.cas_wechat_code
import com.chow.pomegranate.cas_welink_code
import com.chow.pomegranate.network.CasVerificationMethod
import com.chow.pomegranate.otp_code
import com.chow.pomegranate.sso_password
import com.chow.pomegranate.sso_verification_code
import org.jetbrains.compose.resources.StringResource

internal val CasVerificationMethod.codeLabel: StringResource
    get() = when (this) {
        CasVerificationMethod.Sms -> Res.string.cas_sms_code
        CasVerificationMethod.WeChat -> Res.string.cas_wechat_code
        CasVerificationMethod.CampusApp -> Res.string.cas_campus_app_code
        CasVerificationMethod.SecurityQuestion -> Res.string.cas_security_answer
        CasVerificationMethod.Otp -> Res.string.otp_code
        CasVerificationMethod.Email -> Res.string.cas_email_code
        CasVerificationMethod.DingTalk -> Res.string.cas_dingtalk_code
        CasVerificationMethod.WeLink -> Res.string.cas_welink_code
        is CasVerificationMethod.Manual -> if (number == 2) Res.string.sso_password else Res.string.sso_verification_code
    }
