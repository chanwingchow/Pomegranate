package com.chow.pomegranate.repository

import com.chow.pomegranate.data.local.AppDatabase
import com.chow.pomegranate.data.local.OtpAccountDao
import com.chow.pomegranate.data.local.OtpAccountEntity
import com.chow.pomegranate.tool.otp.TotpGenerator
import kotlinx.coroutines.flow.Flow
import org.koin.core.annotation.Single
import kotlin.time.Clock

/** OTP 账户仓库。 */
@Single
class OtpAccountRepository(database: AppDatabase) {
    private val dao: OtpAccountDao = database.otpAccountDao()

    /** 观察全部账户。 */
    fun observeAll(): Flow<List<OtpAccountEntity>> = dao.observeAll()

    /** 选择六位验证码条目时只读取显示名称。 */
    internal fun observeSixDigitLabels() = dao.observeSixDigitLabels()

    /** 根据显式选择的条目生成一次口令。条目已删除或位数已改变时返回 null。 */
    internal suspend fun sixDigitCode(id: Long, epochSeconds: Long = Clock.System.now().epochSeconds): String? {
        val account = dao.account(id)?.takeIf { it.digits == 6 } ?: return null
        return TotpGenerator(account.secret, account.digits, account.periodSeconds).generate(epochSeconds)
    }

    /** 返回指定账户。 */
    suspend fun get(id: Long): OtpAccountEntity? = dao.account(id)

    /** 保存账户，并返回账户 ID。 */
    suspend fun save(account: OtpAccountEntity): Long {
        val normalized = normalizeOtpAccount(account)
        return dao.save(normalized)
    }

    /** 只删除确认过的 ID；空选择不执行写入。 */
    suspend fun deleteAccounts(ids: List<Long>): Int =
        if (ids.isEmpty()) 0 else dao.deleteAccounts(ids.distinct())

    /** 删除账户。 */
    suspend fun delete(account: OtpAccountEntity) = dao.delete(account)
}

/** 规范化并验证 OTP 账户。 */
internal fun normalizeOtpAccount(account: OtpAccountEntity): OtpAccountEntity {
    val normalized = account.copy(
        issuer = account.issuer.trim(),
        accountName = account.accountName.trim(),
        secret = account.secret.trim().uppercase().filterNot { it == ' ' || it == '-' },
    )
    require(normalized.issuer.isNotEmpty()) { "服务名称不能为空。" }
    require(normalized.accountName.isNotEmpty()) { "账户名称不能为空。" }
    TotpGenerator(
        secret = normalized.secret,
        digits = normalized.digits,
        periodSeconds = normalized.periodSeconds,
    )
    return normalized
}
