package com.app.market.domain.model.github

/**
 * Release 资产的下载加速：国内直连 github.com 经常卡住，走一层公共代理前缀即可。
 * 与 G-Update 的 Mirrors 同一套前缀，空串表示直连。
 */
object GithubMirror {
    val proxies: List<Pair<String, String>> = listOf(
        "" to "直连",
        "https://gh-proxy.com/" to "gh-proxy",
        "https://ghfast.top/" to "ghfast",
    )

    /** 只有 GitHub 的下载地址能套镜像，其它域名原样返回。 */
    fun supported(url: String): Boolean =
        url.startsWith("https://github.com/") ||
            url.startsWith("https://raw.githubusercontent.com/") ||
            url.startsWith("https://objects.githubusercontent.com/")

    fun route(url: String, prefix: String): String =
        if (prefix.isBlank() || !supported(url)) url else prefix + url
}
