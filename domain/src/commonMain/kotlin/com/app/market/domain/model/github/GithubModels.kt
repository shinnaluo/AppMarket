package com.app.market.domain.model.github

/** 被跟踪的一个 GitHub 仓库（一个仓库一个已安装包）。 */
data class GithubTrackedApp(
    val owner: String,
    val repo: String,
    val packageName: String,
    val label: String,
    val preferPrerelease: Boolean = false,
    /** 用户忽略的版本 tag；等于最新 tag 时不提示更新。 */
    val ignoredTag: String = "",
    /** 同时跟踪 Actions 最新一次构建（产物变了也提示）。 */
    val checkActions: Boolean = false,
) {
    val key: String get() = "$owner/$repo#$packageName"
    val repoUrl: String get() = "https://github.com/$owner/$repo"
}

data class GithubAsset(
    val name: String,
    val url: String,
    val size: Long,
    /** Release 资产 id：私有仓库要靠它走 API 带令牌下载 */
    val id: Long = 0L,
)

/** GitHub API 额度（5000/小时，匿名 60/小时）。 */
data class GithubRateLimit(
    val limit: Int = 0,
    val remaining: Int = 0,
    val resetAtMillis: Long = 0L,
)

/** 一次检查结果：latest 字段为空表示没有可用 release。 */
data class GithubUpdate(
    val app: GithubTrackedApp,
    val tag: String = "",
    val releaseUrl: String = "",
    val publishedAt: String = "",
    val notes: String = "",
    val prerelease: Boolean = false,
    val assets: List<GithubAsset> = emptyList(),
    val error: String? = null,
    val runId: Long = 0L,
    val runUrl: String = "",
    val runDate: String = "",
    val runBranch: String = "",
    /** 本机已装版本（取不到就是空，表示没装或没权限读）。 */
    val installedVersion: String = "",
) {
    val hasRelease: Boolean get() = tag.isNotEmpty() && error == null

    /** 这个版本被用户忽略过。 */
    val ignored: Boolean get() = tag.isNotEmpty() && tag == app.ignoredTag

    /** 有新版可用：已装版本低于 Release tag。 */
    val hasUpdate: Boolean get() = hasRelease && installedVersion.isNotBlank() &&
        compareVersion(tag, installedVersion) > 0

    /** 已是最新：装的就是这个版本或更高。 */
    val upToDate: Boolean get() = hasRelease && installedVersion.isNotBlank() && !hasUpdate
}

/** 一个 fork 与其上游的对比结果。status: ahead(落后上游) / behind(领先上游) / identical / diverged。 */
data class GithubFork(
    val owner: String,
    val repo: String,
    val parentOwner: String,
    val parentRepo: String,
    val branch: String,
    val parentBranch: String,
    val behindBy: Int = 0,
    val aheadBy: Int = 0,
    val status: String = "",
    val error: String? = null,
    /** 该仓库最近一次 Actions 运行的状态文案（排队/运行中/成功/失败），未跑过为 null。 */
    val packStatus: String? = null,
    val packUrl: String? = null,
) {
    val repoUrl: String get() = "https://github.com/$owner/$repo"
    val parentUrl: String get() = "https://github.com/$parentOwner/$parentRepo"
    val compareUrl: String
        get() = "https://github.com/$parentOwner/$parentRepo/compare/$parentBranch...$owner:$branch"

    /** 正在打包 */
    val packing: Boolean get() = packStatus == "排队中" || packStatus == "运行中"

    /** 落后且没有自己的提交 → 可快进。 */
    val canFastForward: Boolean get() = error == null && behindBy > 0 && aheadBy == 0
}

/**
 * 粗粒度的版本比较：按 . - _ 切开，数字段按数值比，非数字段按字符串比。
 * 够用就好——G-Update 也是这套思路，不追求严格 semver。
 */
fun compareVersion(left: String, right: String): Int {
    // 与 G-Update 的 VersionCompare 同思路：先切段，数字比数值，字母段里
    // rc/alpha/beta/snapshot 视为预发布（比同号正式版小），其余按字典序。
    fun parts(value: String): List<String> = normalizeVersion(value).split('.', '-', '_', '+')
        .filter { it.isNotEmpty() }

    val a = parts(left)
    val b = parts(right)
    for (i in 0 until maxOf(a.size, b.size)) {
        val x = a.getOrNull(i) ?: "0"
        val y = b.getOrNull(i) ?: "0"
        val nx = x.toLongOrNull()
        val ny = y.toLongOrNull()
        val cmp = if (nx != null && ny != null) nx.compareTo(ny) else x.compareTo(y, ignoreCase = true)
        if (cmp != 0) return cmp
    }
    return 0
}

/** 发现页用的仓库摘要（搜索结果 / 我的星标）。 */
data class GithubRepoSummary(
    val owner: String,
    val name: String,
    val description: String = "",
    val stars: Int = 0,
    val language: String = "",
    val updatedAt: String = "",
    val archived: Boolean = false,
) {
    val fullName: String get() = "$owner/$name"
    val repoUrl: String get() = "https://github.com/$owner/$name"

    /**
     * 粗判「这看起来是个能装的 App」：语言是移动端常用语言，且描述里没有
     * library/sdk/plugin/theme 这类明显是库的词。命中不了的仍然显示，只用于筛选。
     */
    val looksLikeApp: Boolean
        get() {
            val text = (description + " " + name).lowercase()
            val libraryWords = listOf("library", "sdk", "plugin", "framework", "theme", "template", "api wrapper")
            if (libraryWords.any(text::contains)) return false
            val appLanguages = setOf("kotlin", "java", "dart", "swift", "c#", "javascript", "typescript", "rust")
            if (language.lowercase() in appLanguages) return true
            return archived.not() && stars >= 50 && text.contains("app")
        }
}

/**
 * 去掉版本号里的「噪声」：build 前缀（`16-2.6.0`、`v16_2.6.0`）
 * 和日期尾巴（`2.6.0-20240101`）。G-Update 的 VersionCompare 也是这两个规则，
 * 否则同一个版本会被判成「有新版本」。
 */
internal fun normalizeVersion(raw: String): String {
    var value = raw.trim().removePrefix("v").removePrefix("V")
    // 日期尾巴：至少 6 位数字
    Regex("[-_](\\d{6,})$").find(value)?.let { value = value.substring(0, it.range.first) }
    // build 前缀：开头的数字 + 分隔符 + 以数字开头的版本
    Regex("^\\d+[-_](?=\\d).*").find(value)?.let { value = value.substringAfter('-', value).substringAfter('_', value) }
    return value
}
