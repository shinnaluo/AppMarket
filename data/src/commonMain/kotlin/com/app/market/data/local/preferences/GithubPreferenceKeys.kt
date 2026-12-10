package com.app.market.data.local.preferences

import com.app.market.data.local.StringPreferenceKey

object GithubPreferenceKeys {
    private const val NS = "github_updates"
    val Tracked = StringPreferenceKey(NS, "tracked")
    /** Fork 跟进用的 GitHub 令牌（PAT，仅本地保存）。 */
    val Token = StringPreferenceKey(NS, "token")
}
