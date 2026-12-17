package com.app.market.domain.model.installer

/**
 * GitHub 文件下载线路：直连或镜像前缀。
 *
 * 镜像的拼法是「前缀 + 原始 HTTPS 地址」，例如
 * `https://gh-proxy.com/https://github.com/o/r/releases/download/v1/a.apk`。
 * 前缀为空表示直连。
 */
data class DownloadMirror(
    val id: String,
    val label: String,
    val prefix: String,
    val builtin: Boolean = true,
) {
    val direct: Boolean get() = prefix.isBlank()
}

enum class MirrorProbeState { UNKNOWN, FAST, SLOW, DEAD }

/** 一次探测的结论。[latencyMs] 是取回首包字节的耗时。 */
data class MirrorProbe(
    val state: MirrorProbeState = MirrorProbeState.UNKNOWN,
    val latencyMs: Long = 0L,
    val detail: String = "",
)