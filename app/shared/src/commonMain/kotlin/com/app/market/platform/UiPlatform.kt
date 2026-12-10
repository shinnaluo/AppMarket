package com.app.market.platform

import com.app.market.domain.model.market.AppSource

interface UiPlatform {
    /** 系统厂商对应的应用商店来源；识别不到返回 null。搜索来源排序据此把品牌源提到首位。 */
    val vendorMarketSource: AppSource? get() = null

    val packageInstallationSupported: Boolean
    fun showToast(message: String)
    /** 用系统浏览器打开链接；不支持时返回 false。 */
    fun openUrl(url: String): Boolean = false
    fun openAppSettings(): Boolean
    fun openUnknownSourcesSettings(): Boolean
    fun openInOtherAppStore(packageName: String): Boolean = false
    fun requestInstalledAppsPermission(onResult: (Boolean) -> Unit): Boolean
    fun requestPostNotificationsPermission(onResult: () -> Unit): Boolean
    suspend fun saveImageToPictures(url: String, fileName: String): ImageSaveResult

    /** 当前平台是否支持"后台下载保护"（免电池优化）引导；桌面端没有这个概念 */
    val backgroundDownloadProtectionSupported: Boolean get() = false

    /** 是否已在系统省电白名单内；未加入时息屏或切后台可能被冻结，下载会中断 */
    fun isBackgroundDownloadProtected(): Boolean = true

    /** 拉起系统的省电白名单 / 厂商省电策略页面；返回是否成功打开 */
    fun requestBackgroundDownloadProtection(): Boolean = false
}
