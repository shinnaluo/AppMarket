package com.app.market.domain.model.preference

/**
 * The tab opened on launch and returned to by Back.
 *
 * 选项和底部 dock 一一对应：商店 / 软件 / 搜索 / 设置。以前只有前三项，而且「更新」实际跳到
 * 「软件」页，和 dock 的文案对不上，用户点进去会怀疑开错了页。token 是持久化口径，
 * [UPDATES] 继续用 "updates" 是为了读懂旧备份和旧安装里的值。
 */
enum class HomePage(val token: String) {
    TODAY("today"),
    UPDATES("updates"),
    SEARCH("search"),
    SETTINGS("settings");

    companion object {
        /** Resolve from a persisted [token]; unknown/null falls back to [TODAY]. */
        fun fromToken(token: String?): HomePage = entries.firstOrNull { it.token == token } ?: TODAY
    }
}