package com.app.market.data.github

import com.app.market.domain.model.github.GithubRowTier
import com.app.market.domain.model.github.GithubTrackedApp
import com.app.market.domain.model.github.GithubUpdate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 列表分段的唯一口径 [GithubUpdate.tier]：四段互斥、覆盖全部行，各项相加等于总数。
 *
 * 这里守的是「统计里凭空消失」这类回归——它已经发生过三次：被忽略的 tag、读不到本机版本、
 * 刚导入还没检测。前两次都是在界面条件里打补丁，第三次才把口径收到一处。
 */
class GithubRowTierTest {

    private fun update(
        tag: String = "v2.1.0",
        installed: String = "",
        installedCode: Long = 0L,
        remoteCode: Long = 0L,
        error: String? = null,
        ignoredTag: String = "",
        pending: Boolean = false,
    ) = GithubUpdate(
        app = GithubTrackedApp(
            owner = "shinnaluo",
            repo = "AppMarket",
            packageName = "com.app.market",
            label = "AppMarket",
            ignoredTag = ignoredTag,
        ),
        tag = tag,
        installedVersion = installed,
        installedVersionCode = installedCode,
        remoteVersionCode = remoteCode,
        error = error,
        pending = pending,
    )

    @Test
    fun newerReleaseIsUpdatable() {
        assertEquals(
            GithubRowTier.UPDATABLE,
            update(installed = "2.0.0", installedCode = 200L, remoteCode = 210L).tier,
        )
    }

    @Test
    fun sameOrNewerInstalledIsUpToDate() {
        assertEquals(
            GithubRowTier.UP_TO_DATE,
            update(installed = "2.1.0", installedCode = 210L, remoteCode = 210L).tier,
        )
        assertEquals(
            GithubRowTier.UP_TO_DATE,
            update(installed = "2.2.0", installedCode = 220L, remoteCode = 210L).tier,
        )
    }

    @Test
    fun ignoredTagIsUpToDateSegment() {
        assertEquals(
            GithubRowTier.UP_TO_DATE,
            update(installed = "2.0.0", installedCode = 200L, remoteCode = 210L, ignoredTag = "v2.1.0").tier,
        )
    }

    @Test
    fun notInstalledIsUpToDateSegment() {
        assertEquals(GithubRowTier.UP_TO_DATE, update(installed = "").tier)
    }

    @Test
    fun freshlyImportedPendingRowIsUpToDateSegment() {
        // 刚导入、还没检测过：tag 为空，hasRelease/upToDate/versionUnknown 全假。
        // 以前它不从属于任何一段——「全部 N」对不上，点「已最新」也翻不到它。
        val item = update(tag = "", pending = true)
        assertEquals(GithubRowTier.UP_TO_DATE, item.tier)
        assertTrue(item.pending)
    }

    @Test
    fun repoWithoutAnyReleaseIsItsOwnSegment() {
        assertEquals(GithubRowTier.NO_RELEASE, update(tag = "").tier)
    }

    @Test
    fun failedCheckIsFailedSegmentEvenWithReleaseFields() {
        assertEquals(GithubRowTier.FAILED, update(error = "请求超时").tier)
        // 出错时就算带着 tag 也不能算进别的段
        assertEquals(
            GithubRowTier.FAILED,
            update(tag = "v2.1.0", installed = "2.0.0", installedCode = 200L, remoteCode = 210L, error = "超时").tier,
        )
    }

    @Test
    fun tiersCoverEveryRowExactlyOnce() {
        val rows = listOf(
            update(installed = "2.0.0", installedCode = 200L, remoteCode = 210L), // 可更新
            update(installed = "2.1.0", installedCode = 210L, remoteCode = 210L), // 已最新
            update(installed = "2.0.0", installedCode = 200L, remoteCode = 210L, ignoredTag = "v2.1.0"), // 已忽略
            update(installed = ""), // 没装（版本未知）
            update(tag = "", pending = true), // 刚导入待检测
            update(tag = ""), // 没发过 Release
            update(error = "请求超时"), // 失败
        )
        val counted = GithubRowTier.entries.sumOf { tier -> rows.count { it.tier == tier } }
        assertEquals(rows.size, counted, "分段计数必须覆盖全部行，否则「全部 N」对不上四项统计")
        // 每段至少有一条（上面就是按四段各准备的数据）
        GithubRowTier.entries.forEach { tier ->
            assertTrue(rows.any { it.tier == tier }, "缺少 $tier 的样本")
        }
    }
}