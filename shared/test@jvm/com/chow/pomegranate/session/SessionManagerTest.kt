package com.chow.pomegranate.session

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.chow.pomegranate.Res
import com.chow.pomegranate.data.local.AppDatabase
import com.chow.pomegranate.data.local.UserEntity
import com.chow.pomegranate.login_captcha_manual_entry_required
import com.chow.pomegranate.network.ConnectionMode
import com.chow.pomegranate.network.ConnectionPolicy
import com.chow.pomegranate.network.GatewayFixture
import com.chow.pomegranate.network.MemoryVpnPersistence
import com.chow.pomegranate.network.NetworkService
import com.chow.pomegranate.network.WebVpnLoginRequiredException
import com.chow.pomegranate.network.WebVpnSession
import com.chow.pomegranate.network.WebVpnStage
import com.chow.pomegranate.service.academic.affairs.api.AcademicAffairs
import com.chow.pomegranate.service.academic.affairs.internal.encodeCookies
import com.chow.pomegranate.service.academic.affairs.model.LoginParam
import com.chow.pomegranate.service.academic.affairs.model.LoginResult
import com.chow.pomegranate.service.extracurricular.api.ExtracurricularActivity
import com.chow.pomegranate.service.extracurricular.model.BasicEvent
import com.chow.pomegranate.service.extracurricular.model.Event
import com.chow.pomegranate.service.extracurricular.model.EventState
import com.chow.pomegranate.service.extracurricular.model.MyEvent
import com.chow.pomegranate.service.extracurricular.model.Transcript
import com.chow.pomegranate.service.extracurricular.model.TranscriptLogs
import com.chow.pomegranate.tool.ocr.OcrEngine
import com.chow.pomegranate.tool.ocr.OcrUnavailableException
import io.ktor.http.Cookie
import io.ktor.http.Url
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 会话管理器测试。
 *
 * 覆盖登录、验证码重试、凭据持久化与多账号切换。
 */
class SessionManagerTest {
    private var managerJob: Job? = null

    @Test
    fun coldStartIsLocalAndConcurrentQueriesReuseOneLoginPerService() = runBlocking {
        val db = createDatabase()
        try {
            val auth = FakeAuth()
            val second = FakeExtracurricularActivity()
            db.userDao().save(UserEntity("student", isActive = true))
            val store = FakeSecureStore().apply { put("student", "password") }
            val manager = createManager(db, auth, store, second)
            manager.autoLogin()
            assertEquals("student", manager.userId.value)
            assertEquals(SessionState.Inactive, manager.state.value)
            assertEquals(0, auth.captchaCount)
            assertEquals(0, second.loginCount)

            val results = List(8) { async { manager.awaitLogin() } }.awaitAll()
            assertEquals(1, results.count { it == true })
            assertEquals(1, auth.loginCount)
            assertEquals(0, second.loginCount)
            val revision = manager.academicRevision
            List(5) { async { manager.refreshIfCurrent("student", revision) } }.awaitAll()
            assertEquals(2, auth.loginCount)
            assertEquals(0, second.loginCount)

            List(5) { async { manager.awaitSecondClassroomLogin() } }.awaitAll()
            assertEquals(1, second.loginCount)
            manager.refresh()
            assertEquals(1, second.loginCount)
            manager.logout()
            manager.autoLogin()
            assertNull(manager.awaitLogin())
            assertNull(db.userDao().activeUser())
            assertNull(manager.localAccount.first())
            assertEquals(3, auth.loginCount)
        } finally {
            closeManager()
            db.close()
        }
    }

    @Test
    fun storedCookiesAreRestoredOnDemandWithoutFetchingACaptchaOrTimetable() = runBlocking {
        val db = createDatabase()
        try {
            val auth = FakeAuth()
            val cookies = CookieStorage()
            db.userDao().save(UserEntity("student", isActive = true))
            val store = FakeSecureStore().apply {
                put("student", "password")
                put("cookies:student", encodeCookies(listOf(Cookie("sid", "saved", domain = "jwxt.gdufe.edu.cn"))))
            }
            val manager = createManager(db, auth, store, cookieStorage = cookies)
            manager.autoLogin()
            assertTrue(cookies.snapshot().isEmpty())
            assertEquals(true, manager.awaitLogin())
            assertEquals("saved", cookies.snapshot().single().value)
            assertEquals(0, auth.captchaCount)
            assertEquals(0, auth.loginCount)
            manager.refresh()
            assertEquals(1, auth.loginCount)
            assertTrue(cookies.snapshot().isEmpty())
        } finally {
            closeManager()
            db.close()
        }
    }

