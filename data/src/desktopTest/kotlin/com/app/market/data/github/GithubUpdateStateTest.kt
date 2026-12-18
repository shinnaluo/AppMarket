package com.app.market.data.github

import com.app.market.domain.model.github.GithubTrackedApp
import com.app.market.domain.model.github.GithubUpdate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 版本追踪的四种状态必须互斥且不丢项：
 * 可更新 / 已最新 / 版本未知（没装或没权限读）/ 无 Release。
 *
 * 以前「有 Release 但读不到本机版本」既不算可更新也不算已最新，四项统计里整项消失，
 * 点「已最新」也筛不到它，只能切「全部」翻。这里锁住 [GithubUpdate.versionUnknown] 的口径。
 */
class GithubUpdateStateTest {

    private fun update(
        tag: String = "v2.1.0",
        installed: String = "",
        installedCode: Long = 0L,
        remoteCode: Long = 0L,
        error: String? = null,
        ignoredTag: String = "",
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
    )

    @Test
    fun trackedButNotInstalledIsVersionUnknown() {
        val item = update(installed = "")
        assertTrue(item.versionUnknown, "没装但有 Release，应判为版本未知")
        assertFalse(item.hasUpdate, "不知道本机版本时不能提示更新")
        assertFalse(item.upToDate, "没装不能算已最新")
    }

    @Test
    fun installedSameVersionIsUpToDate() {
        val item = update(installed = "2.1.0", installedCode = 210L, remoteCode = 210L)
        assertTrue(item.upToDate)
        assertFalse(item.hasUpdate)
        assertFalse(item.versionUnknown)
    }

    @Test
    fun installedOlderVersionHasUpdate() {
        val item = update(installed = "2.0.0", installedCode = 200L, remoteCode = 210L)
        assertTrue(item.hasUpdate)
        assertFalse(item.upToDate)
        assertFalse(item.versionUnknown)
    }

    @Test
    fun ignoredTagIsNeitherUpdateNorUpToDate() {
        // 被忽略的 tag：不再提示更新，也因为版本确实更新而不满足 upToDate。
        // 界面靠 `upToDate || ignored || versionUnknown` 把它并进「已最新」那一段。
        val item = update(
            installed = "2.0.0",
            installedCode = 200L,
            remoteCode = 210L,
            ignoredTag = "v2.1.0",
        )
        assertTrue(item.ignored)
        assertFalse(item.hasUpdate)
        assertFalse(item.upToDate)
        assertFalse(item.versionUnknown)
    }

    @Test
    fun failedCheckHasNoState() {
        val item = update(error = "请求超时", installed = "")
        assertFalse(item.hasRelease)
        assertFalse(item.hasUpdate)
        assertFalse(item.upToDate)
        assertFalse(item.versionUnknown)
    }

    @Test
    fun statesAreMutuallyExclusive() {
        val cases = listOf(
            update(),
            update(installed = "2.1.0", installedCode = 210L, remoteCode = 210L),
            update(installed = "2.0.0", installedCode = 200L, remoteCode = 210L),
            update(installed = "2.0.0", installedCode = 200L, remoteCode = 210L, ignoredTag = "v2.1.0"),
            update(installed = "2.2.0", installedCode = 220L, remoteCode = 210L),
            update(error = "超时"),
        )
        for (item in cases) {
            val active = listOf(item.hasUpdate, item.upToDate, item.versionUnknown).count { it }
            assertTrue(active <= 1, "多个状态同时成立：tag=${item.tag} installed=${item.installedVersion} " +
                "error=${item.error} ignored=${item.ignored}")
        }
        // 出了错、或被用户忽略的项本来就不落在上述三态里（界面用 `|| ignored` 兜），
        // 其余情况必须恰好落在一态上，否则又会出现「统计里凭空消失」。
        val clean = cases.filter { it.error == null && !it.ignored }
        for (item in clean) {
            val active = listOf(item.hasUpdate, item.upToDate, item.versionUnknown).count { it }
            assertEquals(1, active, "没有任何状态：tag=${item.tag} installed=${item.installedVersion}")
        }
    }
}