package com.app.market.domain.repository

import com.app.market.domain.model.installer.DownloadMirror
import com.app.market.domain.model.installer.MirrorProbe

/**
 * 下载线路（GitHub 镜像）的配置与体检。
 *
 * 线路只作用于「从 github.com 下载文件」这条路径；API 请求不走镜像。
 */
interface DownloadMirrorRepository {

    /** 内置线路 + 用户自建，顺序稳定。 */
    suspend fun mirrors(): List<DownloadMirror>

    /** 已启用的线路 id；默认启用全部内置线路。 */
    suspend fun enabledIds(): Set<String>

    suspend fun setEnabled(id: String, enabled: Boolean)

    /** 自动择优：下载前按实测速度排列候选，失败自动换下一条。 */
    suspend fun autoSelectEnabled(): Boolean

    suspend fun setAutoSelectEnabled(enabled: Boolean)

    /** 追加一条自建线路；地址非法或已存在时返回 null。 */
    suspend fun addCustom(prefix: String): DownloadMirror?

    suspend fun removeCustom(id: String)

    /**
     * 探测线路能否真的取到文件：[targetUrl] 为空时只测线路首页可达性。
     * 返回按线路 id 索引的结论。
     */
    suspend fun probe(ids: Collection<String>, targetUrl: String?): Map<String, MirrorProbe>
}