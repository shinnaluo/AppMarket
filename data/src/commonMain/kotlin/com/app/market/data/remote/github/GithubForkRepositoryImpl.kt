package com.app.market.data.remote.github

import com.app.market.data.local.PreferencesDataSource
import com.app.market.data.local.preferences.GithubPreferenceKeys
import com.app.market.domain.model.github.CheckFailure
import com.app.market.domain.model.github.PackStatus
import com.app.market.domain.model.github.RepoKind
import com.app.market.domain.model.github.StarClassifier
import com.app.market.domain.model.github.GithubArtifact
import com.app.market.domain.model.github.GithubFork
import com.app.market.domain.repository.GithubForkRepository
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlin.time.Clock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import io.ktor.http.contentType
import io.ktor.http.ContentType
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import kotlinx.serialization.json.put
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

/**
 * Fork 项目跟进，口径对齐 G-Update 的 ForkPane：
 * 先列自家 fork（/user/repos?affiliation=owner），再逐个和上游 compare，
 * 只关心 behind_by / ahead_by —— 落后且没有自己的提交才算「可快进」。
 *
 * 这一版只读：不做 merge，快进留给后续版本（写操作要先跟用户确认）。
 */
/** 列表最多翻 5 页（500 个仓库），够用又不至于失控。 */
private const val MAX_LIST_PAGES = 5
private const val PAGE_SIZE = 100
private const val DETAIL_CONCURRENCY = 6

/** 比快进/复查时的并发上限；DETAIL_CONCURRENCY 用于读分支头。 */
private const val FORK_CONCURRENCY = 6

/**
 * 单个 fork 判定的等待上限。
 *
 * compare 是 GitHub 的「现算」接口，大仓库光服务端算 diff 就要十几秒；
 * 旧值 20 秒恰好卡在边缘，网络稍慢就整批飘红。快路径（见 [compareOrIdentical]）
 * 已经让多数仓库不再走 compare，真正落到这里的是「确实有差异」的那些，给足 30 秒。
 */
private const val FORK_COMPARE_TIMEOUT_MS = 30_000L

/** 补跑那轮的等待上限：比首轮短，避免用户盯着屏幕等两遍。 */
private const val FORK_RETRY_TIMEOUT_MS = 20_000L

