package com.app.market.data.remote.github

import com.app.market.domain.model.github.GithubUpdate
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 一次检测用的 ETag 表：`key -> (etag, 上次解出来的结果)`。
 *
 * 为什么要包一层：这张表会被 [_CHECK_CONCURRENCY] 路并发协程一起读写——每个仓库请求回来
 * 就写自己那一条，补跑那轮又读，进页面时清缓存又要删。普通的 `mutableMapOf` 在多线程下
 * 并发写会互相覆盖桶链，表现是**写进去以后读不回来**：那一行就变成空条目，
 * 于是每轮都吃一次 200（完整 Release 正文），304 省额度的意义全没了；更糟的情况是
 * 扩容时把表写坏，之后 `get` 直接返回 null。
 *
 * 所以所有访问都走 [lock]。锁里只做内存操作，不挂网络，不会成为瓶颈。
 */
internal class GithubEtagStore {

    private val lock = Mutex()
    private val entries = mutableMapOf<String, Pair<String, GithubUpdate>>()

    /** 命中才带 If-None-Match；没有就是 null，走完整请求。 */
    suspend fun get(key: String): Pair<String, GithubUpdate>? = lock.withLock { entries[key] }

    suspend fun put(key: String, etag: String, item: GithubUpdate) {
        if (etag.isBlank()) return
        lock.withLock { entries[key] = etag to item }
    }

    /** 从磁盘装回时一次写一批，避免在锁里循环调用 [put]。 */
    suspend fun putAll(restored: Map<String, Pair<String, GithubUpdate>>) {
        if (restored.isEmpty()) return
        lock.withLock { entries.putAll(restored) }
    }

    /** 跟踪项被删掉时同步清掉，否则下一次进页面缓存又把它带回来。 */
    suspend fun remove(key: String) {
        lock.withLock { entries.remove(key) }
    }

    /** 落盘只关心 etag，结果对象不进首选项。 */
    suspend fun etagSnapshot(): Map<String, String> = lock.withLock {
        entries.mapValues { (_, entry) -> entry.first }
    }

    suspend fun size(): Int = lock.withLock { entries.size }
}