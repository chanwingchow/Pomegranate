package com.chow.pomegranate.i18n

import com.chow.pomegranate.Res
import com.chow.pomegranate.login_credential_store_unavailable
import com.chow.pomegranate.network.ConnectionChangedException
import com.chow.pomegranate.network.WebVpnAccountMismatchException
import com.chow.pomegranate.network.WebVpnLoginRequiredException
import com.chow.pomegranate.service.extracurricular.model.response.SecondClassroomResponseException
import com.chow.pomegranate.session.LoginException
import com.chow.pomegranate.session.LoginInputException
import com.chow.pomegranate.session.SecureStoreUnavailableException
import com.chow.pomegranate.session.SessionExpiredException
import com.chow.pomegranate.session_expired
import com.chow.pomegranate.webvpn_account_mismatch
import com.chow.pomegranate.webvpn_connection_changed
import com.chow.pomegranate.webvpn_expired
import org.jetbrains.compose.resources.StringResource

internal val Throwable.loginMessageResource: StringResource?
    get() = when (this) {
        is LoginException -> messageResource
        is LoginInputException -> messageResource
        is SecondClassroomResponseException -> messageResource
        is SecureStoreUnavailableException -> Res.string.login_credential_store_unavailable
        is ConnectionChangedException -> Res.string.webvpn_connection_changed
        is WebVpnAccountMismatchException -> Res.string.webvpn_account_mismatch
        is WebVpnLoginRequiredException -> Res.string.webvpn_expired
        is SessionExpiredException -> Res.string.session_expired
        else -> null
    }