    @Test
    fun rejectedCredentialsStopAutomaticAttemptsUntilExplicitSignIn() = runBlocking {
        val db = createDatabase()
        try {
            val auth = FakeAuth(mutableListOf(LoginResult.Fail.Unknow(IllegalStateException("用户名或密码错误"))))
            db.userDao().save(UserEntity("student", isActive = true))
            val manager = createManager(db, auth, FakeSecureStore().apply { put("student", "old-password") })
            manager.autoLogin()
            assertNull(manager.awaitLogin())
            assertFalse(manager.isLoggedInWithWait(manual = true))
            assertEquals(1, auth.loginCount)
            manager.signIn(LoginRequest("student", "new-password", captcha = "abcd", target = LoginTarget.Academic))
            assertTrue(manager.isLoggedInWithWait())
            assertEquals(2, auth.loginCount)
        } finally {
            closeManager()
            db.close()
        }
    }

    @Test
    fun offlineLoginBacksOffButManualRefreshCanRecoverImmediately() = runBlocking {
        val db = createDatabase()
        try {
            val auth = FakeAuth(mutableListOf(LoginResult.Fail.Unknow(IOException("offline"))))
            db.userDao().save(UserEntity("student", isActive = true))
            val manager = createManager(db, auth, FakeSecureStore().apply { put("student", "password") })
            manager.autoLogin()
            repeat(3) { assertFailsWith<IOException> { manager.awaitLogin() } }
            assertEquals(1, auth.loginCount)
            assertEquals(SessionState.Inactive, manager.state.value)
            assertEquals(LocalAccount("student"), manager.localAccount.first())
            assertTrue(manager.isLoggedInWithWait(manual = true))
            assertEquals(2, auth.loginCount)
        } finally {
            closeManager()
            db.close()
        }
    }

    @Test
    fun savedAccountIsAvailableLocallyBeforeLoginAndHiddenOnExplicitLogout() = runBlocking {
        val db = createDatabase()
        try {
            val account = "saved-account"
            db.userDao().save(UserEntity(account, isActive = true))
            val auth = FakeAuth()
            val store = FakeSecureStore().apply {
                put(account, "saved-password")
                put("other-account", "other-password")
            }
            val manager = createManager(db, auth, store)
            assertEquals(LocalAccount(account), manager.localAccount.first())
            assertNull(manager.userId.value)
            assertEquals("saved-password", manager.currentAcademicPassword(account))
            assertNull(manager.currentAcademicPassword("other-account"))
            assertEquals(0, auth.loginCount)
            manager.logout()
            assertNull(manager.localAccount.first())
        } finally {
            closeManager()
            db.close()
        }
    }

    @Test
    fun aLockedCredentialStoreKeepsSuccessfulSignInAndRefreshInMemory() = runBlocking {
        val database = createDatabase()
        try {
            val store = FakeSecureStore().apply { locked = true }
            val auth = FakeAuth()
            val manager = createManager(database, auth, store)
            val account = "202400000009"

            assertEquals(
                SignInResult.CompleteWithoutSaving,
                manager.signIn(LoginRequest(account, "password", captcha = "abcd", target = LoginTarget.Academic)),
            )
            assertEquals(account, manager.userId.value)
            assertEquals(SessionState.Active, manager.state.value)
            assertNull(database.userDao().activeUser())
            assertEquals("password", manager.currentAcademicPassword(account))

            manager.refresh()
            assertEquals(2, auth.loginCount)
            assertEquals(SessionState.Active, manager.state.value)
            assertNull(database.userDao().user(account))
        } finally {
            closeManager()
            database.close()
        }
    }

