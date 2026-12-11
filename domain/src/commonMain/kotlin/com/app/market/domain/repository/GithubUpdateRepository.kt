package com.app.market.domain.repository

import com.app.market.domain.model.github.GithubRateLimit
import com.app.market.domain.model.github.GithubRepoSummary
import com.app.market.domain.model.github.GithubTrackedApp
import com.app.market.domain.model.github.GithubUpdate
import kotlinx.coroutines.flow.StateFlow

/** GitHub 软件更新：跟踪仓库的 Releases 并给出最新可用版本。 */
interface GithubUpdateRepository {
    val tracked: StateFlow<List<GithubTrackedApp>>

    /** 新增跟踪；返回 false 表示仓库或包名解析不出来。 */
    suspend fun add(owner: String, repo: String, packageName: String, label: String): Boolean

    suspend fun remove(key: String)

    /** 是否跟踪预发布版本。 */
    suspend fun setPreferPrerelease(key: String, value: Boolean)

    /** 是否同时跟踪 Actions 最新构建。 */
    suspend fun setCheckActions(key: String, value: Boolean)

    /** 忽略指定版本（传空串表示取消忽略）。 */
    suspend fun ignoreTag(key: String, tag: String)

    /** 逐个仓库取最新 release；单个失败只在该项上带 error，不影响其它项。 */
    suspend fun checkAll(onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }): List<GithubUpdate>

    /** 上一次检查的完整结果：开机/切页时先铺出来，不用等网络。 */
    suspend fun cachedUpdates(): List<GithubUpdate>

    /** 存下这一轮结果（只在整轮成功时写）。 */
    suspend fun saveCachedUpdates(items: List<GithubUpdate>)

    /** 已解析过的远端 APK 清单：键为 `owner/repo@tag`，返回 包名 to versionCode。 */
    suspend fun cachedManifest(key: String): Pair<String, Long>?

    suspend fun saveManifest(key: String, packageName: String, versionCode: Long)

    /** 上一次检查完成的时间戳（毫秒），0 表示从没检查过。 */
    val lastCheckedAt: StateFlow<Long>

    /** 进入 GitHub 软件更新 / Fork 跟进页时是否自动检查；默认关。 */
    val autoRefreshOnOpen: StateFlow<Boolean>

    suspend fun setAutoRefreshOnOpen(value: Boolean)

    /** 后台定时检查间隔（小时），0 表示关闭。 */
    val checkIntervalHours: StateFlow<Int>

    suspend fun setCheckInterval(hours: Int)

    /** 当前令牌（私有仓库下载要带）。 */
    val token: StateFlow<String>

    /** 搜索页是否显示 GitHub 源。 */
    val githubSearchEnabled: StateFlow<Boolean>

    suspend fun setGithubSearchEnabled(value: Boolean)

    /** 只看「像应用」的仓库（按语言与描述粗筛）。 */
    suspend fun hasApkRelease(owner: String, repo: String): Result<Boolean>

    /** 仅 Wi-Fi 下载。 */
    val wifiOnly: StateFlow<Boolean>

    suspend fun setWifiOnly(value: Boolean)

    /** 查一次 GitHub 额度。 */
    suspend fun rateLimit(): Result<GithubRateLimit>

    /** 下载用的加速前缀；空串表示直连 GitHub。 */
    val mirrorPrefix: StateFlow<String>

    suspend fun setMirrorPrefix(prefix: String)

    /** 搜索 GitHub 仓库（发现页用）。 */
    suspend fun searchRepos(query: String, page: Int = 1): Result<List<GithubRepoSummary>>

    /** 当前令牌账号的星标仓库。 */
    suspend fun starredRepos(): Result<List<GithubRepoSummary>>

    /** 别人的 star（公开仓库，不需要令牌也能看一部分）。 */
    suspend fun userStars(username: String): Result<List<GithubRepoSummary>>

    /** 只查一个仓库（应用自更新用）。 */
    suspend fun checkOne(app: GithubTrackedApp): GithubUpdate

    suspend fun markChecked()

    /** 从仓库 URL 里拆 owner/repo，容错 "https://github.com/a/b"、"a/b"、".git" 后缀。 */
    fun parseRepoUrl(raw: String): Pair<String, String>?
}
