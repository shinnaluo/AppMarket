package com.app.market.domain.model.github

/** 被跟踪的一个 GitHub 仓库（一个仓库一个已安装包）。 */
data class GithubTrackedApp(
    val owner: String,
    val repo: String,
    val packageName: String,
    val label: String,
    val preferPrerelease: Boolean = false,
    /** 用户忽略的版本 tag；等于最新 tag 时不提示更新。 */
    val ignoredTag: String = "",
    /** 同时跟踪 Actions 最新一次构建（产物变了也提示）。 */
    val checkActions: Boolean = false,
) {
    val key: String get() = "$owner/$repo#$packageName"
    val repoUrl: String get() = "https://github.com/$owner/$repo"

    /**
     * 是不是同一个仓库。
     *
     * GitHub 的 owner/repo 命名空间不区分大小写：`github.com/Shinnaluo/AppMarket` 和
     * `github.com/shinnaluo/AppMarket` 是同一个仓库，API 也只认一条。但拿到的写法并不统一
     * ——手打「添加仓库」时是用户敲的大小写，从星标导入时是 API 回的 full_name，同一个仓库
     * 可能两种写法都出现过。所以凡是判「同一个仓库」都走这里，别再直接比字符串。
     */
    fun sameRepo(owner: String, repo: String): Boolean =
        this.owner.equals(owner.trim(), ignoreCase = true) &&
            this.repo.equals(repo.trim(), ignoreCase = true)

    /**
     * 是不是同一条跟踪项：同一个仓库 + 同一个包名。
     *
     * 包名照原样比（不同大小写确实是两个包），只去首尾空白。
     */
    fun sameTarget(owner: String, repo: String, packageName: String): Boolean =
        sameRepo(owner, repo) && this.packageName == packageName.trim()
}

data class GithubAsset(
    val name: String,
    val url: String,
    val size: Long,
    /** Release 资产 id：私有仓库要靠它走 API 带令牌下载 */
    val id: Long = 0L,
    /** 官方给的文件摘要（sha256，纯 hex）。新版 API 才有，老仓库可能为空。 */
    val digest: String = "",
)

/** GitHub API 额度（5000/小时，匿名 60/小时）。 */
data class GithubRateLimit(
    val limit: Int = 0,
    val remaining: Int = 0,
    val resetAtMillis: Long = 0L,
)

/** 一次检查结果：latest 字段为空表示没有可用 release。 */
data class GithubUpdate(
    val app: GithubTrackedApp,
    val tag: String = "",
    val releaseUrl: String = "",
    val publishedAt: String = "",
    val notes: String = "",
    val prerelease: Boolean = false,
    val assets: List<GithubAsset> = emptyList(),
    val error: String? = null,
    val runId: Long = 0L,
    val runUrl: String = "",
    val runDate: String = "",
    val runBranch: String = "",
    /** 本机已装版本（取不到就是空，表示没装或没权限读）。 */
    val installedVersion: String = "",
    /** 本机已装版本的 versionCode，取不到是 0。 */
    val installedVersionCode: Long = 0L,
    /** Release 里 APK 的真实包名 / versionCode（按包名判断更新用，未解析时为空/0）。 */
    val remotePackage: String = "",
    val remoteVersionCode: Long = 0L,
    /** 刚导入、还没检测过：列表里先占一行，避免用户以为「导入没成功」。 */
    val pending: Boolean = false,
) {
    val hasRelease: Boolean get() = tag.isNotEmpty() && error == null

    /** 这个版本被用户忽略过。 */
    val ignored: Boolean get() = tag.isNotEmpty() && tag == app.ignoredTag

    /** 发的包和跟踪的包不是同一个（说明这个仓库发的不是这个应用的安装包）。 */
    val packageMismatch: Boolean
        get() = remotePackage.isNotEmpty() && app.packageName.isNotEmpty() &&
            remotePackage != app.packageName

    /**
     * 这个 Release 比已装版本新（不看忽略记录，用于列表分类与排序）。
     * 解析到远端 APK 的 versionCode 时以版本号为准（G-Update 的口径），
     * 否则退回 tag 与已装 versionName 的字符串比较。
     */
    val newerThanInstalled: Boolean
        get() = hasRelease && installedVersion.isNotBlank() && !packageMismatch && (
            if (remoteVersionCode > 0L && installedVersionCode > 0L) {
                remoteVersionCode > installedVersionCode
            } else {
                compareVersion(tag, installedVersion) > 0
            }
            )

    /** 有新版可用：比已装版本新，且这个 tag 没被用户忽略。 */
    val hasUpdate: Boolean get() = newerThanInstalled && !ignored

    /** 已是最新：装的就是这个版本或更高（忽略某个版本后仍按版本号算最新）。 */
    val upToDate: Boolean get() = hasRelease && installedVersion.isNotBlank() && !newerThanInstalled

    /**
     * 有 Release，但读不到本机版本（仓库只是跟踪着还没装，或没权限读包信息）。
     *
     * 这类项 [hasUpdate] 与 [upToDate] 都是 false，以前既不计入四项统计的任何一段，
     * 也不会出现在「已最新」筛选里，只能切「全部」去翻。界面统一把它们归到「已最新」那一段，
     * 行内仍写明「未安装 · 最新 x.y.z · 版本未知」。
     */
    val versionUnknown: Boolean get() = hasRelease && installedVersion.isBlank()

    /**
     * 这一行属于列表的哪一段。
     *
     * 这是**唯一**的分段口径：四项统计、分段筛选、列表排序全都读它。以前三处各写一串条件，
     * 结果同一类空档分三次才补齐——先漏了「被忽略的 tag」，再漏了「读不到本机版本」，
     * 这次才发现「刚导入还没检测」也整项从统计里消失（总数对不上、点「已最新」也翻不到）。
     *
     * 四段互斥且覆盖全部行，任何一行都必须落在且只落在一段里。
     */
    val tier: GithubRowTier
        get() = when {
            error != null -> GithubRowTier.FAILED
            hasUpdate -> GithubRowTier.UPDATABLE
            upToDate || ignored || versionUnknown || pending -> GithubRowTier.UP_TO_DATE
            else -> GithubRowTier.NO_RELEASE
        }
}