    @Test
    fun campusCardGatewayLoginKeepsTheSavedAcademicAccountInactiveAndDirect() = runBlocking<Unit> {
        val account = "202400000009"
        val fixture = GatewayFixture(expectedUserId = account)
        val vpn = WebVpnSession(MemoryVpnPersistence(), fixture.router, fixture.engine())
        val db = createDatabase()
        try {
            db.userDao().save(UserEntity(account, isActive = true))
            val auth = FakeAuth()
            val store = FakeSecureStore().apply { put(account, "campus-password") }
            val manager = createManager(db, auth, store, webVpn = vpn)
            manager.autoLogin()
            assertFailsWith<WebVpnLoginRequiredException> { vpn.fallback(NetworkService.CampusCard) }
            assertTrue(manager.beginWebVpnForLogin(account, "", gatewayOnly = true))
            vpn.submitVerification("123456")
            assertEquals(account, manager.userId.value)
            assertEquals(SessionState.Inactive, manager.state.value)
            assertEquals(0, auth.loginCount)
            assertEquals(ConnectionMode.WebVpn, vpn.connection(NetworkService.CampusCard).mode)
            assertEquals(true, manager.awaitLogin())
            assertEquals(1, auth.loginCount)
            assertEquals(ConnectionMode.Direct, vpn.connection(NetworkService.Academic).mode)
        } finally {
            closeManager()
            vpn.close()
            db.close()
        }
    }

    @Test
    fun webVpnCanReuseTheSavedAcademicCredentialOnlyForItsAccount() = runBlocking<Unit> {
        val account = "202400000009"
        val fixture = GatewayFixture(expectedUserId = account)
        val vpn = WebVpnSession(MemoryVpnPersistence(), fixture.router, fixture.engine())
        val db = createDatabase()
        try {
            val store = FakeSecureStore()
            val manager = createManager(db, FakeAuth(), store, webVpn = vpn)
            manager.signIn(LoginRequest(account, "campus-password", captcha = "abcd", target = LoginTarget.Academic))
            vpn.setPolicy(ConnectionPolicy.Proxy)

            assertFalse(manager.beginWebVpnForLogin("202400000008", ""))
            assertFalse(fixture.passwordSubmitted)
            assertTrue(manager.beginWebVpnForLogin(account, ""))
            assertEquals(WebVpnStage.Verification, vpn.state.value.stage)
            assertEquals("campus-password", store.get(account))
            vpn.submitVerification("123456")
            manager.signIn(LoginRequest(account, captcha = "abcd", target = LoginTarget.Academic))
            assertEquals(SessionState.Active, manager.state.value)
        } finally {
            closeManager()
            vpn.close()
            db.close()
        }
    }

    @Test
    fun secondClassroomOnlyPersistsAndRestoresWithoutAcademicRequests() = runBlocking<Unit> {
        val db = createDatabase()
        try {
            val auth = FakeAuth()
            val secure = FakeSecureStore()
            val extra = FakeExtracurricularActivity()
            val manager = createManager(db, auth, secure, extra)
            manager.signIn(
                LoginRequest(
                    "202400000009",
                    secondClassroomPassword = "second",
                    target = LoginTarget.SecondClassroom
                )
            )
            assertEquals(0, auth.loginCount)
            assertEquals(0, auth.captchaCount)
            assertEquals(1, extra.loginCount)
            assertEquals(SessionState.Inactive, manager.state.value)
            assertEquals(SessionState.Active, manager.secondClassroomState.value)
            assertNull(manager.awaitLogin())
            assertEquals(false, manager.awaitSecondClassroomLogin())
            assertNull(secure.get("202400000009"))
            assertEquals("second", secure.get("second-classroom-password:202400000009"))
            assertTrue(db.userDao().user("202400000009")!!.isActive)
            manager.logout()
            manager.autoLogin()
            assertNull(manager.awaitSecondClassroomLogin())
            manager.switchAccount("202400000009")
            assertEquals(1, extra.loginCount)
            assertEquals(true, manager.awaitSecondClassroomLogin())
            assertEquals(2, extra.loginCount)
            assertEquals(0, auth.loginCount)
            assertEquals(0, auth.captchaCount)
            assertEquals(SessionState.Active, manager.secondClassroomState.value)
        } finally {
            closeManager(); db.close()
        }
    }

