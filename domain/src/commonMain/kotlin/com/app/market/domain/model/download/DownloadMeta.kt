package com.app.market.domain.model.download

import com.app.market.domain.model.market.AppSource

data class DownloadMeta(
    val appId: Long,
    val packageName: String,
    val displayName: String,
    val versionName: String,
    val versionCode: Long,
    val url: String,
    val size: Long,
    val parts: List<DownloadPart> = listOf(DownloadPart("", "base", url, size)),
    val installedBaseApkPath: String = "",
    val icon: String = "",
    val changeLog: String = "",
    val requestHeaders: Map<String, String> = emptyMap(),
    /** 整包摘要（sha256，纯 hex）。只有单包下载才有意义；为空表示只能靠大小校验。 */
    val checksum: String = "",
    val source: AppSource = AppSource.XIAOMI,
)
