package com.app.market.domain.repository

import com.app.market.domain.model.download.DownloadMeta
import com.app.market.domain.model.download.DownloadState
import com.app.market.domain.model.download.DownloadTaskKey
import com.app.market.domain.model.install.DeltaFallback
import com.app.market.domain.model.install.InstallUserAction
import com.app.market.domain.model.install.RouteSwitch
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

interface DownloadRepository {
    val states: StateFlow<Map<String, DownloadState>>
    val taskStates: StateFlow<Map<DownloadTaskKey, DownloadState>>
    val installedPackages: SharedFlow<String>
    val deltaFallbacks: SharedFlow<DeltaFallback>

    /** 一条线路失败、正在换下一条。界面用它说明「不是在卡着」。 */
    val routeSwitches: SharedFlow<RouteSwitch>
    val pendingUserAction: StateFlow<InstallUserAction?>
    fun start(meta: DownloadMeta, installAfterDownload: Boolean = true)
    fun install(packageName: String)
    fun cancel(packageName: String)
    fun cancel(packageName: String, versionCode: Long)
    fun clear(packageName: String)
    fun consumePendingUserAction()

    /** 续传被系统中断（冻结 / 后台起服务被拒）而暂停的任务；回到前台或冷启动时调用。 */
    fun resumeInterrupted() = Unit

    /** 对账：已装成功但状态还停在安装中的任务（回执/广播丢失）；回到前台或冷启动时调用。 */
    fun reconcilePendingInstalls() = Unit
}