    @Test
    fun unselectedSaveKeepsCredentialsOnlyInTheCurrentSession() = runBlocking<Unit> {
        val db = createDatabase()
        try {
            val auth = FakeAuth()
            val secure = FakeSecureStore()
            val manager = createManager(db, auth, secure)
            manager.signIn(
                LoginRequest(
                    "202400000010",
                    secondClassroomPassword = "second",
                    target = LoginTarget.SecondClassroom,
                    saveAccount = false
                )
            )
            assertTrue(db.userDao().users().isEmpty())
            assertNull(secure.get("202400000010"))
            assertNull(secure.get("second-classroom-password:202400000010"))
            assertNull(secure.get("login-target:202400000010"))
            assertEquals("202400000010", manager.userId.value)
            assertEquals(SessionState.Active, manager.secondClassroomState.value)
            manager.logout()
            manager.autoLogin()
            assertEquals(SessionState.Inactive, manager.secondClassroomState.value)
        } finally {
            closeManager(); db.close()
        }
    }

    @Test
    fun academicOnlyDoesNotLogIntoSecondClassroomAndSavedPasswordCanBeReused() = runBlocking<Unit> {
        val db = createDatabase()
        try {
            val auth = FakeAuth()
            val extra = FakeExtracurricularActivity()
            val manager = createManager(db, auth, extra = extra)
            manager.signIn(
                LoginRequest(
                    "202400000011",
                    "academic",
                    captcha = "abcd",
                    target = LoginTarget.Academic
                )
            )
            manager.signIn(
                LoginRequest(
                    "202400000011",
                    captcha = "abcd",
                    target = LoginTarget.Academic
                )
            )
            assertEquals(2, auth.loginCount)
            assertEquals(0, auth.captchaCount)
            assertEquals(0, extra.loginCount)
            assertEquals(SessionState.Active, manager.state.value)
            assertEquals(SessionState.Inactive, manager.secondClassroomState.value)
            assertNull(manager.awaitSecondClassroomLogin())
        } finally {
            closeManager(); db.close()
        }
    }

    @Test
    fun switchingAcademicUsersClearsThePriorSecondClassroomSession() = runBlocking<Unit> {
        val db = createDatabase()
        try {
            val extra = FakeExtracurricularActivity()
            val manager = createManager(db, FakeAuth(), extra = extra)
            manager.signIn(LoginRequest("first-user", "campus-password", captcha = "abcd"))
            assertEquals(1, extra.loginCount)
            val previousClears = extra.clearCount

            manager.signIn(
                LoginRequest("second-user", "campus-password", captcha = "abcd", target = LoginTarget.Academic)
            )

            assertEquals(previousClears + 1, extra.clearCount)
            assertEquals(1, extra.loginCount)
            assertEquals("second-user", manager.userId.value)
            assertEquals(SessionState.Inactive, manager.secondClassroomState.value)
        } finally {
            closeManager()
            db.close()
        }
    }

    @Test
    fun combinedLoginSavesAcademicSuccessAndRetriesSecondClassroomIndependently() = runBlocking<Unit> {
        val db = createDatabase()
        try {
            val secure = FakeSecureStore()
            val auth = FakeAuth()
            val extra = FakeExtracurricularActivity().apply { fail = true }
            val manager = createManager(db, auth, secure, extra)
            val account = "202400000009"

            val result = manager.signIn(LoginRequest(account, "campus-password", "incorrect", "ABCD"))

            assertIs<SignInResult.SecondClassroomFailed>(result)
            assertEquals("第二课堂登录失败", result.reason.message)
            assertEquals(SessionState.Active, manager.state.value)
            assertEquals(SessionState.Expired, manager.secondClassroomState.value)
            assertNull(manager.awaitSecondClassroomLogin())
            assertEquals("campus-password", secure.get(account))
            assertEquals("Academic", secure.get("login-target:$account"))
            assertNull(secure.get("second-classroom-password:$account"))

            extra.fail = false
            assertEquals(
                SignInResult.Complete,
                manager.signIn(LoginRequest(account, secondClassroomPassword = "correct", target = LoginTarget.SecondClassroom)),
            )
            assertEquals(1, auth.loginCount)
            assertEquals(0, auth.captchaCount)
            assertEquals(2, extra.loginCount)
            assertEquals(SessionState.Active, manager.state.value)
            assertEquals(SessionState.Active, manager.secondClassroomState.value)
            assertEquals("Both", secure.get("login-target:$account"))
            assertEquals("correct", secure.get("second-classroom-password:$account"))
        } finally {
            closeManager()
            db.close()
        }
    }

