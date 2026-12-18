package com.app.market.platform

import com.app.market.domain.model.market.AppSource

/** Release 里 APK 的真实包名与版本号，用于「按包名判断更新」。 */
data class ApkManifestInfo(
    val packageName: String,
    val versionCode: Long,
    val versionName: String = "",
)

interface UiPlatform {
    /** 系统厂商对应的应用商店来源；识别不到返回 null。搜索来源排序据此把品牌源提到首位。 */
    val vendorMarketSource: AppSource? get() = null

    val packageInstallationSupported: Boolean
    fun showToast(message: String)
    /** 用系统浏览器打开链接；不支持时返回 false。 */
    fun openUrl(url: String): Boolean = false

    /**
     * 把下载交给应用外部执行：
     * - [viaBrowser] = true：用浏览器打开直链，由浏览器/其他下载器接管
     * - [viaBrowser] = false：入队系统下载管理器，落到系统 Download 目录并带通知栏进度
     *
     * 返回 false 表示该平台不支持，调用方应回退到内置下载。
     */
    fun downloadExternally(
        url: String,
        fileName: String,
        mimeType: String,
        title: String,
        headers: Map<String, String> = emptyMap(),
        viaBrowser: Boolean = false,
    ): Boolean = false

    /** 复制文本到剪贴板。 */
    fun copyToClipboard(text: String) {}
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

    /** 后台把安装确认页弹到前台需要「全屏通知」能力（Android 14+ 需用户授权） */
    val fullScreenIntentConfigurable: Boolean get() = false
    fun isFullScreenIntentAllowed(): Boolean = true
    fun openFullScreenIntentSettings(): Boolean = false

    /** 拉起系统的省电白名单 / 厂商省电策略页面；返回是否成功打开 */
    fun requestBackgroundDownloadProtection(): Boolean = false

    /** 当前平台是否能把备份写成用户能找到的文件 */
    val backupFileSupported: Boolean get() = false

    /** 写一份文本备份（Android 落到「下载/AppMarket」），返回给用户看的位置说明；失败返回 null */
    suspend fun exportBackupFile(fileName: String, content: String): String? = null

    /** 读回最近一份备份：文件名 to 内容；找不到返回 null */
    suspend fun readLatestBackupFile(): Pair<String, String>? = null

    /** 是否支持下后台定时检查 GitHub 更新（只有 Android 有） */

    /** 安排/取消后台定时检查；hours <= 0 表示取消 */

    /**
     * 本机支持的 ABI，按优先级从高到低（Android 就是 Build.SUPPORTED_ABIS）。
     * Release 挂多个 APK 时据此挑出能装在本机的那个；桌面端返回空，表示「不知道架构，别按架构筛」。
     */
    val supportedAbis: List<String> get() = emptyList()

    /** 本应用自己的包名（应用自更新用） */
    val appPackageName: String get() = ""

    /** 本应用当前版本名 */
    val appVersionName: String get() = ""

    /** 读上一次崩溃的堆栈（没有返回 null） */
    suspend fun readLastCrash(): String? = null

    /** 清掉崩溃记录 */
    suspend fun clearLastCrash() {}

    /** 最近一段运行日志（下载换线、安装失败等），供设置页查看/复制 */
    suspend fun recentRunLog(lines: Int = 300): String = ""

    /** 清空运行日志 */
    suspend fun clearRunLog() {}

    /** 当前是否在计费网络（移动数据 / 热点）上 */
    val isMeteredNetwork: Boolean get() = false

    /**
     * 下载远端 APK 到缓存并读出它的包名 / 版本号，用于按包名判断更新。
     * 平台不支持或下载失败返回 null。
     */
    suspend fun inspectApk(url: String, headers: Map<String, String> = emptyMap()): ApkManifestInfo? = null

    /**
     * 检测进度常驻通知（HyperOS 上会以胶囊 / 超级岛形式挂在状态栏）。
     * [total] 为 0 表示还不知道总数，走不确定进度。
     */
    fun showCheckProgress(title: String, text: String, done: Int = 0, total: Int = 0, session: String = "default") {}

    /** 检测结束：更新成结果通知（[updates] 个可更新 / [forks] 个可快进）。 */
    /**
     * [criticalText] 是超级岛/胶囊上的短关键文本（≤4 字）。以前这条在平台层写死成中文「完成」，
     * 英文界面下会冒出一个中文词，所以改由调用方传本地化文案。
     */
    fun showCheckResult(
        title: String,
        text: String,
        autoHideSeconds: Int = 3,
        session: String = "default",
        criticalText: String = "",
    ) {}

    /** 收掉进度通知（没有结果可报时用）。 */
    fun clearCheckProgress(session: String = "default") {}
}
