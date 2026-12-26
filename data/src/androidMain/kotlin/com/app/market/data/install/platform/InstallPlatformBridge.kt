package com.app.market.data.install.platform

import android.content.IntentSender

interface InstallTaskLauncher {
    fun start(taskId: String)
}

interface SavedPackageInstallLauncher {
    suspend fun installSavedPackage(savedPackageId: String)
}

interface InstallStatusIntentFactory {
    fun create(taskId: String, sessionId: Int, packageName: String, displayName: String): IntentSender
}

interface ExternalInstallerLauncher {
    fun launch(packageName: String, artifactUris: List<String>)
}

interface InstallTaskProcessor {
    suspend fun process(taskId: String)
    suspend fun onUnhandledFailure(taskId: String, error: Throwable)
    fun cancelTask(taskId: String)
}

interface InstallResultHandler {
    /**
     * 会话需要用户确认。[sessionId] 与 [onResult] 同源：任务重试复用 taskId，
     * 旧会话的迟到「待确认」回执同样要靠它甄别，缺省为 null 时按老行为处理。
     */
    suspend fun onPendingUserAction(taskId: String, sessionId: Int?)

    /**
     * 安装会话的回执。
     *
     * [sessionId] 必须带上：任务重试会复用同一个 taskId，旧会话的迟到回执与新会话的回执
     * 只能靠它区分，否则一次延迟送达就能把正在装的新任务判成失败。
     * 意图里没有该字段（兼容路径）时传 null，按老行为处理。
     */
    suspend fun onResult(taskId: String, sessionId: Int?, status: Int, message: String?)
    suspend fun onPackageChanged(packageName: String)
}
