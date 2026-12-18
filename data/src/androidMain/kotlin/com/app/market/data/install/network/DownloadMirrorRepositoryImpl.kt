package com.app.market.data.install.network

import com.app.market.data.local.BooleanPreferenceKey
import com.app.market.data.local.PreferenceChanges
import com.app.market.data.local.PreferencesDataSource
import com.app.market.data.local.StringPreferenceKey
import com.app.market.data.platform.debugLog
import com.app.market.domain.model.installer.DownloadMirror
import com.app.market.domain.model.installer.MirrorProbe
import com.app.market.domain.model.installer.MirrorProbeState
import com.app.market.domain.repository.DownloadMirrorRepository
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.header
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * GitHub 文件下载线路（镜像）清单、开关与体检。
 *
 * 内置清单是实机测过的：能对 Release 附件返回 206 且首包字节是 APK/zip 头的域名。
 * 镜像最常见的失效姿势不是连不上，而是返回自家首页的 HTML（HTTP 200），
 * 所以探测必须校验内容，不能只看状态码。
 */
internal class DownloadMirrorRepositoryImpl(
    private val preferences: PreferencesDataSource,
) : DownloadMirrorRepository {

    private val probeClient = HttpClient(CIO) {
        expectSuccess = false
        install(HttpTimeout) {
            requestTimeoutMillis = PROBE_TIMEOUT_MS
            connectTimeoutMillis = PROBE_TIMEOUT_MS
            socketTimeoutMillis = PROBE_TIMEOUT_MS
        }
    }

    private val probeSlots = Semaphore(4)

    override suspend fun mirrors(): List<DownloadMirror> = BUILTIN + customMirrors()

    override suspend fun enabledIds(): Set<String> {
        val all = mirrors()
        val stored = preferences.read(MirrorPreferenceKeys.Enabled)
        if (stored.isNullOrBlank()) {
            // 首次使用：内置里默认开启的那几条 + 全部自建线路
            return all.filter { (it.builtin && it.defaultEnabled) || !it.builtin }.map { it.id }.toSet()
        }
        val known = all.map { it.id }.toSet()
        return stored.split(',').filter { it.isNotBlank() && it in known }.toSet()
    }

    override suspend fun setEnabled(id: String, enabled: Boolean) {
        val current = enabledIds().toMutableSet()
        if (enabled) current += id else current -= id
        preferences.put(MirrorPreferenceKeys.Enabled, current.joinToString(","))
    }

    override suspend fun autoSelectEnabled(): Boolean = preferences.read(MirrorPreferenceKeys.AutoSelect)

    override suspend fun setAutoSelectEnabled(enabled: Boolean) {
        preferences.put(MirrorPreferenceKeys.AutoSelect, enabled)
    }

    override suspend fun addCustom(prefix: String): DownloadMirror? {
        val normalized = normalizePrefix(prefix) ?: return null
        if (mirrors().any { it.prefix.equals(normalized, ignoreCase = true) }) return null
        val current = customMirrors()
        val merged = current + DownloadMirror(
            id = "custom:" + normalized,
            label = normalized.removePrefix("https://").trimEnd('/'),
            prefix = normalized,
            builtin = false,
        )
        preferences.put(MirrorPreferenceKeys.Custom, encodeCustom(merged))
        val enabled = enabledIds().toMutableSet()
        enabled += "custom:$normalized"
        preferences.put(MirrorPreferenceKeys.Enabled, enabled.joinToString(","))
        return merged.last()
    }

    override suspend fun removeCustom(id: String) {
        val remaining = customMirrors().filterNot { it.id == id }
        preferences.put(MirrorPreferenceKeys.Custom, encodeCustom(remaining))
        val enabled = enabledIds().toMutableSet().also { it -= id }
        preferences.put(MirrorPreferenceKeys.Enabled, enabled.joinToString(","))
    }

    override suspend fun probe(
        ids: Collection<String>,
        targetUrl: String?,
    ): Map<String, MirrorProbe> = coroutineScope {
        // 直连也参与体检，否则「自动择优」永远只能在国内镜像之间排
        val targets = mirrors().filter { it.id in ids } + if (DownloadRoutePlanner.DIRECT_ID in ids) {
            listOf(DownloadMirror(DownloadRoutePlanner.DIRECT_ID, "直连", ""))
        } else {
            emptyList()
        }
        targets.map { mirror ->
            async(Dispatchers.IO) {
                mirror.id to probeSlots.withPermit { probeOne(mirror, targetUrl) }
            }
        }.awaitAll().toMap()
    }

    private suspend fun probeOne(mirror: DownloadMirror, targetUrl: String?): MirrorProbe {
        // 没有真实文件可测时，退化为「线路首页可达」——结论只标「仅连通」。
        // 以前这里写的是 `if (targetUrl.isNullOrBlank() || mirror.direct) targetUrl`：
        // 设置页「检测全部」传的就是 null，于是 url 直接取到 null、下面只要 isNullOrBlank 就
        // 返回默认的 UNKNOWN，一个请求都不发，界面上每条线路永远停在「未检测」，
        // 而汇总又按「state != DEAD」算可用，于是一次都没测也能报「N 条中 N 条可用」。
        val connectivityOnly = targetUrl.isNullOrBlank()
        val url = when {
            !connectivityOnly && mirror.direct -> targetUrl
            !connectivityOnly -> mirror.prefix + targetUrl
            mirror.direct -> DIRECT_PROBE_URL
            else -> mirror.prefix
        }
        if (url.isNullOrBlank()) return MirrorProbe()
        val started = System.currentTimeMillis()
        return try {
            probeClient.prepareGet(url) {
                header(HttpHeaders.Range, if (targetUrl.isNullOrBlank()) "bytes=0-0" else "bytes=0-1023")
                header(HttpHeaders.AcceptEncoding, "identity")
                header(HttpHeaders.UserAgent, USER_AGENT)
            }.execute { response ->
                val elapsed = System.currentTimeMillis() - started
                when {
                    response.status == HttpStatusCode.Forbidden ||
                        response.status == HttpStatusCode.NotFound ||
                        response.status == HttpStatusCode.TooManyRequests ||
                        response.status.value >= 500 ->
                        MirrorProbe(MirrorProbeState.DEAD, elapsed, "HTTP ${response.status.value}")

                    !response.status.isSuccess() ->
                        MirrorProbe(MirrorProbeState.DEAD, elapsed, "HTTP ${response.status.value}")

                    else -> {
                        val head = ByteArray(HEAD_PROBE_BYTES)
                        var read = 0
                        val channel = response.bodyAsChannel()
                        while (read < head.size) {
                            val n = channel.readAvailable(head, read, head.size - read)
                            if (n <= 0) break
                            read += n
                        }
                        when {
                            read <= 0 -> MirrorProbe(MirrorProbeState.DEAD, elapsed, "没有返回数据")
                            // 镜像挂掉时最典型的回答：200 + 自家首页 HTML。
                            // 但只测连通性时请求的就是首页，返回 HTML 才是正常结果，不能当死线路。
                            !connectivityOnly && head[0] == '<'.code.toByte() ->
                                MirrorProbe(MirrorProbeState.DEAD, elapsed, "返回的是网页")

                            else -> MirrorProbe(
                                state = when {
                                    elapsed <= FAST_MS -> MirrorProbeState.FAST
                                    elapsed <= SLOW_MS -> MirrorProbeState.SLOW
                                    else -> MirrorProbeState.DEAD
                                },
                                latencyMs = elapsed,
                                detail = if (connectivityOnly) {
                                    "homepage $read B / ${elapsed}ms"
                                } else {
                                    "$read B / ${elapsed}ms"
                                },
                            )
                        }
                    }
                }
            }
        } catch (error: Throwable) {
            val message = error.message.orEmpty()
            debugLog("Mirror") { "probe ${mirror.id} failed: $message" }
            MirrorProbe(MirrorProbeState.DEAD, System.currentTimeMillis() - started, message.take(60))
        }
    }

    private suspend fun customMirrors(): List<DownloadMirror> =
        preferences.read(MirrorPreferenceKeys.Custom).orEmpty()
            .lineSequence()
            .mapNotNull { line ->
                // 落盘格式是「prefix<US>label」（见 encodeCustom），以前这里把 parts[0] 当 id、parts[1] 当
                // prefix：自建线路重启后 prefix 退化成不含协议的域名，DownloadRoutePlanner 拼出来是
                // `mirror.example.com/ghhttps://…` 这种取不到的地址；同时 id 变成 URL，与 addCustom 写进
                // 开关的 `custom:<prefix>` 对不上，enabledIds() 会把它当未知条目过滤掉，线路等于被自动关闭。
                // id 由 prefix 派生即可，读回来与写入侧天然一致。
                val parts = line.split('\u0001')
                if (parts.size < 2) return@mapNotNull null
                val prefix = normalizePrefix(parts[0]) ?: return@mapNotNull null
                val label = parts[1].ifBlank { prefix.removePrefix("https://").trimEnd('/') }
                DownloadMirror(id = "custom:$prefix", label = label, prefix = prefix, builtin = false)
            }
            .toList()

    private fun encodeCustom(list: List<DownloadMirror>): String =
        list.joinToString("\n") { it.prefix + "\u0001" + it.label }

    private fun normalizePrefix(raw: String): String? = with(raw.trim()) {
        if (isEmpty()) return null
        val withScheme = if (startsWith("http://", true) || startsWith("https://", true)) this else "https://$this"
        // 只接受 HTTPS：下载链路会在重定向后校验协议，这里先挡掉明文线路
        if (!withScheme.startsWith("https://", true)) return null
        if (!withScheme.endsWith("/")) "$withScheme/" else withScheme
    }

    private companion object {
        const val PROBE_TIMEOUT_MS = 8_000L
        const val FAST_MS = 1_500L
        const val SLOW_MS = 6_000L
        const val HEAD_PROBE_BYTES = 1_024
        const val USER_AGENT = "AppMarket/1.0 (+https://github.com/shinnaluo/AppMarket)"

        /** 只测连通性时直连打哪儿：镜像首页各自不同，直连统一打 GitHub 首页。 */
        const val DIRECT_PROBE_URL = "https://github.com/"

        /**
         * 内置线路，按 2026-12 实测首包耗时排序；前 4 条默认启用。
         * 只收录「Release 附件返回 206 且首包是 PK 头」的镜像，返回 HTML 的一律不进来。
         */
        val BUILTIN = listOf(
            DownloadMirror("gh-proxy.com", "gh-proxy.com", "https://gh-proxy.com/"),
            DownloadMirror("gh.ddlc.top", "gh.ddlc.top", "https://gh.ddlc.top/"),
            DownloadMirror("ghproxy.cxkpro.top", "ghproxy.cxkpro.top", "https://ghproxy.cxkpro.top/"),
            DownloadMirror("gh.monlor.com", "gh.monlor.com", "https://gh.monlor.com/"),
            DownloadMirror("gh.h233.eu.org", "gh.h233.eu.org", "https://gh.h233.eu.org/"),
            DownloadMirror("ghproxy.vip", "ghproxy.vip", "https://ghproxy.vip/"),
            DownloadMirror("cdn.crashmc.com", "cdn.crashmc.com", "https://cdn.crashmc.com/"),
            DownloadMirror("ghfile.geekertao.top", "ghfile.geekertao.top", "https://ghfile.geekertao.top/"),
            DownloadMirror("ghproxy.net", "ghproxy.net", "https://ghproxy.net/"),
        )

        /** 直连也作为一种「线路」参与排序。 */
        const val DIRECT_ID = "direct"
    }
}

/** 默认开启哪几条内置线路：放在这里而不是数据类里，免得影响「线路」本身的语义。 */
private val DownloadMirror.defaultEnabled: Boolean
    get() = id in setOf("gh-proxy.com", "gh.ddlc.top", "ghproxy.cxkpro.top", "gh.monlor.com")

internal object MirrorPreferenceKeys {
    private const val Namespace = "installer_prefs"
    val Enabled = StringPreferenceKey(Namespace, "mirror_enabled")
    val AutoSelect = BooleanPreferenceKey(Namespace, "mirror_auto_select", default = true)
    val Custom = StringPreferenceKey(Namespace, "mirror_custom")
}