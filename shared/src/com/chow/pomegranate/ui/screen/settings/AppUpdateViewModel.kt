package com.chow.pomegranate.ui.screen.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.chow.pomegranate.BuildConfig
import com.chow.pomegranate.Res
import com.chow.pomegranate.cannot_read_update_package
import com.chow.pomegranate.check_updates_failed
import com.chow.pomegranate.data.local.PreferenceKeys
import com.chow.pomegranate.repository.AppPreferenceRepository
import com.chow.pomegranate.service.update.AppRelease
import com.chow.pomegranate.service.update.AppUpdate
import com.chow.pomegranate.service.update.AppUpdates
import com.chow.pomegranate.service.update.PendingUpdateDownload
import com.chow.pomegranate.service.update.UpdateDownloadProgress
import com.chow.pomegranate.service.update.UpdateFailure
import com.chow.pomegranate.service.update.UpdateFeedback
import com.chow.pomegranate.service.update.UpdateInstaller
import com.chow.pomegranate.service.update.UpdatePackage
import com.chow.pomegranate.service.update.UpdateTarget
import com.chow.pomegranate.system_installer_open_failed
import com.chow.pomegranate.update_action_failed
import com.chow.pomegranate.update_download_failed
import com.chow.pomegranate.update_paused_can_resume
import com.chow.pomegranate.update_prompt_setting_failed
import com.chow.pomegranate.update_reminder_save_failed
import com.chow.pomegranate.version_history_load_failed
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.io.files.Path
import org.jetbrains.compose.resources.StringResource
import org.koin.core.annotation.KoinViewModel

internal sealed interface AppUpdateState {
    data class Available(val update: AppUpdate, val error: StringResource? = null) : AppUpdateState
    data class Downloading(
        val download: PendingUpdateDownload,
        val progress: UpdateDownloadProgress = UpdateDownloadProgress(),
        val stopping: Boolean = false,
    ) : AppUpdateState

    data class Paused(
        val download: PendingUpdateDownload,
        val received: Long,
        val error: StringResource? = null,
    ) : AppUpdateState

    data class Ready(
        val update: AppUpdate,
        val asset: UpdatePackage,
        val path: Path,
        val opening: Boolean = false,
        val message: UpdateFeedback? = null,
        val error: StringResource? = null,
    ) : AppUpdateState
}

internal sealed interface ReleaseHistoryState {
    data object Loading : ReleaseHistoryState
    data class Loaded(val releases: List<AppRelease>) : ReleaseHistoryState
    data class Failed(val message: StringResource) : ReleaseHistoryState
}

internal val AppUpdateState.release: AppRelease
    get() = when (this) {
        is AppUpdateState.Available -> update.release
        is AppUpdateState.Downloading -> download.update.release
        is AppUpdateState.Paused -> download.update.release
        is AppUpdateState.Ready -> update.release
    }

@KoinViewModel
internal class AppUpdateViewModel(private val preferences: AppPreferenceRepository) : ViewModel() {
    private val updates = AppUpdates()
    private val mutableState = MutableStateFlow<AppUpdateState?>(null)
    val state = mutableState.asStateFlow()
    private val mutableLatest = MutableStateFlow<AppUpdate?>(null)
    val latest = mutableLatest.asStateFlow()
    private val mutableLatestResolved = MutableStateFlow(false)
    val latestResolved = mutableLatestResolved.asStateFlow()
    private val mutableCheckError = MutableStateFlow<StringResource?>(null)
    val checkError = mutableCheckError.asStateFlow()
    private val mutableStartupPromptPending = MutableStateFlow(false)
    val startupPromptPending = mutableStartupPromptPending.asStateFlow()
    private val mutableInstallPromptPending = MutableStateFlow(false)
    val installPromptPending = mutableInstallPromptPending.asStateFlow()
    val startupPromptsEnabled = preferences.observe(PreferenceKeys.STARTUP_UPDATE_PROMPTS)
        .map { it != "false" }
        .stateIn(viewModelScope, SharingStarted.Eagerly, true)
    private val mutableStartupPromptsError = MutableStateFlow<StringResource?>(null)
    val startupPromptsError = mutableStartupPromptsError.asStateFlow()
    private val mutableHistory = MutableStateFlow<ReleaseHistoryState>(ReleaseHistoryState.Loading)
    val history = mutableHistory.asStateFlow()
    private var latestRequest: Job? = null
    private var historyRequest: Job? = null
    private var operation: Job? = null

