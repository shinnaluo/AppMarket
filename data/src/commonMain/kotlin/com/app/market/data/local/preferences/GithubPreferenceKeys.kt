package com.app.market.data.local.preferences

import com.app.market.data.local.StringPreferenceKey

object GithubPreferenceKeys {
    private const val NS = "github_updates"
    val Tracked = StringPreferenceKey(NS, "tracked")
    /** 搜索页是否提供 GitHub 源 */
    val GithubSearchEnabled = com.app.market.data.local.BooleanPreferenceKey(NS, "search_enabled", default = true)

    /** 仅 Wi-Fi 下载：移动网络下不自动开始 */
    val WifiOnly = com.app.market.data.local.BooleanPreferenceKey(NS, "wifi_only", default = false)

    /** 进入 GitHub 软件更新 / Fork 跟进页时是否自动检查一次；默认关，只看上次结果。 */
    val AutoRefreshOnOpen = com.app.market.data.local.BooleanPreferenceKey(NS, "auto_refresh_on_open", default = false)

    /** 上一次检查完成的时间戳（毫秒）。 */
    val LastCheck = StringPreferenceKey(NS, "last_check")

    /**
     * 上一次检查各仓库返回的 ETag（JSON 对象 key→etag）。
     *
     * 有它才能在重启后继续带 If-None-Match：仓库没发新版时 GitHub 直接回 304，
     * 不用再把几十 KB 的 Release 正文拉一遍，整轮检查能快一大截。
     */
    val EtagCache = StringPreferenceKey(NS, "etag_cache")

    /** 上一次检查的完整结果（JSON 数组），启动时先读它铺列表。 */
    val UpdatesCache = StringPreferenceKey(NS, "updates_cache")

    /** 导入器里被忽略的仓库（JSON 数组，元素为 owner/repo）。 */
    val StarIgnored = StringPreferenceKey(NS, "star_ignored")

    /** 用户自建分组（JSON 数组：`[{id,name,keys[]}]`）。 */
    val Groups = StringPreferenceKey(NS, "groups")

    /** 上一次 fork 对比完成的时间戳（毫秒），Fork 跟进页标题旁显示。 */
    val ForkLastCheck = StringPreferenceKey(NS, "fork_last_check")

    /** 上一次 fork 对比结果（JSON 数组）。 */
    val ForksCache = StringPreferenceKey(NS, "forks_cache")

    /** 被「忽略跟进」的 fork（JSON 数组，元素为 owner/repo）：不参与对比，也不再占列表位置。 */
    val ForkIgnored = StringPreferenceKey(NS, "fork_ignored")

    /** 已解析过的远端 APK 清单，键 `owner/repo@tag`，值为 `包名|versionCode`。 */
    val ManifestCache = StringPreferenceKey(NS, "manifest_cache")

    /** Fork 跟进用的 GitHub 令牌（PAT，仅本地保存）。 */
    val Token = StringPreferenceKey(NS, "token")

    /**
     * 用户「忽略此版本」记下的 tag，键形如 `ignored/{owner}/{repo}`。
     *
     * 按仓库而不是按跟踪项存：同一个仓库换个包名再跟踪、或者先从发现页忽略，
     * 都不该把这条记录丢掉。
     */
    fun ignoredTag(owner: String, repo: String) = StringPreferenceKey(NS, "ignored/$owner/$repo")
}
