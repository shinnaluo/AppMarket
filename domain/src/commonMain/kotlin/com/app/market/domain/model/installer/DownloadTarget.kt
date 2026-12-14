package com.app.market.domain.model.installer

/**
 * 下载由谁来扛：
 * - [BUILT_IN] 应用内下载队列（断点续传、增量、装完直接调安装器）
 * - [SYSTEM] 交给系统下载管理器（后台下载、断网自动续、通知栏进度）
 * - [BROWSER] 直接用浏览器打开直链，剩下的交给浏览器/其他下载器
 *
 * GitHub 这类境外直链在内置通道不稳定的机器上，切到系统下载管理器或浏览器通常更稳。
 */
enum class DownloadTarget(val key: String) {
    BUILT_IN("builtin"),
    SYSTEM("system"),
    BROWSER("browser"),
    ;

    companion object {
        fun fromKey(key: String?): DownloadTarget =
            entries.firstOrNull { it.key == key } ?: BUILT_IN
    }
}