/** 更新列表的四段，见 [GithubUpdate.tier]。 */
enum class GithubRowTier { UPDATABLE, UP_TO_DATE, NO_RELEASE, FAILED }

/** 一个 fork 与其上游的对比结果。status: ahead(落后上游) / behind(领先上游) / identical / diverged。 */
/** 仓库类型：决定打包时挑哪个工作流、产物是什么格式，以及列表右侧的标识。 */
object RepoKind {
    /** Android 应用，产物是 .apk。 */
    const val APP = "app"

    /** 面具 / KernelSU 模块，产物是 .zip。 */
    const val MODULE = "module"

    /**
     * LSPosed / Xposed 模块：产物是 .apk，装完在 LSPosed 里启用。
     *
     * 以前和面具模块混在一类，列表里显示成「面具模块」，用户看到自己的 LSP 模块被当成 zip 刷机包，
     * 打包时也会去找 build-module.yml，最后什么也出不来。
     */
    const val LSP = "lsp"

    /** Home Assistant 集成 / 前端卡片，产物是 .zip。 */
    const val HOME = "home"

    /** 认不出类型的仓库，产物按工作流自身决定。 */
    const val OTHER = "other"
}

/**
 * 用户自建的仓库分组。
 *
 * 默认的类型分组（安卓应用 / LSP 模块 / 面具模块 / HA / 其他）是自动判的，判错或想按自己的
 * 用法归类时没处下手，所以另开一套手工分组：[keys] 里是 `owner/repo` 的小写全名，
 * 同一个仓库可以同时存在多个分组里，互不影响。
 */
data class GithubGroup(
    val id: String,
    val name: String,
    val keys: List<String> = emptyList(),
)

/** 打包（Actions 运行）状态的稳定编码，跨层传递一律用它。 */
object PackStatus {
    const val QUEUED = "queued"
    const val RUNNING = "running"
    const val SUCCESS = "success"
    const val FAILED = "failed"
    const val UNKNOWN = "unknown"
}

