package com.app.market.domain.model.github

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * 粘贴框的容错边界：只认 GitHub，别把「长得像 github.com 的域名」当仓库。
 *
 * 以前只检查 `github.com` 前面那个字符是不是点：
 * - `https://mygithub.com/o/r` 前面是 `t`，放行 → 跟踪成 o/r；
 * - `https://github.com.cnpmjs.org/o/r` 命中下标 0，剩下 `.cnpmjs.org/o/r`
 *   → owner=cnpmjs.org、repo=o，拼出一个根本不存在的仓库。
 * 镜像加速域名和仿冒域名都是这个形状，粘进来就得到一个查不到、检测永远失败的条目。
 */
class RepoLinkHostTest {

    @Test
    fun ordinaryGithubLinksStillWork() {
        val forms = listOf(
            "https://github.com/shinnaluo/AppMarket",
            "http://github.com/shinnaluo/AppMarket",
            "https://www.github.com/shinnaluo/AppMarket",
            "https://github.com/shinnaluo/AppMarket/",
            "https://github.com/shinnaluo/AppMarket/releases/tag/v1.0.0",
            "https://github.com/shinnaluo/AppMarket?tab=readme-ov-file",
            "https://github.com/shinnaluo/AppMarket.git",
            "github.com/shinnaluo/AppMarket",
            "shinnaluo/AppMarket",
            "git@github.com:shinnaluo/AppMarket.git",
            "ssh://git@github.com/shinnaluo/AppMarket",
            "https://GITHUB.COM/shinnaluo/AppMarket",
            "https://github.com:443/shinnaluo/AppMarket",
        )
        for (raw in forms) {
            val link = RepoLink.parse(raw)
            assertEquals(RepoLinkKind.REPO, link.kind, raw)
            assertEquals("shinnaluo", link.owner, raw)
            assertEquals("AppMarket", link.repo, raw)
        }
    }

    @Test
    fun lookalikeHostsAreRejected() {
        val forms = listOf(
            "https://mygithub.com/shinnaluo/AppMarket",
            "https://notgithub.com/shinnaluo/AppMarket",
            "https://github.com.cnpmjs.org/shinnaluo/AppMarket",
            "https://github.com.evil.test/shinnaluo/AppMarket",
            "https://api.github.com/repos/shinnaluo/AppMarket",
            "https://gist.github.com/shinnaluo/abc123",
            "https://raw.githubusercontent.com/shinnaluo/AppMarket/main/README.md",
            "https://example.com/?next=https://github.com/shinnaluo/AppMarket",
        )
        for (raw in forms) {
            assertEquals(RepoLinkKind.NONE, RepoLink.parse(raw).kind, raw)
        }
    }

    @Test
    fun userAndListLinksKeepWorking() {
        assertEquals(RepoLinkKind.USER, RepoLink.parse("https://github.com/shinnaluo").kind)
        val list = RepoLink.parse("https://github.com/stars/shinnaluo/lists/android")
        assertEquals(RepoLinkKind.LIST, list.kind)
        assertEquals("shinnaluo", list.owner)
        assertEquals("android", list.listId)
    }
}