    @Test
    fun secondClassroomRetryThroughWebVpnKeepsTheUnsavedAcademicSession() = runBlocking<Unit> {
        val account = "202400000009"
        val fixture = GatewayFixture(expectedUserId = account)
        val vpn = WebVpnSession(MemoryVpnPersistence(), fixture.router, fixture.engine())
        val db = createDatabase()
        try {
            val secure = FakeSecureStore()
            val auth = FakeAuth()
            val extra = FakeExtracurricularActivity().apply { fail = true }
            val manager = createManager(db, auth, secure, extra, webVpn = vpn)
            val result = manager.signIn(LoginRequest(account, "campus-password", "incorrect", "ABCD", saveAccount = false))
            assertIs<SignInResult.SecondClassroomFailed>(result)
            assertNull(secure.get(account))

            assertFailsWith<WebVpnLoginRequiredException> { vpn.fallback(NetworkService.SecondClassroom) }
            assertTrue(manager.beginWebVpnForLogin(account, ""))
            assertEquals(WebVpnStage.Verification, vpn.state.value.stage)
            assertEquals(SessionState.Active, manager.state.value)
            assertEquals(account, manager.userId.value)
            vpn.submitVerification("123456")

            extra.fail = false
            assertEquals(
                SignInResult.Complete,
                manager.signIn(LoginRequest(account, secondClassroomPassword = "correct",
                    target = LoginTarget.SecondClassroom, saveAccount = false)),
            )
            assertEquals(1, auth.loginCount)
            assertEquals(0, auth.logoutCount)
            assertEquals(2, extra.loginCount)
            assertEquals(SessionState.Active, manager.state.value)
            assertEquals(SessionState.Active, manager.secondClassroomState.value)
        } finally {
            closeManager()
            vpn.close()
            db.close()
        }
    }

    @Test
    fun failedSecondClassroomLoginDoesNotSaveAnAccountOrGrantAccess() = runBlocking<Unit> {
        val db = createDatabase()
        try {
            val auth = FakeAuth()
            val secure = FakeSecureStore()
            val extra = FakeExtracurricularActivity().apply { fail = true }
            val manager = createManager(db, auth, secure, extra)
            assertFailsWith<LoginException> {
                manager.signIn(
                    LoginRequest(
                        "202400000012",
                        target = LoginTarget.SecondClassroom
                    )
                )
            }
            assertTrue(db.userDao().users().isEmpty())
            assertNull(secure.get("second-classroom-password:202400000012"))
            assertEquals(SessionState.Inactive, manager.secondClassroomState.value)
            assertEquals(SessionState.Inactive, manager.state.value)
            assertEquals(0, auth.loginCount)
        } finally {
            closeManager(); db.close()
        }
    }

    @Test
    fun separateServiceLoginsMergeByStudentIdInEitherOrder() = runBlocking<Unit> {
        for (secondFirst in listOf(false, true)) {
            val db = createDatabase()
            try {
                val secure = FakeSecureStore()
                val auth = FakeAuth()
                val extra = FakeExtracurricularActivity()
                val manager = createManager(db, auth, secure, extra)
                val academic = LoginRequest(
                    "merged",
                    "academic",
                    captcha = "abcd",
                    target = LoginTarget.Academic
                )
                val second = LoginRequest(
                    "merged",
                    secondClassroomPassword = "second",
                    target = LoginTarget.SecondClassroom
                )
                for (request in if (secondFirst) listOf(second, academic) else listOf(
                    academic,
                    second
                )) manager.signIn(request)
                assertEquals(1, db.userDao().users().size)
                assertEquals("Both", secure.get("login-target:merged"))
                assertEquals("academic", secure.get("merged"))
                assertEquals("second", secure.get("second-classroom-password:merged"))
                assertEquals(SessionState.Active, manager.state.value)
                assertEquals(SessionState.Active, manager.secondClassroomState.value)
                // A second-only sign-in must not discard credentials needed for academic refresh.
                manager.refresh()
                assertEquals(2, auth.loginCount)
                assertEquals("Both", secure.get("login-target:merged"))
            } finally {
                closeManager(); db.close()
            }
        }
    }

