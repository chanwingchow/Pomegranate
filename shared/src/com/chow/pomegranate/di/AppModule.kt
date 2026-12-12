package com.chow.pomegranate.di

import com.chow.pomegranate.data.local.AppDatabase
import com.chow.pomegranate.data.local.ExtracurricularSessionDao
import com.chow.pomegranate.data.local.OtpAccountDao
import com.chow.pomegranate.data.local.AcademicSnapshotDao
import com.chow.pomegranate.data.local.UserDao
import com.chow.pomegranate.data.local.createAppDatabase
import com.chow.pomegranate.service.academic.affairs.api.AcademicAffairs
import com.chow.pomegranate.service.academic.affairs.demo.MockAcademicAffairs
import com.chow.pomegranate.service.academic.affairs.internal.AcademicAffairsImpl
import com.chow.pomegranate.service.academic.affairs.internal.AuthImpl
import com.chow.pomegranate.service.academic.affairs.internal.SwitchingAcademicAffairs
import com.chow.pomegranate.repository.DemoModeRepository
import com.chow.pomegranate.session.DemoSessionManager
import com.chow.pomegranate.session.SessionManagerImpl
import com.chow.pomegranate.service.academic.notice.api.AcademicNotice
import com.chow.pomegranate.service.career.CareerTalks
import com.chow.pomegranate.service.cet.api.CET
import com.chow.pomegranate.service.extracurricular.api.ExtracurricularActivity
import com.chow.pomegranate.service.extracurricular.demo.MockExtracurricularActivity
import com.chow.pomegranate.service.extracurricular.internal.SwitchingExtracurricularActivity
import com.chow.pomegranate.service.library.LibraryCatalog
import com.chow.pomegranate.service.library.libraryCatalog
import com.chow.pomegranate.service.wallpaper.Wallpaper
import com.chow.pomegranate.session.AcademicCaptchaSession
import com.chow.pomegranate.session.CookieStorage
import com.chow.pomegranate.session.SecureStore
import com.chow.pomegranate.session.SessionApiClient
import com.chow.pomegranate.session.SessionManager
import com.chow.pomegranate.session.baseAcademicAffairsHttpClient
import com.chow.pomegranate.session.createSecureStore
import com.chow.pomegranate.session.sessionAcademicAffairsHttpClient
import com.chow.pomegranate.tool.ocr.OcrEngine
import com.chow.pomegranate.tool.ocr.createCaptchaOcrEngine
import io.ktor.client.HttpClient
import org.koin.core.annotation.ComponentScan
import org.koin.core.annotation.Module
import org.koin.core.annotation.Singleton
import com.chow.pomegranate.network.*

@Module
@ComponentScan("com.chow.pomegranate")
class AppModule {
    @Singleton
    fun database(): AppDatabase = createAppDatabase()

    @Singleton
    fun otpAccountDao(database: AppDatabase): OtpAccountDao = database.otpAccountDao()

    @Singleton
    fun userDao(database: AppDatabase): UserDao = database.userDao()

    @Singleton
    fun academicSnapshotDao(database: AppDatabase): AcademicSnapshotDao = database.academicSnapshotDao()

    @Singleton
    fun extracurricularSessionDao(database: AppDatabase): ExtracurricularSessionDao =
        database.extracurricularSessionDao()

    @Singleton
    fun cookieStorage(): CookieStorage = CookieStorage()

    @Singleton
    fun webVpnRouter(): WebVpnUrlRouter = WebVpnUrlRouter()

    @Singleton
    fun webVpnSession(
        preferences: com.chow.pomegranate.repository.AppPreferenceRepository,
        secureStore: SecureStore,
        router: WebVpnUrlRouter
    ): WebVpnSession = WebVpnSession(PreferenceWebVpnPersistence(preferences, secureStore), router)

    /**
     * 原始客户端，用于登录、登出与会话校验，避免递归重新登录。
     *
     * 包装为 [SessionApiClient]，以免与业务客户端同类型冲突。
     */
    @Singleton
    fun sessionApiClient(cookieStorage: CookieStorage, webVpn: WebVpnSession): SessionApiClient =
        SessionApiClient(baseAcademicAffairsHttpClient(cookieStorage, webVpn))

    @Singleton
    fun academicCaptchaSession(webVpn: WebVpnSession): AcademicCaptchaSession {
        val cookies = CookieStorage()
        val auth = AuthImpl(baseAcademicAffairsHttpClient(cookies, webVpn))
        return AcademicCaptchaSession(cookies, auth::getCaptcha)
    }

    /** 业务客户端，登录失效时自动重新登录并重放请求。 */
    @Singleton
    fun httpClient(
        cookieStorage: CookieStorage,
        sessionManager: Lazy<SessionManager>,
        webVpn: WebVpnSession,
    ): HttpClient = sessionAcademicAffairsHttpClient(cookieStorage, sessionManager, webVpn)

    @Singleton
    fun ocrEngine(): OcrEngine = createCaptchaOcrEngine()

    @Singleton
    fun secureStore(): SecureStore = createSecureStore()

    @Singleton
    fun academicAffairs(
        client: HttpClient,
        demo: MockAcademicAffairs,
        mode: DemoModeRepository,
        session: SessionManagerImpl,
        auth: AcademicAffairs.Auth,
    ): AcademicAffairs =
        SwitchingAcademicAffairs(AcademicAffairsImpl(client, session.userId, auth), demo, mode)

    @Singleton
    fun mockAcademicAffairs(): MockAcademicAffairs = MockAcademicAffairs()

    @Singleton
    fun sessionManager(
        real: SessionManagerImpl,
        demo: MockAcademicAffairs,
        mode: DemoModeRepository,
    ): SessionManager = DemoSessionManager(real, demo, mode)

    /** 登录请求使用共享 Cookie 的原始客户端，避免等待由登录本身建立的会话。 */
    @Singleton
    fun academicAffairsAuth(sessionApiClient: SessionApiClient): AcademicAffairs.Auth =
        AuthImpl(sessionApiClient.client)

    /** 学业模块，供培养方案等仓库使用。 */
    @Singleton
    fun academicAffairsAcademic(academicAffairs: AcademicAffairs): AcademicAffairs.Academic =
        academicAffairs.academic

    @Singleton
    fun extracurricularActivity(
        mode: DemoModeRepository,
        session: Lazy<SessionManagerImpl>,
        webVpn: WebVpnSession
    ): ExtracurricularActivity =
        SwitchingExtracurricularActivity(
            ExtracurricularActivity(webVpn),
            MockExtracurricularActivity(),
            mode,
            session,
        )

    @Singleton
    fun academicNotice(): AcademicNotice = AcademicNotice()

    @Singleton
    internal fun careerTalks(): CareerTalks = CareerTalks()

    @Singleton
    internal fun catalog(webVpn: WebVpnSession): LibraryCatalog = libraryCatalog(webVpn)

    @Singleton
    fun wallpaper(): Wallpaper = Wallpaper()

    @Singleton
    fun cet(): CET = CET()
}
