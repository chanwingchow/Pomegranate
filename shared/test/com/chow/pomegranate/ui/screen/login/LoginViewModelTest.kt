package com.chow.pomegranate.ui.screen.login

import com.chow.pomegranate.Res
import com.chow.pomegranate.network.ConnectionPolicy
import com.chow.pomegranate.network.GatewayFixture
import com.chow.pomegranate.network.MemoryVpnPersistence
import com.chow.pomegranate.network.WebVpnSession
import com.chow.pomegranate.network.WebVpnStage
import com.chow.pomegranate.session.*
import com.chow.pomegranate.webvpn_credentials_required
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.*
import kotlin.test.*

@OptIn(ExperimentalCoroutinesApi::class)
class LoginViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private lateinit var gateway: GatewayFixture
    private lateinit var vpn: WebVpnSession
    private lateinit var vpnPersistence: MemoryVpnPersistence

    @BeforeTest
    fun setup() {
        Dispatchers.setMain(dispatcher)
        gateway = GatewayFixture(expectedUserId = "20240000001")
        vpnPersistence = MemoryVpnPersistence()
        vpn = WebVpnSession(vpnPersistence, gateway.router, gateway.engine(dispatcher))
    }

    @AfterTest
    fun teardown() {
        vpn.close()
        Dispatchers.resetMain()
    }

    @Test
    fun connectionChangesRespectSecondClassroomOnlyAndRefreshAcademicCaptcha() = runTest {
        val session = FakeLoginSession()
        val model = LoginViewModel(session, vpn)
        model.connectionChanged(LoginTarget.SecondClassroom)
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(0, session.captchaRequests)
        model.connectionChanged(LoginTarget.Both)
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(1, session.captchaRequests)
        model.connectionChanged()
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(2, session.captchaRequests)
    }

    @Test
    fun secondClassroomRequiresNoAcademicPasswordOrCaptchaAndForwardsSaveChoice() = runTest {
        val session = FakeLoginSession()
        val model = LoginViewModel(session, vpn)
        model.selectTarget(LoginTarget.SecondClassroom)
        var completed = false
        model.login("20240000001", "", "second", "", saveAccount = false) { completed = true }
        dispatcher.scheduler.advanceUntilIdle()
        assertTrue(completed)
        assertEquals(0, session.captchaRequests)
        assertEquals(LoginTarget.SecondClassroom, session.request!!.target)
        assertFalse(session.request!!.saveAccount)
        assertFalse(model.isLoggingIn.value)
    }

    @Test
    fun savedAccountCanSubmitWithoutReenteringAcademicPassword() = runTest {
        val session =
            FakeLoginSession().apply { accounts.value = listOf(Account("20240000001", true)) }
        val model = LoginViewModel(session, vpn)
        model.selectTarget(LoginTarget.Academic)
        dispatcher.scheduler.advanceUntilIdle()
        model.login("20240000001", "", "", "abcd") {}
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(LoginTarget.Academic, session.request!!.target)
        assertEquals("", session.request!!.password)
    }

    @Test
    fun secondClassroomFailureDoesNotStartAcademicCaptchaRequests() = runTest {
        val session = FakeLoginSession().apply { fail = true }
        val model = LoginViewModel(session, vpn)
        model.selectTarget(LoginTarget.SecondClassroom)
        model.login("20240000001", "", "second", "") { error("Should not succeed") }
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals(0, session.captchaRequests)
        assertEquals("登录失败", model.errors.first().detail)
        assertFalse(model.isLoggingIn.value)
    }

    @Test
    fun proxyLoginReusesOnePasswordAndContinuesAfterOtpWithFreshAcademicCaptcha() = runTest {
        vpn.setPolicy(ConnectionPolicy.Proxy)
        val session = FakeLoginSession(vpn)
        val model = LoginViewModel(session, vpn)
        var completed = false

        model.login(" 20240000001 ", "campus-password", "second-password", "old1", saveAccount = false) {
            completed = true
        }
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals("20240000001" to "campus-password", session.vpnCredentials)
        assertTrue(gateway.passwordSubmitted)
        assertTrue(model.isVerifyingWebVpn.value)
        assertFalse(completed)
        assertNull(session.request)

        model.submitWebVpnVerification("111111") { error("Incorrect OTP must not complete login") }
        dispatcher.scheduler.advanceUntilIdle()
        assertTrue(model.isVerifyingWebVpn.value)
        assertNull(session.request)

        model.submitWebVpnVerification("123456") { completed = true }
        dispatcher.scheduler.advanceUntilIdle()
        assertTrue(completed)
        assertFalse(model.isVerifyingWebVpn.value)
        assertEquals(
            LoginRequest("20240000001", "campus-password", "second-password", saveAccount = false),
            session.request,
        )
        assertEquals(WebVpnStage.Connected, vpn.state.value.stage)
        vpn.saveCookies()
        assertNull(vpnPersistence.account)
        assertNull(vpnPersistence.cookies)
    }

    @Test
    fun automaticModeContinuesWhenTheFirstServiceCallRequiresWebVpn() = runTest {
        val session = FakeLoginSession(vpn).apply { fallBackOnNextLogin = true }
        val model = LoginViewModel(session, vpn)
        model.login("20240000001", "campus-password", "", "") { error("OTP is still required") }
        dispatcher.scheduler.advanceUntilIdle()

        assertTrue(vpn.state.value.viaProxy)
        assertTrue(model.isVerifyingWebVpn.value)
        var completed = false
        model.submitWebVpnVerification("123456") { completed = true }
        dispatcher.scheduler.advanceUntilIdle()

        assertTrue(completed)
        assertEquals("campus-password", session.request?.password)
    }

    @Test
    fun cancellingInlineVerificationClearsThePendingLogin() = runTest {
        vpn.setPolicy(ConnectionPolicy.Proxy)
        val session = FakeLoginSession(vpn)
        val model = LoginViewModel(session, vpn)
        model.login("20240000001", "campus-password", "", "") { error("Must not be called") }
        dispatcher.scheduler.advanceUntilIdle()

        model.cancelWebVpnVerification()
        dispatcher.scheduler.advanceUntilIdle()
        model.submitWebVpnVerification("123456") { error("Cancelled login must not resume") }
        dispatcher.scheduler.advanceUntilIdle()

        assertFalse(model.isVerifyingWebVpn.value)
        assertEquals(WebVpnStage.Disconnected, vpn.state.value.stage)
        assertNull(session.request)
    }

    @Test
    fun proxyForSecondClassroomKeepsCampusAndSecondClassroomPasswordsSeparate() = runTest {
        vpn.setPolicy(ConnectionPolicy.Proxy)
        val session = FakeLoginSession(vpn)
        val model = LoginViewModel(session, vpn)
        model.login("20240000001", "", "second-password", "", target = LoginTarget.SecondClassroom) {
            error("Missing campus password must not complete login")
        }
        dispatcher.scheduler.advanceUntilIdle()

        assertEquals(Res.string.webvpn_credentials_required, model.errors.first().message)
        assertFalse(gateway.passwordSubmitted)

        model.login(
            "20240000001", "campus-password", "second-password", "", target = LoginTarget.SecondClassroom,
        ) { error("OTP is still required") }
        dispatcher.scheduler.advanceUntilIdle()
        assertEquals("20240000001" to "campus-password", session.vpnCredentials)
        var completed = false
        model.submitWebVpnVerification("123456") { completed = true }
        dispatcher.scheduler.advanceUntilIdle()

        assertTrue(completed)
        assertEquals(
            LoginRequest("20240000001", secondClassroomPassword = "second-password", target = LoginTarget.SecondClassroom),
            session.request,
        )
    }

    @Test
    fun repeatedValidationFailuresAreDeliveredAsSeparateSnackbarEvents() = runTest {
        val model = LoginViewModel(FakeLoginSession(), vpn)
        repeat(2) {
            model.login("", "", "", "") { error("Should not succeed") }
            assertNull(model.errors.first().detail)
        }
    }
}

