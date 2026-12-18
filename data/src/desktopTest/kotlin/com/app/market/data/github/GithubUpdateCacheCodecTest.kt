package com.app.market.data.github

import com.app.market.data.remote.github.GithubUpdateCacheCodec
import com.app.market.domain.model.github.GithubAsset
import com.app.market.domain.model.github.GithubTrackedApp
import com.app.market.domain.model.github.GithubUpdate
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 「上次检测结果」缓存编解码的往返。
 *
 * 这里守的是编码/解码必须对称——以前 assets 只写 name/url/size/id、解码也不读 digest，
 * 重启后从缓存行点下载拿到的 checksum 是空串，SHA-256 校验静默失效。
 */
class GithubUpdateCacheCodecTest {

    private val json = Json { ignoreUnknownKeys = true }
    private val sha256 = "0123456789abcdef".repeat(4)

    private val app = GithubTrackedApp(
        owner = "shinnaluo",
        repo = "AppMarket",
        packageName = "com.app.market",
        label = "AppMarket",
        preferPrerelease = true,
        ignoredTag = "v1.2.0",
        checkActions = true,
    )

    @Test
    fun roundTripKeepsEveryField() {
        val item = GithubUpdate(
            app = app,
            tag = "v2.10.93",
            releaseUrl = "https://github.com/shinnaluo/AppMarket/releases/tag/v2.10.93",
            publishedAt = "2026-12-18T01:02:03Z",
            notes = "修了几处",
            prerelease = false,
            assets = listOf(
                GithubAsset(
                    name = "AppMarket-v2.10.93.apk",
                    url = "https://github.com/shinnaluo/AppMarket/releases/download/v2.10.93/AppMarket.apk",
                    size = 4_098_350L,
                    id = 42L,
                    digest = sha256,
                ),
                // 没有 digest 的老仓库：解码后仍是空，不能被填成别的东西
                GithubAsset(name = "app-release.zip", url = "https://example.com/a.zip", size = 1L, id = 0L),
            ),
            runId = 50269028929L,
            runUrl = "https://github.com/shinnaluo/AppMarket/actions/runs/50269028929",
            runDate = "2026-12-18T09:44:00Z",
            runBranch = "audit-2193",
            installedVersion = "2.10.92",
            installedVersionCode = 349L,
            remotePackage = "com.app.market",
            remoteVersionCode = 350L,
        )

        val back = GithubUpdateCacheCodec.decode(json, GithubUpdateCacheCodec.encode(listOf(item)))

        assertEquals(1, back.size)
        assertEquals(item, back.single())
        // 单独再钉一次，免得哪天 equals 里把 digest 漏掉
        assertEquals(sha256, back.single().assets.first().digest)
        assertEquals("", back.single().assets[1].digest)
    }

    @Test
    fun digestSurvivesSoTheDownloaderStillHasAChecksum() {
        val item = GithubUpdate(
            app = app,
            tag = "v1",
            assets = listOf(GithubAsset(name = "a.apk", url = "https://e/a.apk", size = 1L, id = 7L, digest = sha256)),
        )
        val back = GithubUpdateCacheCodec.decode(json, GithubUpdateCacheCodec.encode(listOf(item))).single()
        // 下载链路把这个值当 checksum：为空就等于不校验
        assertTrue(back.assets.single().digest.isNotEmpty())
        assertEquals(sha256, back.assets.single().digest)
    }

    @Test
    fun bogusDigestsAreDroppedInsteadOfTrusted() {
        val raw = """
            [{"app":{"owner":"a","repo":"b","packageName":"p","label":"b"},
              "tag":"v1",
              "assets":[
                {"name":"x.apk","url":"https://e/x.apk","size":1,"id":1,"digest":"md5:abc"},
                {"name":"y.apk","url":"https://e/y.apk","size":1,"id":2,"digest":"${"Z".repeat(64)}"},
                {"name":"z.apk","url":"https://e/z.apk","size":1,"id":3,"digest":"${sha256.uppercase()}"}
              ]}]
        """.trimIndent()
        val assets = GithubUpdateCacheCodec.decode(json, raw).single().assets
        assertEquals("", assets[0].digest, "非 sha256 前缀不能当校验和")
        assertEquals("", assets[1].digest, "长度够但不是 hex 也不能当校验和")
        assertEquals(sha256, assets[2].digest, "大写 hex 归一成小写后仍然有效")
    }

    @Test
    fun brokenEntriesAreSkippedNotCrashed() {
        val raw = """
            [{"app":{},"tag":"v1"},
             {"tag":"v2"},
             {"app":{"owner":"a","repo":"b","packageName":"p"},
              "tag":"v3","assets":[{"name":"","url":""},{"name":"ok.apk","url":"https://e/ok.apk"}]}]
        """.trimIndent()
        val back = GithubUpdateCacheCodec.decode(json, raw)
        assertEquals(1, back.size, "缺 owner/repo 的条目要丢掉")
        assertEquals("v3", back.single().tag)
        assertEquals(1, back.single().assets.size, "缺 name/url 的资产要丢掉")
    }
}