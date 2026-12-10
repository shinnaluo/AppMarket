package com.app.market.data.local.preferences

import com.app.market.data.local.StringPreferenceKey

object GithubPreferenceKeys {
    private const val NS = "github_updates"
    val Tracked = StringPreferenceKey(NS, "tracked")
    /** 后台定时检查间隔（小时），0 表示关闭。 */
    val CheckIntervalHours = StringPreferenceKey(NS, "check_interval_hours")

    /** 上一次检查完成的时间戳（毫秒）。 */
    val LastCheck = StringPreferenceKey(NS, "last_check")

    /** Fork 跟进用的 GitHub 令牌（PAT，仅本地保存）。 */
    val Token = StringPreferenceKey(NS, "token")
}