internal class GithubForkRepositoryImpl(
    private val client: HttpClient,
    private val preferences: PreferencesDataSource,
    private val json: Json,
    private val scope: CoroutineScope,
) : GithubForkRepository {

    private data class ForkHead(
        val owner: String,
        val name: String,
        val parentOwner: String,
        val parentName: String,
        val branch: String,
        val parentBranch: String,
        /** 仓库类型（app / module / home / other）：列表右侧标识与打包挑工作流都用它。 */
        val kind: String = RepoKind.OTHER,
    )

    private val _token = MutableStateFlow("")
    override val token: StateFlow<String> = _token.asStateFlow()

    /** 带 HTTP 状态码的失败：由 [describeFailure] 归类，不让界面去猜字符串。 */
    private class GithubHttpFailure(
        val status: Int,
        val rateLimited: Boolean,
        override val message: String,
    ) : Exception(message)

    init {
        scope.launch {
            preferences.observe(GithubPreferenceKeys.Token).collect { _token.value = it.orEmpty() }
        }
    }

    override val ignoredForks: StateFlow<Set<String>> = preferences
        .observe(GithubPreferenceKeys.ForkIgnored)
        .map { raw ->
            if (raw.isNullOrBlank()) {
                emptySet()
            } else {
                runCatching {
                    json.parseToJsonElement(raw).jsonArray
                        .mapNotNull { (it as? JsonPrimitive)?.content?.takeIf { v -> v.isNotBlank() } }
                        .toSet()
                }.getOrDefault(emptySet())
            }
        }
        .stateIn(scope, SharingStarted.Eagerly, emptySet())

    override suspend fun ignoreFork(fullName: String) {
        val key = fullName.trim()
        if (key.isBlank()) return
        persistIgnored(ignoredForks.value + key)
    }

    override suspend fun restoreForkIgnore(fullName: String) {
        val key = fullName.trim()
        if (key.isBlank() || key !in ignoredForks.value) return
        persistIgnored(ignoredForks.value - key)
    }

    private suspend fun persistIgnored(next: Set<String>) {
        preferences.put(
            GithubPreferenceKeys.ForkIgnored,
            buildJsonArray { next.sorted().forEach { add(JsonPrimitive(it)) } }.toString(),
        )
    }

    override suspend fun setToken(value: String) {
        preferences.put(GithubPreferenceKeys.Token, value.trim())
    }

    override suspend fun forks(onProgress: (done: Int, total: Int) -> Unit): Result<List<GithubFork>> = runCatching {
        if (_token.value.isBlank()) error("需要先填写 GitHub 令牌（至少 repo 权限）")
        val repos = mutableListOf<JsonObject>()
        var page = 1
        while (page <= MAX_LIST_PAGES) {
            val pageItems = getJsonArray(
                "https://api.github.com/user/repos" +
                    "?per_page=100&page=$page&affiliation=owner&sort=updated",
            ).mapNotNull { it as? JsonObject }
            val ignored = ignoredForks.value
            repos += pageItems.filter { item ->
                item.optBoolean("fork") && item.optString("full_name") !in ignored
            }
            // 翻页要看「这一页拿到几个仓库」，不是「筛出几个 fork」：
            // 一页 100 个里只有 3 个 fork 时，按 fork 数判断会误以为已经到底，
            // 后面几页的 fork 全部漏掉——仓库总数过百的人就是这么少了一半列表。
            if (pageItems.size < PAGE_SIZE) break
            page++
        }
        // 列表项自带 parent 的先用它，省一次往返；缺了才补请求详情。
        // 以前无脑每个仓库都查一次详情：20 个 fork 就是 20 次额外请求，
        // 网络差的时候（每次握手好几秒）光这一步就能把首屏拖到一分钟。
        val heads = coroutineScope {
            val gate = Semaphore(DETAIL_CONCURRENCY)
            repos.map { repo ->
                async(Dispatchers.Default) {
                    // 只认「parent 带 default_branch」的列表项：少了这个字段就猜不准上游分支，
                    // 猜成 main 会让 master 分支的仓库误报「上游或分支不存在」
                    val upstreamBranch = (repo["parent"] as? JsonObject)
                        ?.optString("default_branch").orEmpty()
                    val direct = if (upstreamBranch.isNotBlank()) repo.toForkHead() else null
                    direct
                        ?: gate.withPermit { runCatching { forkHeadOf(repo) }.getOrNull() }
                }
            }.awaitAll().filterNotNull()
        }
        coroutineScope {
            val semaphore = Semaphore(FORK_CONCURRENCY)
            val total = heads.size
            val done = MutableStateFlow(0)
            onProgress(0, total)
            heads.map { head ->
                async(Dispatchers.Default) {
                    val result = semaphore.withPermit {
                        withTimeoutOrNull(FORK_COMPARE_TIMEOUT_MS) { compareOrIdentical(head) } ?: GithubFork(
                            owner = head.owner,
                            repo = head.name,
                            parentOwner = head.parentOwner,
                            parentRepo = head.parentName,
                            branch = head.branch,
                            parentBranch = head.parentBranch,
                            error = CheckFailure.format(CheckFailure.TIMEOUT, ""),
                        )
                    }
                    val finished = done.updateAndGet { it + 1 }
                    onProgress(finished, total)
                    result
                }
            }.awaitAll().let { retryNetworkFailures(heads, it) }
        }
    }

    /**
     * 网络类失败（DNS 抖动、切网瞬间、单条超时）再补跑一轮。
     *
     * 只要还有别的仓库成功了，说明网是通的，失败的那几条八成是撞上了解析/连接的瞬时问题；
     * 全都失败时只补跑「超时」这一类：DNS/连接失败说明是真没网，再等一轮只是让用户多盯几十秒，
     * 而集体超时往往是 GitHub 那一刻整体变慢，隔十几秒再问一次通常就好了。
     */
    private suspend fun retryNetworkFailures(
        heads: List<ForkHead>,
        first: List<GithubFork>,
    ): List<GithubFork> {
        val stale = first.withIndex().filter { it.value.looksLikeNetworkFailure() }
        if (stale.isEmpty()) return first
        val retryable = if (stale.size == first.size) {
            stale.filter { it.value.looksLikeTimeout() }
        } else {
            stale
        }
        if (retryable.isEmpty()) return first
        delay(1_200)
        val fixed = first.toMutableList()
        coroutineScope {
            val semaphore = Semaphore(FORK_CONCURRENCY)
            retryable.map { (index, _) ->
                async(Dispatchers.Default) {
                    val head = heads.getOrNull(index) ?: return@async
                    val again = semaphore.withPermit {
                        withTimeoutOrNull(FORK_RETRY_TIMEOUT_MS) { compareOrIdentical(head) }
                    } ?: return@async
                    if (again.error == null) fixed[index] = again
                }
            }.awaitAll()
        }
        return fixed
    }

    override suspend fun cachedForks(): List<GithubFork> = runCatching {
        val raw = preferences.read(GithubPreferenceKeys.ForksCache)
        if (raw.isNullOrBlank()) return@runCatching emptyList<GithubFork>()
        json.parseToJsonElement(raw).jsonArray.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val requestedAt = obj.optString("packRequestedAt").toLongOrNull() ?: 0L
            GithubFork(
                owner = obj.optString("owner"),
                repo = obj.optString("repo"),
                parentOwner = obj.optString("parentOwner"),
                parentRepo = obj.optString("parentRepo"),
                branch = obj.optString("branch").ifBlank { "main" },
                parentBranch = obj.optString("parentBranch").ifBlank { "main" },
                behindBy = obj.optInt("behindBy"),
                aheadBy = obj.optInt("aheadBy"),
                status = obj.optString("status"),
                error = obj.optString("error").takeIf { it.isNotBlank() },
                // 老缓存里没有 packRequestedAt：那些「成功」多半是 push 触发的 CI，
                // 不是本 App 派发的，一律清掉，重新点打包才算数
                packStatus = obj.optString("packStatus").takeIf { it.isNotBlank() && requestedAt > 0L },
                packUrl = obj.optString("packUrl").takeIf { it.isNotBlank() && requestedAt > 0L },
                kind = obj.optString("kind").ifBlank { RepoKind.OTHER },
                packRequestedAt = requestedAt,
                packRunId = (obj.optString("packRunId")).toLongOrNull() ?: 0L,
                packWorkflow = obj.optString("packWorkflow"),
                packBaseline = (obj.optString("packBaseline")).toLongOrNull() ?: 0L,
                forwardedAt = (obj.optString("forwardedAt")).toLongOrNull() ?: 0L,
            ).takeIf { it.owner.isNotBlank() && it.repo.isNotBlank() }
        }
    }.getOrDefault(emptyList())

    /**
     * 单条重算：走和整轮扫描完全一样的两级策略。
     *
     * 之前这里直接调 [compare] 并且写死 20 秒，于是整页已经改成「快路径 + 30 秒」之后，
     * 用户点单条「重试」依旧会：先让服务端现算 diff（已一致的仓库也一样），
     * 再卡在 20 秒这条刚好卡边缘的线上——刷新看着好了，重试还是飘红。
     */
    override suspend fun compareOne(fork: GithubFork): Result<GithubFork> = runCatching {
        val head = ForkHead(
            owner = fork.owner,
            name = fork.repo,
            parentOwner = fork.parentOwner,
            parentName = fork.parentRepo,
            branch = fork.branch,
            parentBranch = fork.parentBranch,
            kind = fork.kind,
        )
        withTimeoutOrNull(FORK_COMPARE_TIMEOUT_MS) { compareOrIdentical(head) }
            ?: fork.copy(error = CheckFailure.format(CheckFailure.TIMEOUT, ""))
    }

    override suspend fun saveCachedForks(forks: List<GithubFork>) {
        val payload = buildJsonArray {
            forks.forEach { fork ->
                add(
                    buildJsonObject {
                        put("owner", fork.owner)
                        put("repo", fork.repo)
                        put("parentOwner", fork.parentOwner)
                        put("parentRepo", fork.parentRepo)
                        put("branch", fork.branch)
                        put("parentBranch", fork.parentBranch)
                        put("behindBy", fork.behindBy)
                        put("aheadBy", fork.aheadBy)
                        put("status", fork.status)
                        fork.error?.let { put("error", it) }
                        fork.packStatus?.let { put("packStatus", it) }
                        fork.packUrl?.let { put("packUrl", it) }
                        put("kind", fork.kind)
                        put("packRequestedAt", fork.packRequestedAt.toString())
                        put("packRunId", fork.packRunId.toString())
                        put("packWorkflow", fork.packWorkflow)
                        put("packBaseline", fork.packBaseline.toString())
                        put("forwardedAt", fork.forwardedAt.toString())
                    },
                )
            }
        }
        preferences.put(GithubPreferenceKeys.ForksCache, payload.toString())
        preferences.put(
            GithubPreferenceKeys.ForkLastCheck,
            Clock.System.now().toEpochMilliseconds().toString(),
        )
    }

    override suspend fun lastCheckedAt(): Long = runCatching {
        preferences.read(GithubPreferenceKeys.ForkLastCheck)?.toLongOrNull() ?: 0L
    }.getOrDefault(0L)

    private suspend fun forkHeadOf(repo: JsonObject): ForkHead? {
        val owner = (repo["owner"] as? JsonObject)?.optString("login").orEmpty()
        val name = repo.optString("name")
        if (owner.isBlank() || name.isBlank()) return null
        val detail = getJson("https://api.github.com/repos/$owner/$name")
        return detail.toForkHead()
    }

    private fun JsonObject.toForkHead(): ForkHead? {
        val owner = (this["owner"] as? JsonObject)?.optString("login").orEmpty()
        val name = optString("name")
        val parent = this["parent"] as? JsonObject ?: return null
        val parentOwner = (parent["owner"] as? JsonObject)?.optString("login").orEmpty()
        val parentName = parent.optString("name")
        if (owner.isBlank() || name.isBlank() || parentOwner.isBlank() || parentName.isBlank()) return null
        return ForkHead(
            owner = owner,
            name = name,
            parentOwner = parentOwner,
            parentName = parentName,
            branch = optString("default_branch").ifBlank { "main" },
            parentBranch = parent.optString("default_branch").ifBlank { "main" },
            // 仓库详情是同一份响应，顺手把类型算出来，不额外发请求
            kind = StarClassifier.repoKind(
                name = name,
                description = optString("description"),
                language = optString("language"),
                topics = (this["topics"] as? JsonArray)
                    ?.mapNotNull { (it as? JsonPrimitive)?.content }
                    .orEmpty(),
            ),
        )
    }

    /**
     * 判定一个 fork 与上游的关系：先试探「是否完全一致」，再决定要不要算 diff。
     *
     * compare 是 GitHub 的现算接口，大仓库常常十几秒起步；而实测里「已一致」的 fork
     * 占大多数——它们的两个分支指针根本就是同一个 sha。这种情形完全不需要让服务端
     * 去遍历历史，各取一次 /git/ref 比一下 sha 就够了，一次往返几百毫秒。
     *
     * 只有 sha 确实不同（或者取不到）才落到 [compare]，此时 behind/ahead 才是必要的。
     */
    private suspend fun compareOrIdentical(head: ForkHead): GithubFork {
        val upstreamSha = branchHeadSha(head.parentOwner, head.parentName, head.parentBranch)
        val forkSha = branchHeadSha(head.owner, head.name, head.branch)
        if (upstreamSha != null && upstreamSha == forkSha) {
            return GithubFork(
                owner = head.owner,
                repo = head.name,
                parentOwner = head.parentOwner,
                parentRepo = head.parentName,
                branch = head.branch,
                parentBranch = head.parentBranch,
                behindBy = 0,
                aheadBy = 0,
                status = "identical",
                kind = head.kind,
            )
        }
        return compare(head)
    }

    /** 分支头 sha；分支/仓库取不到时返回 null，让 [compare] 去报具体原因。 */
    private suspend fun branchHeadSha(owner: String, repo: String, branch: String): String? =
        runCatching {
            val body = getJson("https://api.github.com/repos/$owner/$repo/git/ref/heads/$branch")
            (body["object"] as? JsonObject)?.optString("sha")?.takeIf { it.isNotBlank() }
        }.getOrNull()

    private suspend fun compare(head: ForkHead): GithubFork = runCatching {
        val url = "https://api.github.com/repos/${head.owner}/${head.name}/compare/" +
            "${head.parentOwner}:${head.parentBranch}...${head.owner}:${head.branch}"
        val body = getJson(url)
        GithubFork(
            owner = head.owner,
            repo = head.name,
            parentOwner = head.parentOwner,
            parentRepo = head.parentName,
            branch = head.branch,
            parentBranch = head.parentBranch,
            behindBy = body.optInt("behind_by"),
            aheadBy = body.optInt("ahead_by"),
            status = body.optString("status"),
            kind = head.kind,
        )
    }.getOrElse { error ->
        GithubFork(
            owner = head.owner,
            repo = head.name,
            parentOwner = head.parentOwner,
            parentRepo = head.parentName,
            branch = head.branch,
            parentBranch = head.parentBranch,
            error = describeFailure(error),
            kind = head.kind,
        )
    }

    /**
     * 把异常归成能看懂的一句话：DNS / 连不上 / 超时 / 其余原样。
     *
     * 判定用类名而不是 import：这些异常分别来自 JDK、OkHttp 和 Ktor 三套体系，
     * 按名字走一遍 cause 链最省事，也不会因为某个实现模块没依赖到而编译不过。
     */
    private fun describeFailure(error: Throwable): String {
        var cause: Throwable? = error
        var depth = 0
        while (cause != null && depth < 8) {
            if (cause is GithubHttpFailure) {
                val kind = when {
                    cause.status == 401 -> CheckFailure.AUTH
                    cause.status == 403 && cause.rateLimited -> CheckFailure.RATE_LIMIT
                    cause.status == 404 -> CheckFailure.NOT_FOUND
                    else -> CheckFailure.UNKNOWN
                }
                return CheckFailure.format(kind, cause.message.orEmpty())
            }
            when (cause::class.simpleName) {
                "UnknownHostException", "UnresolvedAddressException" ->
                    return CheckFailure.format(CheckFailure.DNS, "api.github.com")
                "ConnectException", "ConnectTimeoutException", "NoRouteToHostException" ->
                    return CheckFailure.format(CheckFailure.CONNECT, "api.github.com")
                "SocketTimeoutException", "HttpRequestTimeoutException", "TimeoutCancellationException" ->
                    return CheckFailure.format(CheckFailure.TIMEOUT, "")
            }
            cause = cause.cause
            depth++
        }
        return CheckFailure.format(CheckFailure.UNKNOWN, error.message?.take(120).orEmpty())
    }

    /** 这批里有没有因为「根本没网」而失败的：有的话值得再跑一轮。 */
    private fun GithubFork.looksLikeNetworkFailure(): Boolean =
        error?.let { CheckFailure.isNetwork(it) } == true

    /** 纯粹的「等太久」：全批失败时只有这一类值得再问一次。 */
    private fun GithubFork.looksLikeTimeout(): Boolean =
        error?.let { CheckFailure.kindOf(it) == CheckFailure.TIMEOUT } == true

    /**
     * 快进：和 G-Update 一样，把 fork 的分支指针直接挪到上游最新提交，
     * 不产生合并提交、不改历史。
     *
     * 旧实现走 POST /merges（会造 merge commit，且经常因为「同一网络里找不到 head」
     * 或令牌权限不足而失败），现在改成：
     *   GET  上游 /git/ref/heads/{branch}   → 取 sha
     *   PATCH fork /git/refs/heads/{branch}  → 指过去（先不带 force，被拒再带 force）
     * PATCH 失败（分支保护、历史不兼容）才回落到 /merges，并把 GitHub 原文抛出来。
     */
    override suspend fun fastForward(fork: GithubFork): Result<Unit> = runCatching {
        if (_token.value.isBlank()) error("需要先填写 GitHub 令牌（至少 repo 权限）")
        if (!fork.canFastForward) error("当前不需要快进")

        val upstreamSha = upstreamHeadSha(fork)
            ?: error("拿不到上游 ${fork.parentOwner}/${fork.parentRepo}:${fork.parentBranch} 的最新提交")

        val refUrl = "https://api.github.com/repos/${fork.owner}/${fork.repo}/git/refs/heads/${fork.branch}"
        var lastError = "快进失败"
        for (force in listOf(false, true)) {
            val body = buildJsonObject {
                put("sha", upstreamSha)
                put("force", force)
            }.toString()
            val response = client.patch(refUrl) {
                header(HttpHeaders.Accept, "application/vnd.github+json")
                header(HttpHeaders.UserAgent, "AppMarket")
                header(HttpHeaders.Authorization, "Bearer ${_token.value}")
                header("X-GitHub-Api-Version", "2022-11-28")
                contentType(ContentType.Application.Json)
                setBody(body)
            }
            val code = response.status.value
            if (code in 200..299) return@runCatching
            val detail = errorDetail(response.bodyAsText(), code)
            lastError = detail
            // 401/403/404 换 force 也没用，直接报
            if (code == 401 || code == 403 || code == 404) error(detail)
        }

        // 回落到合并接口：分支受保护时仍可能成功（会产生一条 merge commit）
        val mergeUrl = "https://api.github.com/repos/${fork.owner}/${fork.repo}/merges"
        val mergeBody = buildJsonObject {
            put("base", fork.branch)
            put("head", "${fork.parentOwner}:${fork.parentBranch}")
            put("commit_message", "merge upstream ${fork.parentOwner}/${fork.parentRepo}:${fork.parentBranch}")
        }.toString()
        val merge = client.post(mergeUrl) {
            header(HttpHeaders.Accept, "application/vnd.github+json")
            header(HttpHeaders.UserAgent, "AppMarket")
            header(HttpHeaders.Authorization, "Bearer ${_token.value}")
            header("X-GitHub-Api-Version", "2022-11-28")
            contentType(ContentType.Application.Json)
            setBody(mergeBody)
        }
        if (merge.status.value !in 200..299) {
            error(errorDetail(merge.bodyAsText(), merge.status.value).ifBlank { lastError })
        }
    }

    /** 上游分支当前的 head sha；分支取不到时试 main / master。 */
    private suspend fun upstreamHeadSha(fork: GithubFork): String? {
        val branches = listOf(fork.parentBranch, "main", "master").distinct().filter { it.isNotBlank() }
        for (branch in branches) {
            val body = runCatching {
                getJson("https://api.github.com/repos/${fork.parentOwner}/${fork.parentRepo}/git/ref/heads/$branch")
            }.getOrNull() ?: continue
            val sha = (body["object"] as? JsonObject)?.optString("sha").orEmpty()
            if (sha.isNotBlank()) return sha
        }
        return null
    }

    /** 把 GitHub 的 message + errors 拼成一句能看懂的话。 */
    private fun errorDetail(text: String, code: Int): String {
        val obj = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull()
        val message = obj?.optString("message").orEmpty()
        val errors = (obj?.get("errors") as? JsonArray)?.mapNotNull { element ->
            (element as? JsonObject)?.optString("message")?.takeIf { it.isNotBlank() }
        }.orEmpty()
        val detail = buildString {
            if (message.isNotBlank()) append(message)
            if (errors.isNotEmpty()) {
                if (isNotEmpty()) append("：")
                append(errors.joinToString("；"))
            }
        }
        return when {
            detail.isNotBlank() -> detail
            code == 401 -> "令牌无效（401）"
            code == 403 -> "没有写入权限（403），令牌需要 repo 的 Contents 读写"
            code == 404 -> "找不到分支或仓库（404）"
            else -> "快进失败（HTTP $code）"
        }
    }

    /**
     * 按类型挑工作流派发，并且只认「这次派发」产生的那条运行。
     *
     * 之前的做法是派发完直接读「仓库最近一次运行」，push 触发的 CI 也会被算进来，
     * 于是没点过打包的仓库也显示「成功」。现在：
     *   派发前记下该工作流最新一条 workflow_dispatch 运行的 id，
     *   派发后只找 id 更大的那条（运行 id 全局递增），再按 id 轮询。
     */
    override suspend fun triggerPackage(fork: GithubFork): Result<GithubFork> = runCatching {
        if (_token.value.isBlank()) error("需要先填写 GitHub 令牌")
        val branch = fork.branch.ifBlank { "main" }
        var lastError: String? = null
        for (file in packWorkflows(fork.kind)) {
            val baseline = latestDispatchRunId(fork, file, branch)
            val url = "https://api.github.com/repos/${fork.owner}/${fork.repo}/actions/workflows/$file/dispatches"
            val response = client.post(url) {
                header(HttpHeaders.Accept, "application/vnd.github+json")
                header(HttpHeaders.UserAgent, "AppMarket")
                header(HttpHeaders.Authorization, "Bearer ${_token.value}")
                header("X-GitHub-Api-Version", "2022-11-28")
                contentType(ContentType.Application.Json)
                setBody(buildJsonObject { put("ref", branch) }.toString())
            }
            if (response.status.value !in 200..299) {
                lastError = describeHttp(response.status.value)
                continue
            }
            val requestedAt = Clock.System.now().toEpochMilliseconds()
            // 派发接口不回 run id，运行记录还要几秒才出现在列表里：最多等 16 秒定位它
            var run = findDispatchedRun(fork, file, branch, baseline)
            var waited = 0
            while (run == null && waited < 8) {
                delay(2_000)
                waited++
                run = findDispatchedRun(fork, file, branch, baseline)
            }
            return@runCatching fork.copy(
                packRequestedAt = requestedAt,
                packRunId = run?.id ?: 0L,
                packStatus = run?.status ?: PackStatus.QUEUED,
                packUrl = run?.url ?: "https://github.com/${fork.owner}/${fork.repo}/actions",
                // 运行还没出现也能继续定位：记住工作流和派发前的基线
                packWorkflow = file,
                packBaseline = baseline,
            )
        }
        error(lastError ?: "http_404")
    }

    /**
     * 这次运行上传了哪些产物。
     *
     * 只读接口，不解析 zip：应用只知道文件名和大小，下载交给下载队列，
     * 装不装由用户决定（APK 能直接装，模块/HA 的包请自行解压）。
     */
    override suspend fun packArtifacts(fork: GithubFork): Result<List<GithubArtifact>> = runCatching {
        if (fork.packRunId == 0L) return@runCatching emptyList()
        val body = getJson(
            "https://api.github.com/repos/${fork.owner}/${fork.repo}/actions/runs/${fork.packRunId}/artifacts",
        )
        (body["artifacts"] as? JsonArray)
            ?.mapNotNull { it as? JsonObject }
            ?.filterNot { it.optBoolean("expired") }
            ?.map {
                GithubArtifact(
                    id = it.optLong("id"),
                    name = it.optString("name"),
                    size = it.optLong("size_in_bytes"),
                )
            }
            .orEmpty()
    }

    override suspend fun refreshPackage(fork: GithubFork): Result<GithubFork> = runCatching {
        // 没在本 App 点过打包就不查：不拿仓库里别的运行来冒充
        if (fork.packRequestedAt <= 0L) return@runCatching fork

        // 派发后运行还没出现在列表里：按工作流 + 基线继续找，找到就记住 id
        if (fork.packRunId == 0L) {
            if (fork.packWorkflow.isBlank()) return@runCatching fork
            val found = findDispatchedRun(
                fork = fork,
                file = fork.packWorkflow,
                branch = fork.branch.ifBlank { "main" },
                baseline = fork.packBaseline,
            ) ?: return@runCatching fork
            return@runCatching fork.copy(
                packRunId = found.id,
                packStatus = found.status,
                packUrl = found.url.ifBlank { fork.packUrl },
            )
        }

        val run = getJson("https://api.github.com/repos/${fork.owner}/${fork.repo}/actions/runs/${fork.packRunId}")
        fork.copy(
            packStatus = describeRun(run.optString("status"), run.optString("conclusion")),
            packUrl = run.optString("html_url").ifBlank { fork.packUrl },
        )
    }

    /** 本次派发对应的运行（id 比派发前那条大）。 */
    private data class PackRun(val id: Long, val status: String, val url: String)

    /** 该工作流上一次由 workflow_dispatch 触发的最新 run id；没有就是 0。 */
    private suspend fun latestDispatchRunId(fork: GithubFork, file: String, branch: String): Long =
        runCatching {
            val json = getJson(
                "https://api.github.com/repos/${fork.owner}/${fork.repo}/actions/workflows/$file/runs" +
                    "?event=workflow_dispatch&branch=$branch&per_page=1",
            )
            (json["workflow_runs"] as? JsonArray)?.firstOrNull()
                ?.let { (it as? JsonObject)?.optLong("id") } ?: 0L
        }.getOrDefault(0L)

    /** 在派发过的运行里找 id 比 baseline 大的那条（列表按时间倒序，取第一条）。 */
    private suspend fun findDispatchedRun(
        fork: GithubFork,
        file: String,
        branch: String,
        baseline: Long,
    ): PackRun? = runCatching {
        val json = getJson(
            "https://api.github.com/repos/${fork.owner}/${fork.repo}/actions/workflows/$file/runs" +
                "?event=workflow_dispatch&branch=$branch&per_page=10",
        )
        (json["workflow_runs"] as? JsonArray)
            ?.mapNotNull { it as? JsonObject }
            ?.firstOrNull { it.optLong("id") > baseline }
            ?.let {
                PackRun(
                    id = it.optLong("id"),
                    status = describeRun(it.optString("status"), it.optString("conclusion")),
                    url = it.optString("html_url"),
                )
            }
    }.getOrNull()

    /** 按类型挑工作流：应用要 apk，模块和 HA 集成要 zip，认不出类型就按通用顺序试。 */
    private fun packWorkflows(kind: String): List<String> = when (kind) {
        RepoKind.APP -> listOf("build-apk.yml", "release.yml", "android.yml", "build.yml")
        RepoKind.LSP -> listOf("build-apk.yml", "release.yml", "android.yml", "build.yml")
        RepoKind.MODULE -> listOf("build-module.yml", "module.yml", "release.yml", "build.yml", "android.yml")
        RepoKind.HOME -> listOf("release.yml", "hacs.yml", "build.yml", "validate.yml")
        else -> listOf("release.yml", "build.yml", "build-apk.yml", "android.yml")
    }

    /** Actions 运行状态归一成稳定编码，界面按当前语言翻译。 */
    private fun describeRun(status: String?, conclusion: String?): String = when {
        status == "queued" -> "queued"
        status == "in_progress" -> "running"
        status == "completed" && conclusion == "success" -> PackStatus.SUCCESS
        status == "completed" -> PackStatus.FAILED
        else -> status ?: PackStatus.UNKNOWN
    }

    /** HTTP 错误给稳定编码，界面层翻成当前语言。 */
    private fun describeHttp(code: Int): String = when (code) {
        401 -> "http_401"
        403 -> "http_403"
        404 -> "http_404"
        else -> "http_$code"
    }

    private suspend fun getBody(url: String): String {
        val response = client.get(url) {
            header(HttpHeaders.Accept, "application/vnd.github+json")
            header(HttpHeaders.UserAgent, "AppMarket")
            header(HttpHeaders.Authorization, "Bearer ${_token.value}")
            header("X-GitHub-Api-Version", "2022-11-28")
        }
        val text = response.bodyAsText()
        val status = response.status.value
        if (status !in 200..299) {
            val detail = runCatching {
                (json.parseToJsonElement(text).jsonObject["message"] as? JsonPrimitive)?.content
            }.getOrNull()
            // 403 有两种：真限流（配额用尽）和权限不够。用 GitHub 自己给的表头区分，
            // 不再靠中文文案里有没有「限流」两个字去猜。
            val rateLimited = status == 403 &&
                response.headers["X-RateLimit-Remaining"]?.trim() == "0"
            throw GithubHttpFailure(
                status = status,
                rateLimited = rateLimited,
                message = when (status) {
                    401 -> "令牌无效或已过期"
                    403 -> detail?.takeIf { it.isNotBlank() }?.let { "GitHub 拒绝：$it" }
                        ?: "GitHub 接口限流，稍后再试"
                    404 -> "找不到资源（可能没有该仓库权限，或 Fork 已删除）"
                    else -> "HTTP $status" + (detail?.let { " · $it" } ?: "")
                },
            )
        }
        return text
    }

    /**
     * 取 JSON：网络错误和 HTTP 错误原样往上抛，只有「拿到响应但解析不了」才算解析失败。
     *
     * 之前把 getBody 一起套在 runCatching 里，DNS 抖动 / 404 都被改写成
     * 「响应解析失败：…」，界面再叠一层「网络不可达」，用户看到的就是
     * 「网络不可达：响应解析失败：Unable to resolve host …」这种两头不靠的话。
     */
    private suspend fun getJson(url: String): JsonObject {
        val text = getBody(url)
        return parseOrFail { json.parseToJsonElement(text).jsonObject }
    }

    /** /user/repos 这类列表接口返回的是数组，不能按对象解析。 */
    private suspend fun getJsonArray(url: String): JsonArray {
        val text = getBody(url)
        return parseOrFail { json.parseToJsonElement(text).jsonArray }
    }

    private inline fun <T> parseOrFail(block: () -> T): T =
        runCatching(block).getOrElse { error("响应解析失败：${it.message?.take(80)}") }

    private fun JsonObject.optString(name: String): String =
        (this[name] as? JsonPrimitive)?.content.orEmpty()

    private fun JsonObject.optInt(name: String): Int =
        (this[name] as? JsonPrimitive)?.content?.toIntOrNull() ?: 0

    private fun JsonObject.optBoolean(name: String): Boolean =
        (this[name] as? JsonPrimitive)?.content?.toBooleanStrictOrNull() ?: false

    private fun JsonObject.optLong(name: String): Long =
        (this[name] as? JsonPrimitive)?.content?.toLongOrNull() ?: 0L
}
