package com.app.market.data.local.preferences

import com.app.market.data.local.StringPreferenceKey

object GithubPreferenceKeys {
    private const val NS = "github_updates"
    val Tracked = StringPreferenceKey(NS, "tracked")
}
