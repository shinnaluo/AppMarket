package com.app.market.data.github

import com.app.market.data.remote.github.GithubEtagStore
import com.app.market.domain.model.github.GithubTrackedApp
import com.app.market.domain.model.github.GithubUpdate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * ETag 表的并发读写。
 *
 * 守的是「写进去以后读不回来」这类回归：这张表原来是裸的 `mutableMapOf`，被 12 路协程
 * 同时 put。裸 map 并发 put 会丢条目——丢了只是那个仓库下一轮少吃一次 304，
 * 不报错、不崩溃，所以很难从界面上看出来，只能靠对拍。这里按真实形状打：
 * 12 路协程、各写各的 key，最后一条都不能少。
 */
class GithubEtagStoreTest {

    private val app = GithubTrackedApp(
        owner = "shinnaluo",
        repo = "AppMarket",
        packageName = "com.app.market",
        label = "AppMarket",
    )

    private fun update(tag: String) = GithubUpdate(app = app, tag = tag)

    /** 12 路 × 200 条，全部写进去，size 与快照都要正好 2400；重复 20 轮。 */
    @Test
    fun concurrentPutsDoNotLoseEntries() = runBlocking {
        repeat(20) { round ->
            val store = GithubEtagStore()
            coroutineScope {
                (0 until 12).map { lane ->
                    async(Dispatchers.Default) {
                        repeat(200) { index ->
                            val key = "owner/repo$lane#pkg$index"
                            store.put(key, "W/\"etag-$round-$lane-$index\"", update("v$index"))
                        }
                    }
                }.awaitAll()
            }
            assertEquals(2400, store.size(), "第 $round 轮有 ETag 条目丢失")
            assertEquals(2400, store.etagSnapshot().size, "第 $round 轮快照条目数不对")
        }
    }

    /** 边写边读边删：读到的要么是 null、要么是自己那条，不能串行。 */
    @Test
    fun readsAndRemovesInterleaveWithoutCrossTalk() = runBlocking {
        val store = GithubEtagStore()
        coroutineScope {
            (0 until 12).map { lane ->
                async(Dispatchers.Default) {
                    repeat(200) { index ->
                        val key = "owner/repo$lane#pkg$index"
                        store.put(key, "W/\"$lane-$index\"", update("v$lane.$index"))
                        val hit = store.get(key)
                        assertEquals("W/\"$lane-$index\"", hit?.first, "读回的不是自己写的那条")
                        assertEquals("v$lane.$index", hit?.second?.tag)
                        if (index % 2 == 0) store.remove(key)
                    }
                }
            }.awaitAll()
        }
        assertEquals(12 * 100, store.size())
        assertNull(store.get("owner/repo0#pkg0"))
    }

    /** 空 etag 不写：304 不带 ETag 时不能把上一条好 etag 冲掉。 */
    @Test
    fun blankEtagIsIgnored() = runBlocking {
        val store = GithubEtagStore()
        store.put("k", "W/\"good\"", update("v1"))
        store.put("k", "", update("v2"))
        assertEquals("W/\"good\"", store.get("k")?.first)
        assertEquals(1, store.size())
    }
}