private class FakeLoginSession(private val vpn: WebVpnSession? = null) : SessionManager {
    override val userId = MutableStateFlow<String?>(null)
    override val state = MutableStateFlow<SessionState>(SessionState.Inactive)
    override val accounts = MutableStateFlow(emptyList<Account>())
    var request: LoginRequest? = null
    var captchaRequests = 0
    var fail = false
    var fallBackOnNextLogin = false
    var vpnCredentials: Pair<String, String>? = null
    override suspend fun getCaptcha(): ByteArray {
        captchaRequests++; return byteArrayOf()
    }

    override suspend fun signIn(request: LoginRequest) {
        if (fallBackOnNextLogin) {
            fallBackOnNextLogin = false
            vpn?.fallback()
        }
        vpn?.requireAccount(request.userId, saveCookies = request.saveAccount)
        this.request = request
        if (fail) error("登录失败")
    }

    override suspend fun beginWebVpnForLogin(userId: String, password: String, saveAccount: Boolean): Boolean {
        if (vpn == null || password.isBlank()) return false
        vpnCredentials = userId to password
        vpn.begin(userId, password, saveCookies = saveAccount)
        return true
    }

    override suspend fun login(
        userId: String,
        password: String,
        secondClassroomPassword: String,
        captcha: String
    ) = error("Legacy login should not be used")

    override suspend fun autoLogin() = Unit
    override suspend fun switchAccount(userId: String) = Unit
    override suspend fun deleteAccount(userId: String) = Unit
    override suspend fun refresh() = Unit
    override suspend fun logout() = Unit
    override suspend fun awaitLogin(): Boolean? = null
}
