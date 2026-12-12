package com.chow.pomegranate.repository

import com.chow.pomegranate.session.LocalAccount
import com.chow.pomegranate.session.SessionExpiredException
import com.chow.pomegranate.session.SessionManager
import com.chow.pomegranate.session.SessionState
import com.chow.pomegranate.utils.runSuspendCatching
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.KSerializer

internal sealed interface LocalAcademicLoad<out T> {
    data class Data<T>(val value: T, val cachedAtMillis: Long? = null) : LocalAcademicLoad<T>
    data object NotLoggedIn : LocalAcademicLoad<Nothing>
    data class Failure(val error: Throwable) : LocalAcademicLoad<Nothing>
}

internal fun <T> AcademicSnapshotRepository.loadLocalFirst(
    session: SessionManager,
    account: LocalAccount,
    key: String,
    serializer: KSerializer<T>,
    secondClassroom: Boolean = false,
    manual: Boolean = false,
    policy: SyncPolicy = SyncPolicy.OnEntry,
    fetch: suspend () -> T,
) = flow {
    readSnapshot(account, key, serializer)?.let {
        emit(LocalAcademicLoad.Data(it.value, it.syncedAtMillis))
        if (!manual && policy.reuse(it.syncedAtMillis)) return@flow
    }
    val ready = runSuspendCatching { session.awaitSync(account, secondClassroom, manual) }.getOrElse {
        emit(LocalAcademicLoad.Failure(it))
        return@flow
    }
    if (!ready) {
        emit(LocalAcademicLoad.NotLoggedIn)
        val state = if (secondClassroom) session.secondClassroomState else session.state
        combine(session.userId, state) { id, service ->
            id == account.userId && service == SessionState.Active
        }.first { it }
    }
    val result = runSuspendCatching { sync(session, account, key, serializer, secondClassroom, fetch) }
    emit(result.fold(
        onSuccess = { LocalAcademicLoad.Data(it) },
        onFailure = {
            if (it is SessionExpiredException) LocalAcademicLoad.NotLoggedIn else LocalAcademicLoad.Failure(it)
        },
    ))
}
