package com.app.market.domain.model.github

/** 粘贴进来的东西到底是仓库、用户主页还是星标列表。 */
enum class RepoLinkKind { NONE, REPO, USER, LIST }

/**
 * 把用户随手粘贴的文本收敛成三类目标，逻辑照 G-Update 的 RepoLink。
 *
 * 真实输入从来不干净：Release 页、仓库里的某个文件、ssh clone 命令、带 `?tab=readme-ov-file`
 * 的链接、聊天软件补的句号。这些多半指向同一个仓库，所以规则是「尽量认，认不出才拒绝」。
 * 同时它也是导入页「自动修正所选导入方式」的依据：粘的是星标列表，就切到列表模式。
 */
data class RepoLink(
    val kind: RepoLinkKind,
    val owner: String = "",
    val repo: String = "",
    /** LIST 时是列表 slug；其它为空。 */
    val listId: String = "",
) {
    val fullName: String get() = if (owner.isBlank() || repo.isBlank()) owner else "$owner/$repo"

    companion object {
        private val RESERVED = setOf(
            "www", "features", "topics", "marketplace", "explore", "login", "join", "pricing",
            "settings", "notifications", "sponsors", "about", "site", "security", "enterprise",
            "collections", "trending", "new", "organizations", "account", "apps", "codespaces",
            "readme", "events", "dashboard", "search", "starred",
        )

        fun parse(raw: String?): RepoLink {
            var text = clean(raw)
            if (text.isEmpty()) return RepoLink(RepoLinkKind.NONE)

            // git@github.com:owner/repo.git 和 ssh://git@github.com/owner/repo 说的是同一件事
            val at = text.indexOf("git@github.com", ignoreCase = true)
            if (at >= 0) {
                text = text.substring(at + "git@github.com".length)
                if (text.startsWith(":")) text = "/" + text.substring(1)
            }
            var lower = text.lowercase()
            // 带协议头的输入先严格校验主机名。
            // 以前只靠 `indexOf("github.com")` + 「前一个字符是不是点」来判断：
            //   https://mygithub.com/o/r         -> 前一个字符是 t，放行，拼出 o/r（其实根本不是 GitHub）
            //   https://github.com.cnpmjs.org/o/r -> 命中下标 0，剩下的 ".cnpmjs.org/o/r" 被当成
            //                                        owner=cnpmjs.org、repo=o，直接跟踪错仓库
            // 镜像加速域名、仿冒域名都长这样，用户粘进来就会得到一个查不到的假仓库。
            val schemeAt = text.indexOf("://")
            if (schemeAt >= 0) {
                val afterScheme = text.substring(schemeAt + 3)
                val authority = afterScheme.takeWhile { it != '/' && it != '\\' && it != '?' && it != '#' }
                // 去掉 user:pass@ 和 :port，只留主机名
                val hostName = authority.substringAfterLast('@').substringBefore(':').trim()
                if (!hostName.equals("github.com", true) && !hostName.equals("www.github.com", true)) {
                    return RepoLink(RepoLinkKind.NONE)
                }
                text = afterScheme.substring(authority.length)
                lower = text.lowercase()
            }
            val host = lower.indexOf("github.com")
            if (host > 0 && lower[host - 1] == '.') {
                // gist.github.com / raw.github.com 不是仓库页，只有裸域名和 www 值得读路径
                var labelStart = host - 1
                while (labelStart > 0 && lower[labelStart - 1].isLetterOrDigit()) labelStart--
                val label = lower.substring(labelStart, host - 1)
                if (label != "www") return RepoLink(RepoLinkKind.NONE)
            }
            if (host >= 0) {
                text = text.substring(host + "github.com".length)
                if (text.startsWith(":") || text.startsWith("/")) text = text.substring(1)
            } else if (lower.contains("://")) {
                return RepoLink(RepoLinkKind.NONE)
            }

            text = cutQuery(text)
            if (text.startsWith("http:", ignoreCase = true) || text.startsWith("https:", ignoreCase = true)) {
                text = text.substring(text.indexOf("//") + 2)
            }
            var segments = segments(text)
            if (segments.isEmpty()) return RepoLink(RepoLinkKind.NONE)

            var first = segments.first()
            if (first.equals("users", true) || first.equals("orgs", true)) {
                segments = segments.drop(1)
                if (segments.isEmpty()) return RepoLink(RepoLinkKind.NONE)
                first = segments.first()
            }
            // github.com/stars/owner/lists/slug
            if (first.equals("stars", true) && segments.size >= 4 && segments[2].equals("lists", true)) {
                val owner = segments[1].takeIf { validOwner(it) }.orEmpty()
                val slug = slug(segments[3])
                if (owner.isNotEmpty() && slug.isNotEmpty()) {
                    return RepoLink(RepoLinkKind.LIST, owner = owner, listId = slug)
                }
                return RepoLink(RepoLinkKind.NONE)
            }
            if (first.lowercase() in RESERVED) return RepoLink(RepoLinkKind.NONE)

            if (segments.size == 1) {
                if (!validOwner(first)) return RepoLink(RepoLinkKind.NONE)
                return RepoLink(RepoLinkKind.USER, owner = first)
            }

            val owner = segments[0]
            val repo = stripGit(segments[1])
            if (!validOwner(owner) || !validRepo(repo)) return RepoLink(RepoLinkKind.NONE)
            return RepoLink(RepoLinkKind.REPO, owner = owner, repo = repo)
        }

        /** 去掉聊天软件爱加的零宽字符，以及中文输入法带出来的全角标点和包裹符号。 */
        private fun clean(raw: String?): String {
            if (raw.isNullOrEmpty()) return ""
            val builder = StringBuilder(raw.length)
            raw.forEach { ch ->
                when (ch) {
                    '\u200B', '\u200C', '\u200D', '\uFEFF', '\u00A0', '\n', '\r', '\t' -> Unit
                    else -> builder.append(ch)
                }
            }
            var text = builder.toString().trim()
            text = text.replace('：', ':').replace('／', '/').replace('＠', '@')
            val trailing = ".,;)]}>'\"、。，）】」』"
            while (text.isNotEmpty() && text.last() in trailing) text = text.dropLast(1)
            val leading = "([{<（【「『"
            while (text.isNotEmpty() && text.first() in leading) text = text.drop(1)
            return text.trim()
        }

        private fun cutQuery(text: String): String {
            var value = text
            val q = value.indexOf('?')
            if (q >= 0) value = value.substring(0, q)
            val h = value.indexOf('#')
            if (h >= 0) value = value.substring(0, h)
            return value
        }

        private fun segments(text: String): List<String> =
            text.split('/', '\\').filter { it.isNotEmpty() }

        private fun stripGit(repo: String): String =
            if (repo.endsWith(".git", ignoreCase = true)) repo.dropLast(4) else repo

        private fun slug(value: String): String =
            value.filter { it.isLetterOrDigit() || it == '-' || it == '_' }

        /** GitHub 用户名：字母数字加单个连字符，最长 39。 */
        private fun validOwner(value: String): Boolean {
            if (value.isEmpty() || value.length > 39) return false
            if (!value.all { it.isLetterOrDigit() || it == '-' }) return false
            return !value.startsWith('-') && !value.endsWith('-')
        }

        /** 仓库名额外允许点和下划线。 */
        private fun validRepo(value: String): Boolean {
            if (value.isEmpty() || value.length > 100) return false
            if (value == "." || value == "..") return false
            return value.all { it.isLetterOrDigit() || it == '-' || it == '_' || it == '.' }
        }
    }
}