    @Test
    fun differentStudentIdsRemainSeparateAccounts() = runBlocking<Unit> {
        val db = createDatabase()
        try {
            val secure = FakeSecureStore()
            val manager = createManager(db, FakeAuth(), secure)
            manager.signIn(
                LoginRequest(
                    "academic-user",
                    "academic",
                    captcha = "abcd",
                    target = LoginTarget.Academic
                )
            )
            manager.signIn(
                LoginRequest(
                    "second-user",
                    secondClassroomPassword = "second",
                    target = LoginTarget.SecondClassroom
                )
            )
            assertEquals(2, db.userDao().users().size)
            assertEquals("Academic", secure.get("login-target:academic-user"))
            assertEquals("SecondClassroom", secure.get("login-target:second-user"))
            assertEquals(SessionState.Inactive, manager.state.value)
        } finally {
            closeManager(); db.close()
        }
    }

    /** 登录成功后保存账号与密码。 */
    @Test
    fun loginPersistsAccountAndCredentials() = runBlocking<Unit> {
        val database = createDatabase()

        try {
            val userDao = database.userDao()
            val secureStore = FakeSecureStore()
            val auth = FakeAuth()

            val manager = createManager(database, auth, secureStore)

            manager.login("202400000001", "password", "second")

            val saved = userDao.user("202400000001")
            assertTrue(saved?.isActive == true)
            assertEquals("password", secureStore.get("202400000001"))

            // 第二课堂密码存在加密存储里；数据库列只服务于旧版迁移，登录后会被清空
            assertEquals(
                "second",
                secureStore.get("second-classroom-password:202400000001"),
            )
            assertEquals("", saved.secondClassroomPassword)
            assertEquals(SessionState.Active, manager.state.value)
            assertEquals("202400000001", manager.userId.value)
            assertEquals(1, auth.loginCount)
        } finally {
            closeManager()
            database.close()
        }
    }

    @Test
    fun manualCaptchaUsesTheSessionThatIssuedTheImage() = runBlocking {
        val database = createDatabase()
        try {
            val loginCookies = CookieStorage()
            val captchaCookies = CookieStorage()
            val url = Url("$ACADEMIC_AFFAIRS_URL/jsxsd/verifycode.servlet")
            loginCookies.addCookie(url, Cookie("JSESSIONID", "previous-session", path = "/jsxsd"))
            val auth = object : AcademicAffairs.Auth {
                override suspend fun getCaptcha(): ByteArray = error("Expected a manual captcha")

                override suspend fun login(param: LoginParam): LoginResult {
                    assertEquals("abcd", param.captcha)
                    assertEquals(listOf("captcha-session"), loginCookies.get(url).map { it.value })
                    return LoginResult.Success
                }

                override suspend fun logout() = Unit
            }
            val captchaSession = AcademicCaptchaSession(captchaCookies) {
                assertTrue(captchaCookies.get(url).isEmpty())
                captchaCookies.addCookie(url, Cookie("JSESSIONID", "captcha-session", path = "/jsxsd"))
                byteArrayOf(1)
            }
            val manager = createManager(database, auth, cookieStorage = loginCookies, captchaSession = captchaSession)

            manager.getCaptcha()
            assertEquals(listOf("previous-session"), loginCookies.get(url).map { it.value })
            assertEquals(
                SignInResult.Complete,
                manager.signIn(LoginRequest("student", "password", captcha = "abcd", target = LoginTarget.Academic)),
            )
            assertTrue(captchaCookies.get(url).isEmpty())
        } finally {
            closeManager()
            database.close()
        }
    }

