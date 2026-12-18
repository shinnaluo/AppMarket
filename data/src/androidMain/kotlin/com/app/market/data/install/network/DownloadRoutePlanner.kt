package com.app.market.data.install.network

import com.app.market.data.platform.debugLog
import com.app.market.domain.model.installer.MirrorProbe
import com.app.market.domain.model.installer.MirrorProbeState
import com.app.market.domain.repository.DownloadMirrorRepository
import java.util.concurrent.ConcurrentHashMap

/** 一条可尝试的下载地址。 */
internal data class DownloadRoute(
    val id: String,
    val label: String,
    val url: String,
    val direct: Boolean,
)

/**
 * 把「一个 GitHub 文件地址」展开成「一串可依次尝试的线路」。
 *
 * 顺序策略：
 * - 关掉自动择优：直连优先，镜像按清单顺序跟在后面（直连通就一条都不用试）
 * - 打开自动择优：对启用的线路 + 直连各做一次 8KB Range 探测，按首包耗时排序，失败的自然沉底
 *
 * 结果缓存 10 分钟：连下几个包时不必每条都重测；失败会即时抬高该线路的排序权重。
 */
internal class DownloadRoutePlanner(
    private val mirrors: DownloadMirrorRepository,
) {
    private val cached = ConcurrentHashMap<String, CachedPlan>()
    private val failures = ConcurrentHashMap<String, Int>()

    suspend fun plan(url: String): List<DownloadRoute> {
        // 镜像只能拼 github.com 的地址；其余（例如 302 之后的 objects.githubusercontent.com）直连
        if (!url.startsWith("https://github.com/", ignoreCase = true)) {
            return listOf(DownloadRoute(DIRECT_ID, "直连", url, direct = true))
        }
        val enabled = mirrors.enabledIds()
        if (enabled.isEmpty()) return listOf(DownloadRoute(DIRECT_ID, "直连", url, direct = true))
        val auto = mirrors.autoSelectEnabled()

        // 缓存键必须带上「开关状态」：线路清单、启用集合、自动择优都是设置页随手能改的，
        // 只按 URL 缓存的话，用户关掉一条坏线路后，接下来 10 分钟内的下载仍会拿着旧清单
        // 先试那条线路（失败才换线），新加的自建线路也要等缓存过期才参与——看起来像设置没生效。
        val cacheKey = url.substringAfter("github.com/", url) +
            "|auto=" + auto +
            "|on=" + enabled.sorted().joinToString(",")
        cached[cacheKey]?.takeIf { System.currentTimeMillis() - it.at < CACHE_TTL_MS }?.let { return it.routes }

        val byId = mirrors.mirrors().associateBy { it.id }
        val order = if (!auto) {
            listOf(DIRECT_ID) + enabled.toList()
        } else {
            val probes = runCatching { mirrors.probe(enabled + DIRECT_ID, url) }
                .getOrDefault(emptyMap<String, MirrorProbe>())
            (enabled + DIRECT_ID).sortedWith(
                compareBy(
                    { rankOf(probes[it]) + failurePenalty(it) },
                    { probes[it]?.latencyMs ?: Long.MAX_VALUE },
                ),
            )
        }
        val routes = order.mapNotNull { id ->
            if (id == DIRECT_ID) return@mapNotNull DownloadRoute(DIRECT_ID, "直连", url, direct = true)
            val mirror = byId[id] ?: return@mapNotNull null
            if (mirror.direct) return@mapNotNull null
            DownloadRoute(mirror.id, mirror.label, mirror.prefix + url, direct = false)
        }
        val safe = if (routes.any { it.direct }) routes else routes + DownloadRoute(DIRECT_ID, "直连", url, true)
        debugLog("Mirror") { "plan ${routes.size} routes for ${cacheKey.take(40)}: ${safe.joinToString { it.id }}" }
        // 键里带了开关状态，用户来回改设置会留下多个键；超过上限整体清一次，别让它无线增长
        if (cached.size > CACHE_MAX_ENTRIES) cached.clear()
        cached[cacheKey] = CachedPlan(System.currentTimeMillis(), safe)
        return safe
    }

    fun reportFailure(id: String) {
        failures.merge(id, 1, Int::plus)
        // 本线路的排序结论已经不可信，让下一次重新探测
        cached.clear()
    }

    fun reportSuccess(id: String) {
        if (failures.remove(id) != null) cached.clear()
    }

    private fun rankOf(probe: MirrorProbe?): Int = when (probe?.state) {
        MirrorProbeState.FAST -> 0
        MirrorProbeState.SLOW -> 1
        MirrorProbeState.UNKNOWN -> 2
        MirrorProbeState.DEAD -> 3
        null -> 2
    }

    private fun failurePenalty(id: String): Int = (failures[id] ?: 0).coerceAtMost(3) * 4

    private data class CachedPlan(val at: Long, val routes: List<DownloadRoute>)

    companion object {
        const val DIRECT_ID = "direct"
        private const val CACHE_TTL_MS = 10 * 60 * 1000L
        private const val CACHE_MAX_ENTRIES = 32
    }
}