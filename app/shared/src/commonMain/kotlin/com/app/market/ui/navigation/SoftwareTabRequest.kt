package com.app.market.ui.navigation

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 从通知点进来时希望停在「软件」页的哪一级。
 *
 * 检测进度 / 检测结果通知以前只会把 App 拉起来停在默认子页，用户点「Fork 检测完成」
 * 进来看到的却是「应用更新」，还得自己切一次。这里做一条最小通道：
 * 通知的 PendingIntent 带上目标子页，Activity 解析后投递，`SoftwareTab` 消费完就清空。
 *
 * 索引与 [com.app.market.ui.screen.SoftwareTab] 内的 tab 一致：
 * 0 = 应用更新，1 = GitHub 更新，2 = Fork 跟进。
 */
object SoftwareTabRequest {
    /** 通知 Intent 里携带目标子页的 key，Activity 与这里共用一个常量。 */
    const val EXTRA_TAB = "software_tab"

    private val _requested = MutableStateFlow<Int?>(null)
    val requested: StateFlow<Int?> = _requested.asStateFlow()

    const val TAB_APP_UPDATES = 0
    const val TAB_GITHUB_UPDATES = 1
    const val TAB_GITHUB_FORK = 2

    /** 检测会话名 → 该落到哪一级；认不出来就不带目标，保持原来的「只打开首页」行为。 */
    fun forSession(session: String): Int? = when {
        session.contains("fork") -> TAB_GITHUB_FORK
        session.contains("updates") -> TAB_GITHUB_UPDATES
        else -> null
    }

    fun request(tab: Int) {
        if (tab in 0..2) _requested.value = tab
    }

    /** 切过去之后清空，避免下次回到首页又被拉走。 */
    fun consume() {
        _requested.value = null
    }
}