    fun checkAtStartup(installer: UpdateInstaller?) {
        if (latestRequest == null) checkLatest(installer, startup = true)
    }

    fun openUpdate(installer: UpdateInstaller?) {
        if (mutableState.value == null && latestRequest?.isActive != true) checkLatest(
            installer,
            startup = false
        )
    }

    private fun checkLatest(installer: UpdateInstaller?, startup: Boolean) {
        mutableLatestResolved.value = false
        mutableCheckError.value = null
        latestRequest = viewModelScope.launch {
            try {
                if (startup && installer != null) restoreDownload(installer)
                val update = updates.latestUpdate(BuildConfig.versionName, installer?.target)
                mutableLatest.value = update
                if (update != null) {
                    val offer = mutableState.value == null
                    if (offer) mutableState.value = AppUpdateState.Available(update)
                    mutableStartupPromptPending.value = startup && offer && shouldShowStartupUpdate(
                        version = update.release.version,
                        enabled = preferences.get(PreferenceKeys.STARTUP_UPDATE_PROMPTS) != "false",
                        skipped = preferences.get(PreferenceKeys.SKIPPED_UPDATE_VERSIONS),
                        deferred = preferences.get(PreferenceKeys.DEFERRED_UPDATE),
                        nowMillis = Clock.System.now().toEpochMilliseconds(),
                    )
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                mutableCheckError.value = error.updateMessage(Res.string.check_updates_failed)
            } finally {
                mutableLatestResolved.value = true
            }
        }
    }

    private suspend fun restoreDownload(installer: UpdateInstaller) {
        try {
            val saved = updates.savedDownload(installer.directory) ?: return
            if (!saved.update.release.isNewerThan(BuildConfig.versionName)) {
                updates.discardDownload(installer.directory, saved)
                return
            }
            if (installer.activeDownload() == saved) {
                startTransfer(saved, installer)
                return
            }
            val file = updates.savedPackage(installer.directory, saved.asset)
            mutableState.value =
                if (file != null) AppUpdateState.Ready(saved.update, saved.asset, file)
                else AppUpdateState.Paused(
                    saved,
                    updates.savedProgress(installer.directory, saved.asset)
                )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Still check for new releases if a stored update is no longer readable.
        }
    }

    fun takeInstallPrompt(): Boolean =
        mutableInstallPromptPending.compareAndSet(expect = true, update = false)

    fun takeStartupPrompt(): Boolean {
        val pending = mutableStartupPromptPending.value
        mutableStartupPromptPending.value = false
        return pending && startupPromptsEnabled.value
    }

    fun setStartupPromptsEnabled(enabled: Boolean) {
        viewModelScope.launch {
            mutableStartupPromptsError.value = null
            try {
                preferences.set(PreferenceKeys.STARTUP_UPDATE_PROMPTS, enabled.toString())
                if (!enabled) mutableStartupPromptPending.value = false
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                mutableStartupPromptsError.value = Res.string.update_prompt_setting_failed
            }
        }
    }

    fun postponeStartupPrompt(skipVersion: Boolean, onSaved: () -> Unit) {
        val available = mutableState.value as? AppUpdateState.Available ?: return
        if (operation?.isActive == true) return
        val version = available.update.release.version
        operation = viewModelScope.launch {
            try {
                if (skipVersion) {
                    val skipped = preferences.get(PreferenceKeys.SKIPPED_UPDATE_VERSIONS)
                        ?.split(',').orEmpty()
                    preferences.set(
                        PreferenceKeys.SKIPPED_UPDATE_VERSIONS,
                        (skipped + version).filter(String::isNotEmpty).distinct().joinToString(","),
                    )
                } else {
                    val until = Clock.System.now() + 1.days
                    preferences.set(
                        PreferenceKeys.DEFERRED_UPDATE,
                        "$version:${until.toEpochMilliseconds()}"
                    )
                }
                onSaved()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                mutableState.value = available.copy(error = Res.string.update_reminder_save_failed)
            }
        }
    }

    fun loadHistory(target: UpdateTarget?) {
        if (historyRequest?.isActive == true || mutableHistory.value is ReleaseHistoryState.Loaded) return
        mutableHistory.value = ReleaseHistoryState.Loading
        historyRequest = viewModelScope.launch {
            mutableHistory.value = try {
                ReleaseHistoryState.Loaded(updates.releases(target))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                ReleaseHistoryState.Failed(error.updateMessage(Res.string.version_history_load_failed))
            }
        }
    }

    fun download(asset: UpdatePackage, installer: UpdateInstaller) {
        val current = mutableState.value as? AppUpdateState.Available ?: return
        if (operation?.isActive == true || asset !in current.update.packages) return
        startTransfer(PendingUpdateDownload(current.update, asset), installer)
    }

    fun resumeDownload(installer: UpdateInstaller) {
        val current = mutableState.value as? AppUpdateState.Paused ?: return
        if (operation?.isActive != true) startTransfer(
            current.download,
            installer,
            current.received
        )
    }

    private fun startTransfer(
        download: PendingUpdateDownload,
        installer: UpdateInstaller,
        received: Long = 0
    ) {
        mutableState.value = AppUpdateState.Downloading(download, UpdateDownloadProgress(received))
        operation = viewModelScope.launch {
            mutableState.value = try {
                updates.rememberDownload(installer.directory, download)
                val path = installer.download(updates, download) { progress ->
                    ensureActive()
                    mutableState.update { state ->
                        if (state is AppUpdateState.Downloading && state.download == download && !state.stopping) {
                            state.copy(progress = progress)
                        } else {
                            state
                        }
                    }
                }
                AppUpdateState.Ready(download.update, download.asset, path)
            } catch (cancelled: CancellationException) {
                ensureActive()
                paused(download, installer, Res.string.update_paused_can_resume)
            } catch (error: Exception) {
                ensureActive()
                paused(download, installer, error.updateMessage(Res.string.update_download_failed))
            }
            if (mutableState.value is AppUpdateState.Ready) mutableInstallPromptPending.value = true
        }
    }

    fun pauseDownload(installer: UpdateInstaller) = stopDownload(installer, discard = false)

    fun cancelDownload(installer: UpdateInstaller) = stopDownload(installer, discard = true)

    private fun stopDownload(installer: UpdateInstaller, discard: Boolean) {
        val current = mutableState.value
        val download = when (current) {
            is AppUpdateState.Downloading -> {
                if (current.stopping) return
                mutableState.value = current.copy(stopping = true)
                current.download
            }

            is AppUpdateState.Paused -> {
                if (!discard || operation?.isActive == true) return
                current.download
            }

            else -> return
        }
        val transfer = operation
        operation = viewModelScope.launch {
            try {
                transfer?.cancelAndJoin()
                installer.pauseDownload()
                if (discard) {
                    updates.discardDownload(installer.directory, download)
                    mutableState.value =
                        AppUpdateState.Available(mutableLatest.value ?: download.update)
                } else {
                    val file = updates.savedPackage(installer.directory, download.asset)
                    mutableState.value = if (file != null) AppUpdateState.Ready(
                        download.update,
                        download.asset,
                        file
                    )
                    else paused(download, installer)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                mutableState.value = paused(download, installer, Res.string.update_action_failed)
            }
        }
    }

    private suspend fun paused(
        download: PendingUpdateDownload,
        installer: UpdateInstaller,
        error: StringResource? = null
    ): AppUpdateState.Paused {
        val received = try {
            updates.savedProgress(installer.directory, download.asset)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            0L
        }
        return AppUpdateState.Paused(download, received, error)
    }

    fun openInstaller(installer: UpdateInstaller) {
        val current = mutableState.value as? AppUpdateState.Ready ?: return
        if (operation?.isActive == true) return
        mutableState.value = current.copy(opening = true, message = null, error = null)
        operation = viewModelScope.launch {
            try {
                updates.verify(current.path, current.asset)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                mutableState.value = AppUpdateState.Available(
                    current.update, error.updateMessage(Res.string.cannot_read_update_package),
                )
                return@launch
            }
            mutableState.value = try {
                current.copy(message = installer.open(current.path))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                current.copy(
                    message = null,
                    error = error.updateMessage(Res.string.system_installer_open_failed)
                )
            }
        }
    }

    override fun onCleared() {
        updates.close()
    }

    private fun Exception.updateMessage(fallback: StringResource): StringResource =
        (this as? UpdateFailure)?.reason ?: fallback
}

internal fun shouldShowStartupUpdate(
    version: String,
    enabled: Boolean,
    skipped: String?,
    deferred: String?,
    nowMillis: Long,
): Boolean {
    if (!enabled || version in skipped?.split(',').orEmpty()) return false
    val deferredVersion = deferred?.substringBefore(':')
    val until = deferred?.substringAfter(':', "")?.toLongOrNull()
    return deferredVersion != version || until == null || nowMillis >= until
}