    /** 验证码错误时重新识别并重试。 */
    @Test
    fun retryOnceWhenCaptchaIsWrong() = runBlocking<Unit> {
        val database = createDatabase()

        try {
            val auth = FakeAuth(
                results = mutableListOf(
                    LoginResult.Fail.CaptchaError,
                    LoginResult.Success
                )
            )
            val manager = createManager(database, auth)

            manager.login("202400000002", "password", "")

            assertEquals(2, auth.captchaCount)
            assertEquals(SessionState.Active, manager.state.value)
        } finally {
            closeManager()
            database.close()
        }
    }

    /** 连续两次验证码错误时抛出登录异常。 */
    @Test
    fun failWhenCaptchaKeepsWrong() = runBlocking<Unit> {
        val database = createDatabase()

        try {
            val auth = FakeAuth(
                results = mutableListOf(
                    LoginResult.Fail.CaptchaError,
                    LoginResult.Fail.CaptchaError
                ),
            )
            val manager = createManager(database, auth)

            val failure = assertFailsWith<LoginException> {
                manager.login("202400000003", "password", "")
            }
            assertEquals(Res.string.login_captcha_manual_entry_required, failure.messageResource)
        } finally {
            closeManager()
            database.close()
        }
    }

    @Test
    fun missingOcrLibraryPromptsManualEntryWithoutSubmittingLogin() = runBlocking {
        val database = createDatabase()
        try {
            val auth = FakeAuth()
            val unavailable = OcrUnavailableException(UnsatisfiedLinkError("Missing OCR library"))
            val ocr = object : OcrEngine {
                override suspend fun recognize(image: ByteArray): String = throw unavailable

                override fun isAvailable() = true
            }
            val manager = createManager(database, auth, ocrEngine = ocr)
            val request = LoginRequest("student", "password", target = LoginTarget.Academic)

            val error = assertFailsWith<LoginException> { manager.signIn(request) }
            assertEquals(Res.string.login_captcha_manual_entry_required, error.messageResource)
            assertEquals(unavailable, error.cause)
            assertEquals(0, auth.loginCount)
            assertEquals(SignInResult.Complete, manager.signIn(request.copy(captcha = "abcd")))
        } finally {
            closeManager()
            database.close()
        }
    }

    @Test
    fun failedAutomaticRefreshStopsLaterRefreshesUntilSignIn() = runBlocking {
        val database = createDatabase()
        try {
            val auth = FakeAuth(
                mutableListOf(LoginResult.Success, LoginResult.Fail.CaptchaError, LoginResult.Fail.CaptchaError),
            )
            val manager = createManager(database, auth)
            val request = LoginRequest("student", "password", captcha = "abcd", target = LoginTarget.Academic)
            manager.signIn(request)

            assertFailsWith<SessionExpiredException> { manager.refresh() }
            assertEquals(SessionState.Expired, manager.state.value)
            assertFailsWith<SessionExpiredException> { manager.refresh() }
            assertEquals(3, auth.loginCount)

            assertEquals(SignInResult.Complete, manager.signIn(request))
            assertEquals(SessionState.Active, manager.state.value)
        } finally {
            closeManager()
            database.close()
        }
    }

    /** 未填写密码且本地没有保存密码时拒绝登录。 */
    @Test
    fun rejectBlankPasswordWithoutSavedCredential() = runBlocking<Unit> {
        val database = createDatabase()

        try {
            val manager = createManager(database, FakeAuth())

            assertFailsWith<IllegalArgumentException> {
                manager.login("202400000004", "", "")
            }
        } finally {
            closeManager()
            database.close()
        }
    }

    /** 账号列表按当前账号优先返回。 */
    @Test
    fun accountsMarkActiveUser() = runBlocking<Unit> {
        val database = createDatabase()

        try {
            val manager = createManager(database, FakeAuth())

            manager.login("202400000005", "password", "")
            manager.login("202400000006", "password", "")

            val accounts =
                manager.accounts.first { it.isNotEmpty() && it.any { account -> account.isActive } }

            assertEquals("202400000006", accounts.first { it.isActive }.userId)
        } finally {
            closeManager()
            database.close()
        }
    }

    /** 创建内存数据库。 */
    private fun createDatabase(): AppDatabase = Room.inMemoryDatabaseBuilder<AppDatabase>()
        .setDriver(BundledSQLiteDriver())
        .setQueryCoroutineContext(Dispatchers.IO)
        .build()

