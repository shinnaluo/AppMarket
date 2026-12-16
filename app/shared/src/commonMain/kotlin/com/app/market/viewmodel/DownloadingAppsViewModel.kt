package com.app.market.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.app.market.domain.model.download.DownloadPhase
import com.app.market.domain.model.download.DownloadState
import com.app.market.domain.model.market.AppSource
import com.app.market.domain.model.market.MarketAppInfo
import com.app.market.domain.repository.DownloadRepository
import com.app.market.domain.repository.MarketSourceRepository
import com.app.market.domain.repository.UpdatePreferencesRepository
import com.app.market.platform.UiPlatform
import com.app.market.resources.Res
import com.app.market.resources.download_failed
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.getString

class DownloadingAppsViewModel(
    private val sources: MarketSourceRepository,
    private val prefs: UpdatePreferencesRepository,
    private val downloads: DownloadRepository,
    private val uiPlatform: UiPlatform,
) : ViewModel() {

    val downloadStates: StateFlow<Map<String, DownloadState>> = downloads.states
    private val pendingResumes = mutableSetOf<String>()

    /** 任务记录里的下载地址可能已过期，恢复前重新拉取元数据；同版本任务会复用暂存数据续传。 */
    fun resume(state: DownloadState) {
        if (!pendingResumes.add(state.packageName)) return
        viewModelScope.launch {
            try {
                val source = state.source ?: prefs.searchSource.value
                runCatchingCancellable {
                    sources.downloadMeta(source, state.toAppInfo(source), state.displayName)
                }
                    .onSuccess { downloads.start(it) }
                    .onFailure { error ->
                        uiPlatform.showToast(error.friendlyErrorMessage(getString(Res.string.download_failed)))
                    }
            } finally {
                pendingResumes.remove(state.packageName)
            }
        }
    }

    fun installDownloaded(packageName: String) = downloads.install(packageName)

    /**
     * 一次网络抖动可能让「全部更新」里十几条一起失败，逐条点重试太费劲。
     * 这里把失败的都重新排一次：并发由下载层自己控，不用在这一层再排队。
     */
    fun retryAllFailed() {
        downloadStates.value.values
            .filter { it.phase == DownloadPhase.FAILED }
            .forEach(::resume)
    }

    /** 全部更新一次排了十几条时，逐条点暂停太麻烦：一键把在跑和排队的都停下。 */
    fun pauseAll() {
        downloadStates.value.values
            .filter { it.phase == DownloadPhase.QUEUED || it.phase == DownloadPhase.DOWNLOADING }
            .forEach { downloads.cancel(it.packageName) }
    }

    /** 与 [pauseAll] 配对：把暂停中的任务一次性接着下。 */
    fun resumeAllPaused() {
        downloadStates.value.values
            .filter { it.phase == DownloadPhase.PAUSED }
            .forEach(::resume)
    }

    /** 一次「全部更新」失败十几条时，逐条左滑删太费劲：一键清掉所有失败任务。 */
    fun clearFailed() {
        downloadStates.value.values
            .filter { it.phase == DownloadPhase.FAILED }
            .forEach { downloads.clear(it.packageName) }
    }

    /** 列表左滑删除：取消仍在跑的任务、丢掉暂存，并从历史里移除。 */
    fun remove(state: DownloadState) = downloads.clear(state.packageName)
    fun pause(packageName: String) = downloads.cancel(packageName)

    private fun DownloadState.toAppInfo(source: AppSource) = MarketAppInfo(
        appId = appId,
        packageName = packageName,
        displayName = displayName,
        publisherName = "",
        versionName = "",
        versionCode = 0L,
        icon = icon,
        apkSize = 0L,
        ratingScore = 0.0,
        source = source,
    )
}