data class GithubFork(
    val owner: String,
    val repo: String,
    val parentOwner: String,
    val parentRepo: String,
    val branch: String,
    val parentBranch: String,
    val behindBy: Int = 0,
    val aheadBy: Int = 0,
    val status: String = "",
    val error: String? = null,
    /**
     * 本 App 自己派发的那次打包（Actions 运行）的状态编码：queued / running / success / failed。
     * 没在本 App 点过「打包」就是 null，界面显示「未发起」，不会拿仓库里别的运行来充数。
     */
    val packStatus: String? = null,
    val packUrl: String? = null,
    /** 仓库类型，见 [RepoKind]：导入/列表右侧标识、打包挑工作流都用它。 */
    val kind: String = RepoKind.OTHER,
    /** 本 App 点「打包」的时间（毫秒），0 表示没点过。 */
    val packRequestedAt: Long = 0L,
    /** 本 App 派发出来的那次 Actions 运行 id，0 表示还没定位到。 */
    val packRunId: Long = 0L,
    /** 派发时用的工作流文件名与派发前的最新 run id：run 还没出现时靠它继续定位。 */
    val packWorkflow: String = "",
    val packBaseline: Long = 0L,
    /** 上一次快进成功的时间（毫秒），用于压住 GitHub compare 的服务端缓存。 */
    val forwardedAt: Long = 0L,
) {
    val repoUrl: String get() = "https://github.com/$owner/$repo"
    val parentUrl: String get() = "https://github.com/$parentOwner/$parentRepo"
    val compareUrl: String
        get() = "https://github.com/$parentOwner/$parentRepo/compare/$parentBranch...$owner:$branch"

    /** 落后且没有自己的提交 → 可快进。 */
    val canFastForward: Boolean get() = error == null && behindBy > 0 && aheadBy == 0
}

/**
 * 粗粒度的版本比较：按 . - _ 切开，数字段按数值比，非数字段按字符串比。
 * 段数不同时，多出来的若是预发布标记（rc/alpha/beta/snapshot…）则该侧更小，
 * 是纯数字则按 0 补齐（1.2.3.0 == 1.2.3，1.2.3.1 > 1.2.3）。
 * 够用就好——G-Update 也是这套思路，不追求严格 semver。
 */
fun compareVersion(left: String, right: String): Int {
    // 与 G-Update 的 VersionCompare 同思路：先切段，数字比数值，字母段里
    // rc/alpha/beta/snapshot 视为预发布（比同号正式版小），其余按字典序。
    fun parts(value: String): List<String> = normalizeVersion(value).split('.', '-', '_', '+')
        .filter { it.isNotEmpty() }

    val a = parts(left)
    val b = parts(right)
    for (i in 0 until maxOf(a.size, b.size)) {
        val x = a.getOrNull(i)
        val y = b.getOrNull(i)
        // 段数不同时不能一律补 "0"：`2.10.90-rc1` 与 `2.10.90` 的差别在于多出来的是预发布标记，
        // 补 0 会让 "rc1" 和 "0" 比字典序 → rc 反而更大，装了正式版的人就一直被提示更新到 rc，
        // 而装了 rc 的人永远收不到正式版。规则：多出来的段是数字就照旧补 0 继续比
        // （1.2.3.0 == 1.2.3，1.2.3.1 > 1.2.3），是非数字就说明这一侧是预发布，更小。
        if (x == null || y == null) {
            val rest = if (x == null) b else a
            val sign = if (x == null) -1 else 1
            var verdict = 0
            for (j in i until rest.size) {
                val segment = rest[j]
                val number = segment.toLongOrNull() ?: return -sign
                if (number > 0L) { verdict = 1; break }
            }
            if (verdict != 0) return verdict * sign
            continue
        }
        val nx = x.toLongOrNull()
        val ny = y.toLongOrNull()
        val cmp = when {
            nx != null && ny != null -> nx.compareTo(ny)
            // 预发布段与补零数字段同位对齐（如 2.0-rc1 vs 2.0.0）：预发布仍是同号正式版之前的版本，
            // 数字段一侧更高；走字典序会让 "rc1" 凭 'r' > '0' 反超正式版。未知非数字段仍按字典序。
            nx != null && isPrereleaseSegment(y) -> 1
            ny != null && isPrereleaseSegment(x) -> -1
            else -> x.compareTo(y, ignoreCase = true)
        }
        if (cmp != 0) return cmp
    }
    return 0
}

