package com.app.market.domain.model.github

/** 被跟踪的一个 GitHub 仓库（一个仓库一个已安装包）。 */
data class GithubTrackedApp(
    val owner: String,
    val repo: String,
    val packageName: String,
    val label: String,
    val preferPrerelease: Boolean = false,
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
) {
    val hasRelease: Boolean get() = tag.isNotEmpty() && error == null
}
