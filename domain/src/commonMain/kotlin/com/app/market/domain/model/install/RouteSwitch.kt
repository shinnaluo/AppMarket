package com.app.market.domain.model.install

/**
 * 一条下载线路失败、正在换下一条。
 *
 * 只用于界面提示：换线是自动的，但用户需要知道「不是卡住了，是在换路」，
 * 否则进度条停在原地几秒就会被当成卡死。
 */
data class RouteSwitch(
    val artifactName: String,
    /** 即将尝试的是第几条（从 1 开始） */
    val index: Int,
    val total: Int,
    val label: String,
)
