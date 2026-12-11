package com.app.market.data.platform

import okhttp3.Dns
import java.net.InetAddress
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap

/**
 * 带退避重试的 DNS。
 *
 * 息屏 / 切后台的那一两秒里，系统解析器会直接返回
 * `Unable to resolve host "api.github.com": No address associated with hostname`，
 * 一轮并发检测十几路请求会同时打成红色。这里做两件事：
 *
 * 1. 解析失败后退避重试（0 / 300 / 800 / 1600 ms），把 Wi-Fi 转蜂窝这类瞬时抖动盖过去；
 * 2. 成功的解析结果缓存 60 秒，12 路并发不会对同一个域名重复打解析器（也顺带避开系统并发上限）。
 *
 * 失败结果不缓存：宁可下次重新问一遍，也别把一次抖动记成持续不可达。
 */
internal object ResilientDns : Dns {

    private const val TTL_MS = 60_000L
    private val backoffMs = longArrayOf(0L, 300L, 800L, 1600L)

    private class Entry(val at: Long, val addresses: List<InetAddress>)

    private val cache = ConcurrentHashMap<String, Entry>()
    private val locks = ConcurrentHashMap<String, Any>()

    override fun lookup(hostname: String): List<InetAddress> {
        cached(hostname)?.let { return it }
        val lock = locks.getOrPut(hostname) { Any() }
        try {
            synchronized(lock) {
                // 同一个域名的并发解析排队等待，等到的第一个成功结果直接用
                cached(hostname)?.let { return it }
                var lastFailure: UnknownHostException? = null
                for (wait in backoffMs) {
                    if (wait > 0) runCatching { Thread.sleep(wait) }
                    try {
                        val addresses = InetAddress.getAllByName(hostname).toList()
                        if (addresses.isNotEmpty()) {
                            cache[hostname] = Entry(System.currentTimeMillis(), addresses)
                            return addresses
                        }
                    } catch (error: UnknownHostException) {
                        lastFailure = error
                    }
                }
                throw lastFailure ?: UnknownHostException(hostname)
            }
        } finally {
            locks.remove(hostname, lock)
        }
    }

    private fun cached(hostname: String): List<InetAddress>? =
        cache[hostname]?.takeIf { System.currentTimeMillis() - it.at < TTL_MS }?.addresses
}