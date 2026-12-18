package com.app.market.data.github

import com.app.market.domain.model.github.GithubTrackedApp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 「同一个仓库 / 同一条跟踪项」的判定口径。
 *
 * GitHub 的 owner/repo 不区分大小写，但拿到的写法不统一：手打「添加仓库」是用户敲的大小写，
 * 从星标导入是 API 回的 full_name。以前 add() 直接比 "owner/repo#pkg" 这个字符串，大小写不同
 * 就各存一条，更新页里同一个应用出现两行、一轮检测把同一个仓库请求两遍。
 */
class TrackedIdentityTest {

    private val market = GithubTrackedApp(
        owner = "shinnaluo",
        repo = "AppMarket",
        packageName = "com.app.market",
        label = "AppMarket",
    )

    @Test
    fun keyStillKeepsOriginalCasing() {
        // key 是偏好设置里的身份串，历史数据都按这个格式存着，不能为了去重把它改小写
        assertEquals("shinnaluo/AppMarket#com.app.market", market.key)
        assertEquals("https://github.com/shinnaluo/AppMarket", market.repoUrl)
    }

    @Test
    fun sameRepoSharesTheRepoAcrossCasingsAndSpaces() {
        assertTrue(market.sameRepo("shinnaluo", "AppMarket"))
        assertTrue(market.sameRepo("Shinnaluo", "AppMarket"))
        assertTrue(market.sameRepo("SHINNALUO", "appmarket"))
        // 输入框里带空格是常事（复制粘贴、末尾回车）
        assertTrue(market.sameRepo(" shinnaluo ", "AppMarket "))
        assertFalse(market.sameRepo("shinnaluo", "AppMarket2"))
        assertFalse(market.sameRepo("someoneelse", "AppMarket"))
        assertFalse(market.sameRepo("", "AppMarket"))
    }

    @Test
    fun sameTargetNeedsTheSamePackage() {
        assertTrue(market.sameTarget("Shinnaluo", "AppMarket", "com.app.market"))
        assertTrue(market.sameTarget("shinnaluo", "AppMarket", " com.app.market "))
        // 包名大小写确实是两个包，不能被忽略
        assertFalse(market.sameTarget("shinnaluo", "AppMarket", "com.app.Market"))
    }

    @Test
    fun oneRepoCanStillBeTrackedUnderAnotherPackage() {
        // 一个仓库发主程序 + LSPosed 模块（两个包）时，第二条必须还能加进来
        val module = GithubTrackedApp(
            owner = "shinnaluo",
            repo = "AppMarket",
            packageName = "com.app.market.lsp",
            label = "AppMarket 模块",
        )
        assertFalse(market.sameTarget("shinnaluo", "AppMarket", "com.app.market.lsp"))
        assertFalse(module.sameTarget("shinnaluo", "AppMarket", "com.app.market"))
        // 但「这个仓库跟不跟」的问法下是同一个仓库：导入页据此判「已跟踪」
        assertTrue(market.sameRepo("Shinnaluo", "AppMarket"))
        assertTrue(module.sameRepo("Shinnaluo", "AppMarket"))
    }

    @Test
    fun addRejectsOnlyTheExactSameTarget() {
        // add() 的行为就是：同一仓库同一包名（忽略大小写）→ 拒；其余组合 → 放行
        val existing = listOf(market)
        assertTrue(existing.any { it.sameTarget("Shinnaluo", "AppMarket", "com.app.market") })
        assertFalse(existing.any { it.sameTarget("Shinnaluo", "AppMarket", "com.app.market.lsp") })
        assertFalse(existing.any { it.sameTarget("shinnaluo", "AppMarket2", "com.app.market") })
    }
}