    /** 创建被测的会话管理器。 */
    private fun createManager(
        database: AppDatabase,
        auth: AcademicAffairs.Auth,
        secureStore: SecureStore = FakeSecureStore(),
        extra: FakeExtracurricularActivity = FakeExtracurricularActivity(),
        webVpn: WebVpnSession? = null,
        cookieStorage: CookieStorage = CookieStorage(),
        captchaSession: AcademicCaptchaSession = AcademicCaptchaSession(CookieStorage(), auth::getCaptcha),
        ocrEngine: OcrEngine = FakeOcrEngine(),
    ): SessionManager = SessionManagerImpl(
        auth = auth,
        extracurricularActivity = extra,
        cookieStorage = cookieStorage,
        captchaSession = captchaSession,
        userDao = database.userDao(),
        extracurricularSessionDao = database.extracurricularSessionDao(),
        ocrEngine = ocrEngine,
        secureStore = secureStore,
        webVpn = webVpn,
    ).also { manager ->
        // The application singleton owns a private, application-lifetime scope.
        // This short-lived fixture must stop its Room observer before closing the DB.
        val scopeField = SessionManagerImpl::class.java.getDeclaredField("scope")
            .apply { isAccessible = true }
        managerJob = (scopeField.get(manager) as CoroutineScope).coroutineContext[Job]
    }

    private suspend fun closeManager() {
        managerJob?.cancelAndJoin()
    }
}

/** 假的验证码识别引擎。 */
private class FakeOcrEngine : OcrEngine {
    override suspend fun recognize(image: ByteArray) = "abcd"

    override fun isAvailable() = true
}

/** 假的平台安全存储。 */
private class FakeSecureStore : SecureStore {
    private val values = mutableMapOf<String, String>()
    var locked = false

    override fun put(
        key: String,
        value: String,
    ) {
        if (locked) throw SecureStoreUnavailableException(IllegalStateException("Locked"))
        values[key] = value
    }

    override fun get(key: String) = if (locked) null else values[key]

    override fun remove(key: String) {
        if (locked) throw SecureStoreUnavailableException(IllegalStateException("Locked"))
        values.remove(key)
    }
}

/**
 * 假的教务系统认证模块。
 *
 * @param results 依次返回的登录结果，耗尽后返回成功
 */
private class FakeAuth(
    private val results: MutableList<LoginResult> = mutableListOf(),
) : AcademicAffairs.Auth {
    /** 获取验证码的次数。 */
    var captchaCount = 0
        private set

    /** 提交登录的次数。 */
    var loginCount = 0
        private set

    override suspend fun getCaptcha(): ByteArray {
        captchaCount++
        return ByteArray(0)
    }

    override suspend fun login(param: LoginParam): LoginResult {
        loginCount++
        return if (results.isEmpty()) LoginResult.Success else results.removeAt(0)
    }

    var logoutCount = 0
        private set

    override suspend fun logout() {
        logoutCount++
    }
}

/** 假的第二课堂。 */
private class FakeExtracurricularActivity : ExtracurricularActivity {
    var loginCount = 0
    var clearCount = 0
    var fail = false
    override val auth = object : ExtracurricularActivity.Auth {
        override suspend fun login(
            userId: String,
            password: String,
        ): String {
            loginCount++
            if (fail) throw LoginException("第二课堂登录失败")
            return "session-id"
        }

        override fun restore(
            userId: String,
            sessionId: String,
        ) {
            if (userId.isBlank() && sessionId.isBlank()) clearCount++
        }
    }

    override val achievement = object : ExtracurricularActivity.Achievement {
        override suspend fun getTranscript(): Transcript = error("未使用")

        override suspend fun getTranscriptLogs(): TranscriptLogs = error("未使用")
    }

    override val activity = object : ExtracurricularActivity.Activity {
        override suspend fun getEvents(page: Int): List<BasicEvent> = error("未使用")

        override suspend fun getMyEvents(state: EventState, page: Int): List<MyEvent> = error("未使用")

        override suspend fun getEvent(id: Int): Event = error("未使用")
    }
}
