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
) {
    val hasRelease: Boolean get() = tag.isNotEmpty() && error == null

    /** 这个版本被用户忽略过。 */
    val ignored: Boolean get() = tag.isNotEmpty() && tag == app.ignoredTag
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
) {
    val repoUrl: String get() = "https://github.com/$owner/$repo"
    val parentUrl: String get() = "https://github.com/$parentOwner/$parentRepo"
    val compareUrl: String
        get() = "https://github.com/$parentOwner/$parentRepo/compare/$parentBranch...$owner:$branch"

    /** 落后且没有自己的提交 → 可快进。 */
    val canFastForward: Boolean get() = error == null && behindBy > 0 && aheadBy == 0
}
