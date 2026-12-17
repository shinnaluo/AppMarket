package com.app.market.domain.repository

import com.app.market.domain.model.github.GithubApkAsset
import com.app.market.domain.model.github.GithubRateLimit
import com.app.market.domain.model.github.GithubRepoSummary
import com.app.market.domain.model.github.GithubTrackedApp
import com.app.market.domain.model.github.GithubUpdate
import kotlinx.coroutines.flow.StateFlow

/** GitHub 软件更新：跟踪仓库的 Releases 并给出最新可用版本。 */
interface GithubUpdateRepository {
    val tracked: StateFlow<List<GithubTrackedApp>>

    /**
     * 新增跟踪；返回 false 表示 owner/repo 解析不出来。
     *
     * [packageName] 允许为空：从星标列表批量导入时，包名要靠「验证 APK」或检测时才确定，
     * 不能因为还没包名就拒绝加入。
     */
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
    /** 搜索 GitHub 仓库（发现页用）。 */
    suspend fun searchRepos(query: String, page: Int = 1): Result<List<GithubRepoSummary>>

    /** 当前令牌账号的星标仓库。 */
    suspend fun starredRepos(): Result<List<GithubRepoSummary>>

    /** 别人的 star（公开仓库，不需要令牌也能看一部分）。 */
    suspend fun userStars(username: String): Result<List<GithubRepoSummary>>

    /**
     * 当前账号自己 fork 的仓库。
     *
     * fork 出来的仓库和「本体」是两回事：同一个应用会以 owner/repo 出现两次，
     * 导入列表里混着它们既认不出哪个是上游，也会让人误把自己的改动版点亮。
     * 单独一个来源列出来，星标那边一律剔除。
     */
    suspend fun forkedRepos(): Result<List<GithubRepoSummary>>

    /**
     * 别人的星标列表（`github.com/stars/owner/lists/slug`）。
     *
     * REST 没有「读别人的 star 列表」的接口（GraphQL 又要额外 scope），这里跟 G-Update 一样
     * 抓列表页 HTML，只取 owner/repo，所以这些条目没有描述和 topics。
     */
    suspend fun starListRepos(owner: String, slug: String): Result<List<GithubRepoSummary>>

    /** 最新 Release 里最适合安装的那个 apk（跳过 armeabi/x86 分包），没有则 null。 */
    suspend fun latestApkAsset(owner: String, repo: String): Result<GithubApkAsset?>

    /** 导入器里被「忽略」的仓库（owner/repo），下次不再出现在候选里。 */
    val starIgnored: StateFlow<Set<String>>

    suspend fun ignoreStar(fullName: String)

    /** 单条恢复：只把这一个仓库从忽略清单里拿掉，别的照旧忽略。 */
    suspend fun unignoreStar(fullName: String)

    suspend fun restoreStarIgnores()

    /** 用户自建分组：默认按类型自动分，想要自己的口径时用这套。 */
    val groups: StateFlow<List<com.app.market.domain.model.github.GithubGroup>>

    /** 新建分组，返回新分组 id。 */
    suspend fun createGroup(name: String): String

    suspend fun renameGroup(id: String, name: String)

    suspend fun deleteGroup(id: String)

    /** 把仓库加进分组（已在组里则忽略）。[fullName] 会统一转小写。 */
    suspend fun addToGroup(id: String, fullName: String)

    suspend fun removeFromGroup(id: String, fullName: String)

    /** 整批覆盖分组（配置备份导入用）：传进来的就是最终结果。 */
    suspend fun replaceGroups(list: List<com.app.market.domain.model.github.GithubGroup>)

    /** 组内手动排序：整组按给定顺序覆盖，调用方传完整列表。 */
    suspend fun reorderGroup(id: String, keys: List<String>) {}

    /** 把一个仓库从 [fromId] 组移到 [toId] 组。 */
    suspend fun moveGroupMember(fromId: String, toId: String, fullName: String) {}

    /** 只查一个仓库（应用自更新用）。 */
    suspend fun checkOne(app: GithubTrackedApp): GithubUpdate

    suspend fun markChecked()

    /** 从仓库 URL 里拆 owner/repo，容错 "https://github.com/a/b"、"a/b"、".git" 后缀。 */
    fun parseRepoUrl(raw: String): Pair<String, String>?
}
