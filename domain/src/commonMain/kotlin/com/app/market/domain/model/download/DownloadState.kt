package com.app.market.domain.model.download

import com.app.market.domain.model.install.InstallFailureCode
import com.app.market.domain.model.market.AppSource

data class DownloadState(
    val appId: Long,
    val packageName: String,
    val displayName: String,
    val progress: Int?,
    val phase: DownloadPhase = DownloadPhase.QUEUED,
    val savedPackageId: String? = null,
    val errorMessage: String = "",
    /** 失败归类。界面按它出主文案，[errorMessage] 只作技术细节；旧任务没有这个字段时为 null。 */
    val failureCode: InstallFailureCode? = null,
    val icon: String = "",
    val versionName: String = "",
    val versionCode: Long = 0L,
    val source: AppSource? = null,
) {
    val isComplete: Boolean get() = phase == DownloadPhase.DOWNLOADED && savedPackageId != null
    val isPaused: Boolean get() = phase == DownloadPhase.PAUSED
}

enum class DownloadPhase {
    QUEUED,
    DOWNLOADING,
    PAUSED,
    INSTALLING,
    AWAITING_USER_ACTION,
    DOWNLOADED,
    FAILED,
}