/** 发现页用的仓库摘要（搜索结果 / 我的星标）。 */
data class GithubRepoSummary(
    val owner: String,
    val name: String,
    val description: String = "",
    val stars: Int = 0,
    val language: String = "",
    val updatedAt: String = "",
    val archived: Boolean = false,
    /** 最近一次 Release 里带不带 apk（已知才有值，未知时按 false 处理）。 */
    val hasApk: Boolean = false,
    /** updatedAt 是否在最近 30 天内。 */
    val updatedRecent: Boolean = false,
    /** 「像应用」的粗打分，见 [StarClassifier]。 */
    val appScore: Int = 0,
    /** 仓库 topics：导入器判断「是不是 App / 是不是面具模块 / HA 集成」最强的免费信号。 */
    val topics: List<String> = emptyList(),
    /** Fork 仓库基本不是上游应用本体，导入时默认归档。 */
    val fork: Boolean = false,
) {
    val fullName: String get() = "$owner/$name"
    val repoUrl: String get() = "https://github.com/$owner/$name"

    /** 这看起来是个能装的 App（按语言、描述、apk 综合判定）。 */
    val looksLikeApp: Boolean get() = StarClassifier.looksLikeApp(appScore)
}

/** 最新 Release 里挑出来的那个 apk，用于「验证 APK」读包名。 */
data class GithubApkAsset(
    val tag: String,
    val name: String,
    val url: String,
    val id: Long,
    val size: Long,
)

/**
 * 去掉版本号里的「噪声」：build 前缀（`16-2.6.0`、`v16_2.6.0`）
 * 和日期尾巴（`2.6.0-20240101`）。G-Update 的 VersionCompare 也是这两个规则，
 * 否则同一个版本会被判成「有新版本」。
 */
internal fun normalizeVersion(raw: String): String {
    var value = raw.trim()
    // 纯文字前缀（`Release-1.2.3`、`AppMarket-v1.2.3`）不是版本号的一部分。
    // 不剥掉的话第一段是 "release" 对 "1" 比字典序，"r" > "1"，装了同一版也会一直提示更新——
    // 和下面那段注释里 `16-2.6.0` 的老问题是同一类。预发布标记（rc/beta/snapshot…）不算前缀，
    // 它们出现在开头时语义是「比同号正式版小」，剥掉反而会丢信息。
    labelPrefix.find(value)?.let { match ->
        if (match.groupValues[1].lowercase() !in prereleaseMarkers) {
            value = value.substring(match.range.last + 1)
        }
    }
    value = value.removePrefix("v").removePrefix("V")
    // 日期尾巴：至少 6 位数字
    Regex("[-_](\\d{6,})$").find(value)?.let { value = value.substring(0, it.range.first) }
    // build 前缀：开头的数字 + 分隔符 + 以数字开头的版本。
    // 这里必须直接把前缀切掉：以前写成 substringAfter('-') 之后再 substringAfter('_')，
    // 后一次的 missingDelimiterValue 落在原始字符串上，于是 `16-2.6.0`（只有横线）切不掉前缀，
    // 结果拿 16 和 2 比第一段，装 2.6.0 的仓库会一直显示「有新版本 16-2.6.0」。
    value = value.replaceFirst(Regex("^\\d+[-_](?=\\d)"), "")
    return value
}

/** `Release-` / `AppMarket-v` 这类文字前缀：字母段 + 分隔符 + 可选 v + 紧跟数字。 */
private val labelPrefix = Regex("^([A-Za-z]+)[-_][vV]?(?=\\d)")

/** 出现在开头时表示「同号预发布」，不能当前缀剥掉。 */
private val prereleaseMarkers = setOf(
    "rc", "alpha", "beta", "pre", "preview", "snapshot", "dev", "nightly", "canary", "ea",
)

/** 版本段本身就是预发布标记（可带尾随数字，如 rc1 / beta2）。 */
private val prereleaseSegmentRegex =
    Regex("^(rc|alpha|beta|pre|preview|snapshot|dev|nightly|canary|ea)\\d*$")

private fun isPrereleaseSegment(segment: String): Boolean =
    prereleaseSegmentRegex.matches(segment.lowercase())

/**
 * Actions 运行上传的一个产物。
 *
 * [name] 就是打包时声明的名字（`.apk` / `.zip`），界面据此提示能不能直接安装。
 */
data class GithubArtifact(
    val id: Long,
    val name: String,
    val size: Long = 0L,
) {
    val isApk: Boolean get() = name.endsWith(".apk", ignoreCase = true)
}
