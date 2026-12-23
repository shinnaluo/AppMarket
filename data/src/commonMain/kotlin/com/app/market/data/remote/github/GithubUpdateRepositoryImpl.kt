package com.app.market.data.remote.github

import com.app.market.data.local.PreferencesDataSource
import com.app.market.data.local.preferences.GithubPreferenceKeys
import com.app.market.domain.model.github.GithubApkAsset
import com.app.market.domain.model.github.GithubAsset
import com.app.market.domain.model.github.GithubRateLimit
import com.app.market.domain.model.github.GithubRepoSummary
import com.app.market.domain.model.github.GithubGroup
import com.app.market.domain.model.github.GithubTrackedApp
import com.app.market.domain.model.github.CheckFailure
import com.app.market.domain.model.github.GithubUpdate
import com.app.market.domain.model.github.StarClassifier
import com.app.market.domain.repository.GithubUpdateRepository
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.ExperimentalTime
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/**
 * GitHub Releases 作为应用更新来源。
 *
 * 取数与 G-Update 的 UpdateChecker 对齐：按 `/releases?per_page=10` 取最近 10 条，跳过 draft；
 * 优先稳定版，只有当用户为该仓库打开"偏好预发布"时才取 prerelease；没有任何非 draft 条目时
 * 回退到最新一条。资源过滤同 G-Update：arm64 存在时丢掉 armeabi/x86 分包。
 */
private const val CHECK_TIMEOUT_MS = 30_000L

/**
 * 补跑那轮的等待上限：比首轮短，避免用户盯着屏幕等两遍。
 *
 * 首轮从 20 秒提到 30 秒，是因为国内直连 api.github.com 经常在 20 秒边缘抖一下；
 * 既然还会补跑一轮，首轮就没必要卡得太紧。
 */
private const val CHECK_RETRY_TIMEOUT_MS = 20_000L

/** 同时在飞的仓库检查数；和 HttpClientFactory 放开的连接数配套。 */
private const val CHECK_CONCURRENCY = 12

/** 星标仓库一页取多少条：GitHub 上限就是 100。 */
private const val STAR_PAGE_SIZE = 100

/** 星标最多翻 10 页（1000 个仓库）：再多的量级也不适合每轮全量扫。 */
private const val MAX_STAR_PAGES = 10

/** 并发翻页时同时在飞的页数。串行翻 3 页在国内网络下约 5 秒，并发后约等于一趟往返。 */
private const val STAR_FETCH_CONCURRENCY = 3

/** 「这个仓库发不发 apk」的进程内缓存上限，攒满整轮清掉。 */
private const val APK_CACHE_LIMIT = 500

@OptIn(ExperimentalTime::class)
internal class GithubUpdateRepositoryImpl(
    private val client: HttpClient,
    private val preferences: PreferencesDataSource,
    private val json: Json,
    scope: CoroutineScope,
) : GithubUpdateRepository {

    // 分组是「读-改-写」偏好设置：连点两下「加入」时两个协程会拿到同一份旧列表，
    // 后写的那次把前一次加的成员覆盖掉。写入串行化，并且每次都从持久化值重新读。
    private val groupsWriteLock = Mutex()

    private val _tracked = MutableStateFlow<List<GithubTrackedApp>>(emptyList())
    private val _token = MutableStateFlow("")

    private val _lastCheckedAt = MutableStateFlow(0L)
    override val lastCheckedAt: StateFlow<Long> = _lastCheckedAt.asStateFlow()

    override val tracked: StateFlow<List<GithubTrackedApp>> = _tracked.asStateFlow()

    init {
        scope.launch {
            preferences.observe(GithubPreferenceKeys.Token).collect { _token.value = it.orEmpty() }
        }
        scope.launch {
            preferences.observe(GithubPreferenceKeys.LastCheck).collect {
                _lastCheckedAt.value = it?.toLongOrNull() ?: 0L
            }
        }
        scope.launch {
            preferences.observe(GithubPreferenceKeys.Tracked).collect { raw ->
                _tracked.value = parseTracked(raw)
            }
        }
    }

    override suspend fun add(owner: String, repo: String, packageName: String, label: String): Boolean {
        val cleanOwner = owner.trim()
        val cleanRepo = repo.trim()
        val pkg = packageName.trim()
        if (cleanOwner.isBlank() || cleanRepo.isBlank()) return false
        // 去重按「同一个仓库 + 同一个包名」判，owner/repo 忽略大小写：GitHub 的命名空间本来
        // 就不区分大小写，手打 "Shinnaluo/AppMarket" 和星标导入的 "shinnaluo/AppMarket" 是同
        // 一个仓库。以前直接比 key，大小写不同就各存一条——更新页出现两行同一个应用，一轮检测
        // 还把同一个仓库请求两遍（额度也是双份）。
        if (_tracked.value.any { it.sameTarget(cleanOwner, cleanRepo, pkg) }) return false
        val next = _tracked.value + GithubTrackedApp(
            owner = cleanOwner,
            repo = cleanRepo,
            packageName = pkg,
            label = label.ifBlank { cleanRepo },
        )
        persist(next)
        return true
    }

    override suspend fun remove(key: String) {
        val repoKey = key.substringBefore('#').lowercase()
        val remaining = _tracked.value.filterNot { it.key == key }
        persist(remaining)
        // 同一个仓库还可能以别的包名跟踪着（一个仓库多个 APK），只有彻底不跟踪了才动分组，
        // 否则只是换个包名，分组里的成员不该跟着消失
        val stillTracked = remaining.any { it.key.substringBefore('#').lowercase() == repoKey }
        if (!stillTracked && repoKey.contains('/')) {
            mutateGroups { list ->
                list.map { group ->
                    if (repoKey in group.keys) group.copy(keys = group.keys.filterNot { it == repoKey }) else group
                }
            }
        }
        // 上次检测结果（UpdatesCache）里也要一起删掉。更新页进页面是先把缓存铺出来的，
        // 只清跟踪列表的话，删掉的这一行会在下次进页面时原样回来——而且永远删不掉：
        // 再点一次删除还是只清列表，缓存里那份没人碰。
        purgeCachedUpdate(key)
    }

    /** 把某条跟踪项从「上次检测结果」里剔掉；没有这条就什么都不写。 */
    private suspend fun purgeCachedUpdate(key: String) {
        if (key.isBlank()) return
        val all = cachedUpdates()
        if (all.isEmpty()) return
        val kept = all.filterNot { it.app.key == key }
        if (kept.size == all.size) return
        dropCachedEntry(key)
        saveCachedUpdates(kept)
    }

    override suspend fun setPreferPrerelease(key: String, value: Boolean) {
        persist(_tracked.value.map { if (it.key == key) it.copy(preferPrerelease = value) else it })
    }

    override suspend fun setCheckActions(key: String, value: Boolean) {
        persist(_tracked.value.map { if (it.key == key) it.copy(checkActions = value) else it })
    }

    override suspend fun ignoreTag(key: String, tag: String) {
        // 记在仓库维度上（ignored/{owner}/{repo}），换包名重新跟踪也不会丢；
        // 跟踪项里的 ignoredTag 同步保留，兼容旧备份与旧读数
        val repoKey = key.substringBefore("#")
        val owner = repoKey.substringBefore("/")
        val repo = repoKey.substringAfter("/", "")
        if (owner.isNotBlank() && repo.isNotBlank()) {
            preferences.put(GithubPreferenceKeys.ignoredTag(owner, repo), tag)
        }
        persist(
            _tracked.value.map {
                if (it.key == key) it.copy(ignoredTag = tag)
                else if (owner.isNotBlank() && repo.isNotBlank() && it.owner == owner && it.repo == repo) {
                    it.copy(ignoredTag = tag)
                } else {
                    it
                }
            },
        )
    }

    /** 仓库维度记下的忽略版本；没有则回落到跟踪项里的值。 */
    private suspend fun ignoredTagOf(app: GithubTrackedApp): String =
        preferences.read(GithubPreferenceKeys.ignoredTag(app.owner, app.repo))
            ?.takeIf { it.isNotBlank() }
            ?: app.ignoredTag

    /**
     * ETag 缓存：仓库没发新版时 GitHub 回 304，省流量也省额度。
     *
     * 这张表会被 [CHECK_CONCURRENCY] 路并发协程同时读写（每个仓库回来就写一条），
     * 裸的 `mutableMapOf` 在并发写下会丢条目甚至写坏桶链，所以访问全部收进
     * [GithubEtagStore]（内部一把 Mutex）。
     */
    private val cache = GithubEtagStore()

    /** ETag 缓存是否已经从持久化里装回过；每轮检查只装一次。 */
    private var cacheLoaded = false

    override suspend fun checkAll(onProgress: (done: Int, total: Int) -> Unit): List<GithubUpdate> = coroutineScope {
        // 并行度对齐 G-Update：12 路同时在飞（OkHttp 默认每域名 5 个连接会把它卡成串行，
        // 真正的上限在 HttpClientFactory 里放开），单仓库 20 秒没结果就算超时，不让一个仓库拖住整轮。
        // 20 秒是给 Ktor 自带的两轮重试留出余量：之前 12 秒经常在重试途中被掐断，
        // 表现出来就是「莫名其妙一大片红色超时」。
        val semaphore = Semaphore(CHECK_CONCURRENCY)
        val list = _tracked.value
        val total = list.size
        val done = MutableStateFlow(0)
        onProgress(0, total)
        ensureCacheLoaded()
        val first = list.map { app ->
            async(Dispatchers.Default) {
                val item = semaphore.withPermit {
                    withTimeoutOrNull(CHECK_TIMEOUT_MS) {
                        runCatching { fetchLatest(app) }.getOrElse { GithubUpdate(app, error = describe(it)) }
                    } ?: GithubUpdate(app, error = CheckFailure.format(CheckFailure.TIMEOUT, ""))
                }
                val finished = done.updateAndGet { it + 1 }
                onProgress(finished, total)
                item
            }
        }.awaitAll()
        retryNetworkFailures(list, first).also { persistEtags() }
    }

    /**
     * 网络类失败补跑一轮。
     *
     * DNS 抖动、切 Wi-Fi、TLS 握手被 reset 都是一过性的：只要还有别的仓库成功，
     * 说明网络是通的，把这些条目单独再问一次，成功率比整轮重来高得多。
     */
    private suspend fun retryNetworkFailures(
        apps: List<GithubTrackedApp>,
        first: List<GithubUpdate>,
    ): List<GithubUpdate> {
        val stale = first.withIndex().filter { entry ->
            entry.value.error?.let { CheckFailure.isNetwork(it) } == true
        }
        if (stale.isEmpty()) return first
        // 全都失败时只补跑「超时」：DNS / 连接失败说明是真没网，再等一轮只是让用户多盯几十秒。
        // 原来这里是「全失败就一律不补跑」，而集体超时恰恰是最该再问一次的情况。
        val retryable = if (stale.size == first.size) {
            stale.filter { CheckFailure.kindOf(it.value.error.orEmpty()) == CheckFailure.TIMEOUT }
        } else {
            stale
        }
        if (retryable.isEmpty()) return first
        delay(1_200)
        val fixed = first.toMutableList()
        coroutineScope {
            val semaphore = Semaphore(6)
            retryable.map { (index, _) ->
                async(Dispatchers.Default) {
                    val app = apps.getOrNull(index) ?: return@async
                    val again = semaphore.withPermit {
                        withTimeoutOrNull(CHECK_RETRY_TIMEOUT_MS) {
                            runCatching { fetchLatest(app) }.getOrNull()
                        }
                    } ?: return@async
                    if (again.error == null) fixed[index] = again
                }
            }.awaitAll()
        }
        return fixed
    }

    /**
     * 把上次检查的 ETag 和结果装回内存缓存。
     *
     * 不装回来的话，进程重启后这一整轮又全是 200（几十个仓库 × 完整 Release 正文），
     * 这也是「比 G-Update 慢」的大头。
     */
    private suspend fun ensureCacheLoaded() {
        if (cacheLoaded) return
        cacheLoaded = true
        runCatching {
            val etags = readEtags()
            if (etags.isEmpty()) return@runCatching
            val restored = cachedUpdates().mapNotNull { item ->
                val tag = etags[item.app.key] ?: return@mapNotNull null
                item.app.key to (tag to item)
            }
            cache.putAll(restored.toMap())
        }
    }

    /** 取一条 ETag 缓存；命中才带 If-None-Match。 */
    private suspend fun cachedEntry(key: String): Pair<String, GithubUpdate>? = cache.get(key)

    /** 记一条 ETag；并发协程各自写自己的 key，但表本身要串起来。 */
    private suspend fun putCachedEntry(key: String, etag: String, item: GithubUpdate) =
        cache.put(key, etag, item)

    private suspend fun dropCachedEntry(key: String) = cache.remove(key)

    private suspend fun readEtags(): Map<String, String> = runCatching {
        val raw = preferences.read(GithubPreferenceKeys.EtagCache).orEmpty()
        if (raw.isBlank()) return@runCatching emptyMap()
        json.parseToJsonElement(raw).jsonObject.mapNotNull { (k, v) ->
            (v as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() }?.let { k to it }
        }.toMap()
    }.getOrDefault(emptyMap())

    private suspend fun persistEtags() {
        val snapshot = cache.etagSnapshot()
        if (snapshot.isEmpty()) return
        runCatching {
            val payload = buildJsonObject { snapshot.forEach { (key, etag) -> put(key, etag) } }
            preferences.put(GithubPreferenceKeys.EtagCache, payload.toString())
        }
    }

    override suspend fun cachedUpdates(): List<GithubUpdate> = runCatching {
        val raw = preferences.read(GithubPreferenceKeys.UpdatesCache)
        if (raw.isNullOrBlank()) return@runCatching emptyList<GithubUpdate>()
        GithubUpdateCacheCodec.decode(json, raw)
    }.getOrDefault(emptyList())

    override suspend fun saveCachedUpdates(items: List<GithubUpdate>) {
        preferences.put(GithubPreferenceKeys.UpdatesCache, GithubUpdateCacheCodec.encode(items))
    }

    override suspend fun cachedManifest(key: String): Pair<String, Long>? = runCatching {
        val raw = preferences.read(GithubPreferenceKeys.ManifestCache).orEmpty()
        if (raw.isBlank()) return@runCatching null
        val value = (json.parseToJsonElement(raw).jsonObject[key] as? JsonPrimitive)?.content ?: return@runCatching null
        val name = value.substringBefore('|')
        val code = value.substringAfter('|', "0").toLongOrNull() ?: 0L
        if (name.isBlank()) null else name to code
    }.getOrNull()

    override suspend fun saveManifest(key: String, packageName: String, versionCode: Long) {
        if (key.isBlank() || packageName.isBlank()) return
        runCatching {
            val raw = preferences.read(GithubPreferenceKeys.ManifestCache).orEmpty()
            val map = LinkedHashMap<String, String>()
            if (raw.isNotBlank()) {
                (runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull())?.forEach { (k, v) ->
                    (v as? JsonPrimitive)?.content?.let { map[k] = it }
                }
            }
            map.remove(key)
            map[key] = "$packageName|$versionCode"
            // 只留最近 300 条，避免这个缓存无限长
            while (map.size > 300) map.remove(map.keys.first())
            preferences.put(GithubPreferenceKeys.ManifestCache, buildJsonObject { map.forEach { (k, v) -> put(k, v) } }.toString())
        }
    }

    override val autoRefreshOnOpen: StateFlow<Boolean> = preferences
        .observe(GithubPreferenceKeys.AutoRefreshOnOpen)
        .stateIn(scope, SharingStarted.Eagerly, false)

    override suspend fun setAutoRefreshOnOpen(value: Boolean) {
        preferences.put(GithubPreferenceKeys.AutoRefreshOnOpen, value)
    }

    override suspend fun checkOne(app: GithubTrackedApp): GithubUpdate =
        runCatching { fetchLatest(app) }.getOrElse { GithubUpdate(app, error = describe(it)) }

    override val token: StateFlow<String> = _token.asStateFlow()

    override val githubSearchEnabled: StateFlow<Boolean> = preferences
        .observe(GithubPreferenceKeys.GithubSearchEnabled)
        .stateIn(scope, SharingStarted.Eagerly, true)

    override suspend fun setGithubSearchEnabled(value: Boolean) {
        preferences.put(GithubPreferenceKeys.GithubSearchEnabled, value)
    }

    override suspend fun hasApkRelease(owner: String, repo: String): Result<Boolean> = runCatching {
        // 只看最新一条会误判：带 token 时草稿也在列表里，最新那条可能只是草稿、
        // 或者只挂了源码包；往前多看几条，任一条带 .apk 就算这个仓库确实发 APK。
        val json = requestGet("https://api.github.com/repos/$owner/$repo/releases?per_page=5")
        val result = json.jsonArray
            .mapNotNull { it as? JsonObject }
            .filterNot { it.optBoolean("draft") }
            .any { release ->
                (release["assets"] as? JsonArray)
                    ?.mapNotNull { it as? JsonObject }
                    ?.any { it.optString("name").endsWith(".apk", ignoreCase = true) } == true
            }
        // 查过就记住，下次搜索直接用，不再为同一个仓库重复花额度
        rememberApk(owner, repo, result)
        result
    }

    /** 已知「有没有 apk」的仓库（本次进程内查过的）。 */
    private val apkCache = mutableMapOf<String, Boolean>()

    /**
     * 缓存键统一小写：GitHub 的 owner/repo 大小写不敏感，而这里的来源有两拨——
     * 发现页拿搜索接口的规范大小写，星标/跟踪拿用户输入或 HTML 里的写法。
     * 不归一就会出现同一仓库两种键互相打不中，缓存形同虚设，白烧 60 次/小时的额度。
     */
    private fun rememberApk(owner: String, repo: String, hasApk: Boolean) {
        // 进程内小缓存，攒满就整轮清掉，避免长期运行后无限膨胀
        if (apkCache.size >= APK_CACHE_LIMIT) apkCache.clear()
        apkCache["$owner/$repo".lowercase()] = hasApk
    }

    private fun cachedApk(owner: String, repo: String): Boolean? =
        apkCache["$owner/$repo".lowercase()]

    override val wifiOnly: StateFlow<Boolean> = preferences
        .observe(GithubPreferenceKeys.WifiOnly)
        .stateIn(scope, SharingStarted.Eagerly, false)

    override suspend fun setWifiOnly(value: Boolean) {
        preferences.put(GithubPreferenceKeys.WifiOnly, value)
    }

    override suspend fun rateLimit(): Result<GithubRateLimit> = runCatching {
        val json = requestGet("https://api.github.com/rate_limit")
        val core = json["resources"]?.let { it as? JsonObject }?.get("core") as? JsonObject
            ?: json["rate"] as? JsonObject
        GithubRateLimit(
            limit = core?.optString("limit")?.toIntOrNull() ?: 0,
            remaining = core?.optString("remaining")?.toIntOrNull() ?: 0,
            resetAtMillis = (core?.optString("reset")?.toLongOrNull() ?: 0L) * 1000L,
        )
    }

    override suspend fun searchRepos(query: String, page: Int): Result<List<GithubRepoSummary>> = runCatching {
        val q = query.trim()
        if (q.isBlank()) return@runCatching emptyList()
        val encoded = q.replace(" ", "+")
        val url = "https://api.github.com/search/repositories?q=$encoded&per_page=30&page=$page&sort=stars"
        readRepos(requestGet(url)["items"] as? JsonArray ?: JsonArray(emptyList()))
    }

    override suspend fun userStars(username: String): Result<List<GithubRepoSummary>> = runCatching {
        val raw = username.trim()
        val user = raw.removePrefix("@")
            .substringAfter("github.com/", raw)
            .substringBefore("/")
            .trim()
        if (user.isBlank()) error("请填写 GitHub 用户名")
        fetchAllStarred("users/$user/starred", requireToken = false)
    }

    override suspend fun starredRepos(): Result<List<GithubRepoSummary>> = runCatching {
        if (_token.value.isBlank()) error("需要先在设置里填写 GitHub 令牌")
        // fork 不算星标里的「我的项目」：它们有自己的来源，混进来会和上游重复
        fetchAllStarred("user/starred", requireToken = true).filterNot { it.fork }
    }

    override suspend fun forkedRepos(): Result<List<GithubRepoSummary>> = runCatching {
        if (_token.value.isBlank()) error("需要先在设置里填写 GitHub 令牌")
        // affiliation=owner 拿到自己名下全部仓库（含 fork），再按 fork 标记筛
        fetchAllStarred("user/repos?affiliation=owner&type=owner", requireToken = true)
            .filter { it.fork }
    }

    /**
     * 把星标仓库一页不落地拉完。
     *
     * 以前只发一次 `per_page=50`，star 过 50 个的人导入进来只有前 50 条，
     * 后面的仓库在「软件更新」里永远等不到检测——而且这事没有任何提示，
     * 看起来就像「这个 App 不检查我后面 star 的仓库」。
     *
     * 翻页量按 [STAR_PAGE_SIZE] 判断：这一页返回不满一页才是真的到底。
     *
     * 中途某页超时/限流不整体作废：已经拿到的页照样返回，只是到此为止。
     * 几百个 star 时第 5 页偶尔超时，让前 400 个也跟着白拉一遍才是真难受；
     * 第一页就失败则原样抛出，那说明确实是网络或令牌的问题。
     */
    private suspend fun fetchAllStarred(path: String, requireToken: Boolean): List<GithubRepoSummary> {
        // 第 1 页单独拉：star 不满 100 是最常见的情况，不必多打请求
        val firstItems = fetchStarPage(path, requireToken, 1)
        if (firstItems.size < STAR_PAGE_SIZE) return readRepos(JsonArray(firstItems))
        val all = readRepos(JsonArray(firstItems)).toMutableList()
        var page = 2
        while (page <= MAX_STAR_PAGES) {
            val last = minOf(page + STAR_FETCH_CONCURRENCY - 1, MAX_STAR_PAGES)
            val pages = (page..last).toList()
            // 并发取一批：原来一页一页串行翻，300 个 star 要等三次往返，
            // 加上国内直连 api.github.com 的抖动，导入页经常十几秒没有任何反馈
            val results = coroutineScope {
                pages.map { p -> async { runCatching { fetchStarPage(path, requireToken, p) } } }.awaitAll()
            }
            var reachedEnd = false
            for (result in results) {
                val items = result.getOrNull()
                // 中途某页超时/限流不整体作废：已经拿到的页照样返回（同旧逻辑）
                if (items == null) {
                    reachedEnd = true
                    break
                }
                all += readRepos(JsonArray(items))
                // 用「原始条目数」判断有没有下一页：readRepos 会丢掉字段不全的条目
                if (items.size < STAR_PAGE_SIZE) {
                    reachedEnd = true
                    break
                }
            }
            if (reachedEnd) break
            page = last + 1
        }
        return all
    }

    private suspend fun fetchStarPage(
        path: String,
        requireToken: Boolean,
        page: Int,
    ): List<kotlinx.serialization.json.JsonElement> {
        // path 可能自带查询（user/repos?affiliation=owner），此时要接 & 而不是再开一个 ?
        val sep = if (path.contains('?')) '&' else '?'
        val response = client.get(
            "https://api.github.com/$path${sep}per_page=$STAR_PAGE_SIZE&sort=updated&page=$page",
        ) {
            header(HttpHeaders.Accept, "application/vnd.github+json")
            header(HttpHeaders.UserAgent, "AppMarket")
            if (_token.value.isNotBlank()) {
                header(HttpHeaders.Authorization, "Bearer ${_token.value}")
            } else if (requireToken) {
                error("需要先在设置里填写 GitHub 令牌")
            }
            header("X-GitHub-Api-Version", "2022-11-28")
        }
        if (response.status.value !in 200..299) error(describeHttpError(response.status.value))
        return json.parseToJsonElement(response.bodyAsText()).jsonArray.toList()
    }

    /**
     * 星标列表页只有 HTML 可读（REST 没有「读别人的列表」的接口）。
     *
     * 和 G-Update 一样按 `href="/owner/repo"` 抓，过滤 github 自己的保留路径，翻页看
     * `rel="next"`，最多 10 页 —— 再多也不是「顺手导入」的量级了。
     */
    override suspend fun starListRepos(owner: String, slug: String): Result<List<GithubRepoSummary>> = runCatching {
        if (owner.isBlank() || slug.isBlank()) error("请粘贴星标列表链接（/stars/用户/lists/分类）")
        val found = LinkedHashMap<String, GithubRepoSummary>()
        var page = 1
        var more = true
        while (page <= 10 && more) {
            val response = client.get("https://github.com/stars/$owner/lists/$slug?page=$page") {
                header(HttpHeaders.UserAgent, "Mozilla/5.0 AppMarket")
                if (_token.value.isNotBlank()) header(HttpHeaders.Authorization, "Bearer ${_token.value}")
            }
            if (response.status.value == 404) error("列表不存在或不是公开列表（404）")
            if (response.status.value !in 200..299) error(describeHttpError(response.status.value))
            val body = response.bodyAsText()
            val before = found.size
            REPO_HREF.findAll(body).forEach { match ->
                val pair = repoPathOf(match.groupValues[1]) ?: return@forEach
                val (o, r) = pair
                val key = "$o/$r".lowercase()
                if (key !in found) {
                    found[key] = GithubRepoSummary(
                        owner = o,
                        name = r,
                        description = "",
                        language = "",
                        updatedAt = "",
                        hasApk = cachedApk(o, r) ?: false,
                    )
                }
            }
            more = found.size > before && NEXT_PAGE.containsMatchIn(body)
            page++
        }
        found.values.toList()
    }

    override suspend fun latestApkAsset(owner: String, repo: String): Result<GithubApkAsset?> = runCatching {
        val obj = runCatching { requestGet("https://api.github.com/repos/$owner/$repo/releases/latest") }
            .getOrNull() ?: return@runCatching null
        val tag = obj.optString("tag_name")
        val assets = (obj["assets"] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
        var best: GithubApkAsset? = null
        var bestRank = Long.MAX_VALUE
        assets.forEach { asset ->
            val name = asset.optString("name")
            if (!name.endsWith(".apk", ignoreCase = true)) return@forEach
            val size = asset.optString("size").toLongOrNull() ?: 0L
            val lower = name.lowercase()
            // 同一版本里优先带全部 ABI 的主包，armeabi / x86 分包排后面
            val otherAbi = lower.contains("armeabi") || lower.contains("x86") || lower.contains("universal")
            val rank = (if (otherAbi) 1L shl 40 else 0L) + size
            if (rank < bestRank) {
                bestRank = rank
                best = GithubApkAsset(
                    tag = tag,
                    name = name,
                    url = asset.optString("browser_download_url"),
                    id = asset.optString("id").toLongOrNull() ?: 0L,
                    size = size,
                )
            }
        }
        best
    }

    override val starIgnored: StateFlow<Set<String>> = preferences
        .observe(GithubPreferenceKeys.StarIgnored)
        .map { raw ->
            if (raw.isNullOrBlank()) {
                emptySet()
            } else {
                runCatching {
                    json.parseToJsonElement(raw).jsonArray
                        .mapNotNull { (it as? JsonPrimitive)?.content?.takeIf { v -> v.isNotBlank() }?.lowercase() }
                        .toSet()
                }.getOrDefault(emptySet())
            }
        }
        .stateIn(scope, SharingStarted.Eagerly, emptySet())

    override val groups: StateFlow<List<GithubGroup>> = preferences
        .observe(GithubPreferenceKeys.Groups)
        .map { raw -> decodeGroups(raw) }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    override suspend fun createGroup(name: String): String {
        val clean = name.trim().ifBlank { "分组" }
        val id = "g" + kotlin.random.Random.nextLong(1_000_000_000L, 9_999_999_999L)
        mutateGroups { it + GithubGroup(id = id, name = clean) }
        return id
    }

    override suspend fun renameGroup(id: String, name: String) {
        val clean = name.trim()
        if (clean.isBlank()) return
        mutateGroups { list -> list.map { if (it.id == id) it.copy(name = clean) else it } }
    }

    override suspend fun deleteGroup(id: String) {
        mutateGroups { list -> list.filterNot { it.id == id } }
    }

    override suspend fun addToGroup(id: String, fullName: String) {
        val key = fullName.trim().lowercase()
        if (key.isBlank() || !key.contains('/')) return
        mutateGroups { list ->
            list.map { group ->
                if (group.id != id || key in group.keys) group else group.copy(keys = group.keys + key)
            }
        }
    }

    override suspend fun removeFromGroup(id: String, fullName: String) {
        val key = fullName.trim().lowercase()
        mutateGroups { list ->
            list.map { group ->
                if (group.id != id) group else group.copy(keys = group.keys.filterNot { it == key })
            }
        }
    }

    override suspend fun replaceGroups(list: List<GithubGroup>) {
        mutateGroups { list }
    }

    override suspend fun reorderGroup(id: String, keys: List<String>) {
        val cleaned = keys
            .map { it.trim().lowercase() }
            .filter { it.isNotBlank() && it.contains('/') }
            .distinct()
        mutateGroups { list -> list.map { if (it.id == id) it.copy(keys = cleaned) else it } }
    }

    override suspend fun moveGroupMember(fromId: String, toId: String, fullName: String) {
        val key = fullName.trim().lowercase()
        if (key.isBlank() || !key.contains('/') || fromId == toId) return
        mutateGroups { list ->
            if (list.none { it.id == toId }) return@mutateGroups list
            list.map { group ->
                when (group.id) {
                    fromId -> group.copy(keys = group.keys.filterNot { it == key })
                    toId -> if (key in group.keys) group else group.copy(keys = group.keys + key)
                    else -> group
                }
            }
        }
    }

    /** 串行地读最新值 → 改 → 落盘，避免并发写入互相覆盖。 */
    private suspend fun mutateGroups(block: (List<GithubGroup>) -> List<GithubGroup>) {
        groupsWriteLock.withLock {
            val current = decodeGroups(preferences.read(GithubPreferenceKeys.Groups))
            persistGroups(block(current))
        }
    }

    private suspend fun persistGroups(list: List<GithubGroup>) {
        val payload = buildJsonArray {
            list.forEach { group ->
                add(
                    buildJsonObject {
                        put("id", group.id)
                        put("name", group.name)
                        put("keys", buildJsonArray { group.keys.forEach { add(JsonPrimitive(it)) } })
                    },
                )
            }
        }
        preferences.put(GithubPreferenceKeys.Groups, payload.toString())
    }

    private fun decodeGroups(raw: String?): List<GithubGroup> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            json.parseToJsonElement(raw).jsonArray.mapNotNull { element ->
                val obj = element as? JsonObject ?: return@mapNotNull null
                val id = obj.optString("id").ifBlank { return@mapNotNull null }
                GithubGroup(
                    id = id,
                    name = obj.optString("name").ifBlank { id },
                    keys = (obj["keys"] as? JsonArray)?.mapNotNull {
                        (it as? JsonPrimitive)?.content?.takeIf { k -> k.isNotBlank() }?.lowercase()
                    }.orEmpty(),
                )
            }
        }.getOrDefault(emptyList())
    }

    override suspend fun ignoreStar(fullName: String) {
        val key = fullName.trim().lowercase()
        if (key.isBlank()) return
        val next = starIgnored.value + key
        preferences.put(
            GithubPreferenceKeys.StarIgnored,
            buildJsonArray { next.forEach { add(JsonPrimitive(it)) } }.toString(),
        )
    }

    override suspend fun unignoreStar(fullName: String) {
        val key = fullName.trim().lowercase()
        if (key.isBlank()) return
        // 仓库名空间不区分大小写：历史条目可能以别的大小写存着，按忽略大小写摘掉，
        // 否则大小写不一致时摘不掉，已忽略的仓库恢复后又被打回忽略态。
        val next = starIgnored.value.filterNot { it.equals(key, ignoreCase = true) }
        if (next.size == starIgnored.value.size) return
        preferences.put(
            GithubPreferenceKeys.StarIgnored,
            buildJsonArray { next.forEach { add(JsonPrimitive(it)) } }.toString(),
        )
    }

    override suspend fun restoreStarIgnores() {
        preferences.put(GithubPreferenceKeys.StarIgnored, "[]")
    }

    private fun readRepos(array: JsonArray): List<GithubRepoSummary> = array.mapNotNull { element ->
        val obj = element as? JsonObject ?: return@mapNotNull null
        val ownerObj = obj["owner"] as? JsonObject
        val owner = ownerObj?.optString("login").orEmpty()
        val name = obj.optString("name")
        if (owner.isBlank() || name.isBlank()) return@mapNotNull null
        val description = obj.optString("description")
        val language = obj.optString("language")
        val updatedAt = obj.optString("updated_at").take(10)
        val archived = obj.optString("archived").toBooleanStrictOrNull() ?: false
        val stars = obj.optString("stargazers_count").toIntOrNull() ?: 0
        val hasApk = cachedApk(owner, name) ?: false
        val updatedRecent = isUpdatedRecent(updatedAt)
        val topics = (obj["topics"] as? JsonArray)
            ?.mapNotNull { (it as? JsonPrimitive)?.content?.trim()?.takeIf { t -> t.isNotEmpty() } }
            .orEmpty()
        GithubRepoSummary(
            owner = owner,
            name = name,
            description = description,
            stars = stars,
            language = language,
            updatedAt = updatedAt,
            archived = archived,
            hasApk = hasApk,
            updatedRecent = updatedRecent,
            appScore = StarClassifier.score(
                name = name,
                description = description,
                language = language,
                hasApk = hasApk,
                updatedRecent = updatedRecent,
                archived = archived,
                stars = stars,
            ),
            topics = topics,
            fork = obj.optString("fork").toBooleanStrictOrNull() ?: false,
        )
    }

    /** updated_at 是 `yyyy-MM-dd`；解析不出来就当作不是最近更新，只影响筛选，不影响展示。 */
    private fun isUpdatedRecent(updatedAt: String): Boolean {
        if (updatedAt.length < 10) return false
        val instant = runCatching { Instant.parse("${updatedAt.take(10)}T00:00:00Z") }.getOrNull() ?: return false
        return instant >= Clock.System.now() - 30.days
    }

    override suspend fun markChecked() {
        preferences.put(GithubPreferenceKeys.LastCheck, Clock.System.now().toEpochMilliseconds().toString())
    }

    override fun parseRepoUrl(raw: String): Pair<String, String>? {
        val cleaned = raw.trim()
            .removePrefix("https://").removePrefix("http://")
            .removePrefix("www.")
            .removePrefix("github.com/")
            .removeSuffix("/")
            .removeSuffix(".git")
        val parts = cleaned.split('/').filter { it.isNotBlank() }
        if (parts.size < 2) return null
        return parts[0] to parts[1]
    }

    /** 列表页里 `href="/owner/repo"` 这形态的链接。 */
    private fun repoPathOf(href: String): Pair<String, String>? {
        var path = href
        val scheme = path.indexOf("://")
        if (scheme >= 0) {
            val slash = path.indexOf('/', scheme + 3)
            if (slash < 0) return null
            path = path.substring(slash)
        }
        if (!path.startsWith("/")) return null
        val clean = path.substring(1).substringBefore('?').substringBefore('#')
        val parts = clean.split('/').filter { it.isNotEmpty() }
        if (parts.size < 2) return null
        val owner = parts[0]
        val repo = parts[1]
        if (owner.lowercase() in RESERVED_PATH || !OWNER_PATTERN.matches(owner)) return null
        if (!REPO_NAME_PATTERN.matches(repo)) return null
        return owner to repo
    }

    /** 带令牌的 GET，返回解析后的 JSON 对象；非 2xx 抛出 GitHub 原文。 */
    private suspend fun requestGet(url: String): JsonObject {
        val response = client.get(url) {
            header(HttpHeaders.Accept, "application/vnd.github+json")
            header(HttpHeaders.UserAgent, "AppMarket")
            if (_token.value.isNotBlank()) header(HttpHeaders.Authorization, "Bearer ${_token.value}")
            header("X-GitHub-Api-Version", "2022-11-28")
        }
        if (response.status.value !in 200..299) error(describeHttpError(response.status.value))
        return json.parseToJsonElement(response.bodyAsText()).jsonObject
    }

    /**
     * HTTP 失败统一编码，与 Fork 页共用同一套翻译。
     *
     * 以前这里直接拼中文，英文界面会蹦出中文；现在只给编码，界面负责翻译。
     */
    private fun describeHttpError(code: Int): String = when (code) {
        401 -> CheckFailure.format(CheckFailure.AUTH, "401")
        403 -> CheckFailure.format(CheckFailure.RATE_LIMIT, "403")
        404 -> CheckFailure.format(CheckFailure.NOT_FOUND, "404")
        else -> CheckFailure.format(CheckFailure.UNKNOWN, "HTTP $code")
    }

    private suspend fun fetchLatest(app: GithubTrackedApp): GithubUpdate {
        // 不偏好预发布时只需要最新稳定版：/releases/latest 只返回一个对象，
        // 比拉 10 条 Release（每条都带完整正文）小一个数量级。
        if (!app.preferPrerelease) {
            fetchLatestStable(app)?.let { return it }
        }
        return fetchReleaseList(app)
    }

    /** 单条最新稳定版；仓库没有任何正式发布时返回 null，由调用方回落到列表接口。 */
    private suspend fun fetchLatestStable(app: GithubTrackedApp): GithubUpdate? = coroutineScope {
        val url = "https://api.github.com/repos/${app.owner}/${app.repo}/releases/latest"
        val cached = cachedEntry(app.key)
        val runDeferred = async { if (app.checkActions) fetchRun(app) else null }
        val response = client.get(url) {
            header(HttpHeaders.Accept, "application/vnd.github+json")
            header(HttpHeaders.UserAgent, "AppMarket")
            if (_token.value.isNotBlank()) header(HttpHeaders.Authorization, "Bearer ${_token.value}")
            cached?.first?.takeIf { it.isNotBlank() }?.let { header(HttpHeaders.IfNoneMatch, it) }
        }
        val run = runDeferred.await()
        if (response.status.value == 304 && cached != null) {
            // 304 只说明 Release 没变，Actions 的 run 可能刚变：这里要把它并进去，
            // 否则重新打包过的仓库一直显示上一次的构建时间和链接。
            val reused = cached.second
            return@coroutineScope (if (app.checkActions) reused.withLatestRun(run) else reused)
                .copy(app = app.copy(ignoredTag = ignoredTagOf(app)))
        }
        when (response.status.value) {
            404 -> return@coroutineScope null
            403, 429 -> return@coroutineScope GithubUpdate(app, error = CheckFailure.format(CheckFailure.RATE_LIMIT, ""))
        }
        if (response.status.value !in 200..299) {
            return@coroutineScope GithubUpdate(app, error = describeHttpError(response.status.value))
        }
        val picked = json.parseToJsonElement(response.bodyAsText()).jsonObject
        if (picked.optBoolean("draft")) return@coroutineScope null
        val latest = decodeRelease(app, picked)
        response.headers[HttpHeaders.ETag]?.let { putCachedEntry(app.key, it, latest) }
        val resolved = if (app.checkActions) latest.withLatestRun(run) else latest
        resolved.copy(app = app.copy(ignoredTag = ignoredTagOf(app)))
    }

    /** 列表接口：偏好预发布、或者仓库只有预发布时才走这条。 */
    private suspend fun fetchReleaseList(app: GithubTrackedApp): GithubUpdate = coroutineScope {
        val url = "https://api.github.com/repos/${app.owner}/${app.repo}/releases?per_page=10"
        val cached = cachedEntry(app.key)
        // Actions 构建与 Release 互不依赖，一起发出去，别串着等
        val runDeferred = async { if (app.checkActions) fetchRun(app) else null }
        val response = client.get(url) {
            header(HttpHeaders.Accept, "application/vnd.github+json")
            header(HttpHeaders.UserAgent, "AppMarket")
            if (_token.value.isNotBlank()) header(HttpHeaders.Authorization, "Bearer ${_token.value}")
            cached?.first?.takeIf { it.isNotBlank() }?.let { header(HttpHeaders.IfNoneMatch, it) }
        }
        val run = runDeferred.await()
        if (response.status.value == 304 && cached != null) {
            // 同上：Release 列表没变，也要把这次的 Actions run 合并进来
            val reused = cached.second
            return@coroutineScope (if (app.checkActions) reused.withLatestRun(run) else reused)
                .copy(app = app.copy(ignoredTag = ignoredTagOf(app)))
        }
        when (response.status.value) {
            404 -> return@coroutineScope GithubUpdate(app, error = CheckFailure.format(CheckFailure.NOT_FOUND, ""))
            403, 429 -> return@coroutineScope GithubUpdate(app, error = CheckFailure.format(CheckFailure.RATE_LIMIT, ""))
        }
        if (response.status.value !in 200..299) {
            return@coroutineScope GithubUpdate(app, error = describeHttpError(response.status.value))
        }
        val usable = json.parseToJsonElement(response.bodyAsText()).jsonArray
            .mapNotNull { it as? JsonObject }
            .filterNot { it.optBoolean("draft") }
        if (usable.isEmpty()) return@coroutineScope GithubUpdate(app)

        val stable = usable.firstOrNull { !it.optBoolean("prerelease") }
        val pre = usable.firstOrNull { it.optBoolean("prerelease") }
        val picked = when {
            app.preferPrerelease -> pre ?: stable
            else -> stable ?: usable.first()
        } ?: return@coroutineScope GithubUpdate(app)

        val latest = decodeRelease(app, picked)
        response.headers[HttpHeaders.ETag]?.let { putCachedEntry(app.key, it, latest) }
        val resolved = if (app.checkActions) latest.withLatestRun(run) else latest
        // 忽略记录可能来自别的入口（发现页 / 换过包名），以仓库维度记下的 tag 为准
        resolved.copy(app = app.copy(ignoredTag = ignoredTagOf(app)))
    }

    private fun decodeRelease(app: GithubTrackedApp, picked: JsonObject) = GithubUpdate(
        app = app,
        tag = picked.optString("tag_name"),
        releaseUrl = picked.optString("html_url"),
        publishedAt = picked.optString("published_at").take(10),
        notes = picked.optString("body").trim(),
        prerelease = picked.optBoolean("prerelease"),
        assets = readAssets(picked["assets"] as? JsonArray),
    )

    /** 最新一次 Actions 构建；失败不影响 Release 结果。 */
    private suspend fun fetchRun(app: GithubTrackedApp): GithubUpdate? = runCatching {
        val url = "https://api.github.com/repos/${app.owner}/${app.repo}/actions/runs?per_page=1"
        val response = client.get(url) {
            header(HttpHeaders.Accept, "application/vnd.github+json")
            header(HttpHeaders.UserAgent, "AppMarket")
            if (_token.value.isNotBlank()) header(HttpHeaders.Authorization, "Bearer ${_token.value}")
        }
        if (response.status.value !in 200..299) return@runCatching null
        val run = json.parseToJsonElement(response.bodyAsText()).jsonObject["workflow_runs"]
            ?.jsonArray?.firstOrNull() as? JsonObject ?: return@runCatching null
        GithubUpdate(
            app = app,
            runId = run["id"]?.jsonPrimitive?.longOrNull ?: 0L,
            runUrl = run.optString("html_url"),
            runDate = run.optString("created_at").take(10),
            runBranch = run.optString("head_branch"),
        )
    }.getOrNull()

    private fun GithubUpdate.withLatestRun(run: GithubUpdate?): GithubUpdate {
        if (run == null) return this
        return copy(
            runId = run.runId,
            runUrl = run.runUrl,
            runDate = run.runDate,
            runBranch = run.runBranch,
        )
    }

    private fun readAssets(array: JsonArray?): List<GithubAsset> {
        if (array == null) return emptyList()
        return array.mapNotNull { it as? JsonObject }.mapNotNull { entry ->
            val name = entry.optString("name")
            val url = entry.optString("browser_download_url")
            if (name.isBlank() || url.isBlank()) return@mapNotNull null
            // 这里以前有个「有 arm64 就把 armeabi / x86 全丢掉」的硬过滤，和图省事挑 arm64：
            // 它先于调用方执行，等 [bestInstallableApk] 拿到列表时 32 位设备的包已经没了，
            // 于是 armeabi-v7a / x86_64 设备只能下到 arm64 包，装的时候报
            // INSTALL_FAILED_NO_MATCHING_ABIS。架构合不合由按设备 ABI 打分的选择器决定，
            // 这里只做字段解析。
            GithubAsset(
                name = name,
                url = url,
                size = entry["size"]?.jsonPrimitive?.longOrNull ?: 0L,
                id = entry["id"]?.jsonPrimitive?.longOrNull ?: 0L,
                digest = apiDigest(entry.optString("digest")),
            )
        }
    }

    /** API 的 digest 形如 `sha256:abc…`；只认 sha256，其它算法或空值一律当没有。 */
    private fun apiDigest(raw: String): String {
        val value = raw.trim()
        if (value.isEmpty()) return ""
        if (!value.startsWith("sha256:", ignoreCase = true)) return ""
        val hex = value.substringAfter(':').trim().lowercase()
        return hex.takeIf { it.length == 64 && it.all { ch -> ch in "0123456789abcdef" } }.orEmpty()
    }

    /**
     * 异常归成一句话：DNS / 连不上 / 超时 分别说，别把原始英文异常直接甩到卡片上。
     * 按类名匹配而不是 import，JDK / OkHttp / Ktor 三套异常都能覆盖。
     */
    private fun describe(error: Throwable): String {
        var cause: Throwable? = error
        var depth = 0
        while (cause != null && depth < 8) {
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
        return error.message?.take(120)?.takeIf { it.isNotBlank() }?.let { "unknown|$it" } ?: "unknown"
    }

    private suspend fun persist(list: List<GithubTrackedApp>) {
        _tracked.value = list
        val payload = buildJsonArray {
            list.forEach { app ->
                add(
                    buildJsonObject {
                        put("owner", app.owner)
                        put("repo", app.repo)
                        put("packageName", app.packageName)
                        put("label", app.label)
                        put("preferPrerelease", app.preferPrerelease)
                        put("ignoredTag", app.ignoredTag)
                        put("checkActions", app.checkActions)
                    },
                )
            }
        }
        preferences.put(GithubPreferenceKeys.Tracked, payload.toString())
    }

    private fun parseTracked(raw: String?): List<GithubTrackedApp> {
        if (raw.isNullOrBlank()) return emptyList()
        val array = runCatching { json.parseToJsonElement(raw).jsonArray }.getOrNull() ?: return emptyList()
        return array.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val owner = obj.optString("owner")
            val repo = obj.optString("repo")
            val packageName = obj.optString("packageName")
            // 包名可以待定：从星标列表导入时先只记仓库，检测/验证时再补
            if (owner.isBlank() || repo.isBlank()) return@mapNotNull null
            GithubTrackedApp(
                owner = owner,
                repo = repo,
                packageName = packageName,
                label = obj.optString("label").ifBlank { repo },
                preferPrerelease = obj["preferPrerelease"]?.jsonPrimitive?.booleanOrNull ?: false,
                ignoredTag = obj.optString("ignoredTag"),
                checkActions = obj["checkActions"]?.jsonPrimitive?.booleanOrNull ?: false,
            )
        }
    }

    private companion object {
        val REPO_HREF = Regex("href=[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE)
        val NEXT_PAGE = Regex("rel=[\"']next[\"']", RegexOption.IGNORE_CASE)
        val OWNER_PATTERN = Regex("[A-Za-z0-9](?:[A-Za-z0-9-]{0,37}[A-Za-z0-9])?")
        val REPO_NAME_PATTERN = Regex("[A-Za-z0-9_.-]+")

        /** github.com 下这些路径不是用户，抓列表页时要把它们的链接丢掉。 */
        val RESERVED_PATH = setOf(
            "about", "apps", "collections", "contact", "events", "explore", "features",
            "github", "marketplace", "new", "notifications", "organizations", "pricing",
            "settings", "sponsors", "topics", "trending", "login", "join", "repos",
            "stars", "users", "orgs", "site", "security", "enterprise", "readme", "search",
            "team", "customer-stories", "solutions", "dashboard", "account", "codespaces",
        )
    }
}

/**
 * JSON 取值的三件套。
 *
 * 放在文件级（而不是仓库类的成员）是因为缓存编解码 [GithubUpdateCacheCodec] 也要用——
 * 编解码独立成对象后，两边取字段的方式保持一致，少一类「一边读了、另一边没读」的偏差。
 */
private fun JsonObject.optString(name: String): String =
    (this[name] as? JsonPrimitive)?.content.orEmpty()

private fun JsonObject.optBoolean(name: String): Boolean =
    (this[name] as? JsonPrimitive)?.booleanOrNull ?: false

private fun JsonObject.optLong(name: String): Long =
    (this[name] as? JsonPrimitive)?.longOrNull ?: 0L

/**
 * 「上次检测结果」的 JSON 编解码。
 *
 * 抽出来单放，是因为编码和解码是最容易只改一半的一对：以前 assets 只写 name/url/size/id，
 * 解码也不读 digest，于是重启后从缓存行点「下载」拿到的 checksum 永远是空串——SHA-256 校验
 * 静默失效，而且没人会察觉（下载照样能成功，只是不验）。两半放在一起 + 单测往返一趟，
 * 以后加字段就不会再漏。
 */
internal object GithubUpdateCacheCodec {

    /** 只缓存展示和下载要用的字段：正文(notes)可能很长，截断到 4KB 够详情页展示。 */
    fun encode(items: List<GithubUpdate>): String = buildJsonArray {
        items.forEach { item ->
            add(
                buildJsonObject {
                    put("app", encodeApp(item.app))
                    put("tag", item.tag)
                    put("releaseUrl", item.releaseUrl)
                    put("publishedAt", item.publishedAt)
                    put("notes", item.notes.take(4000))
                    put("prerelease", item.prerelease)
                    put(
                        "assets",
                        buildJsonArray {
                            item.assets.forEach { asset ->
                                add(
                                    buildJsonObject {
                                        put("name", asset.name)
                                        put("url", asset.url)
                                        put("size", asset.size)
                                        put("id", asset.id)
                                        // 校验和：下载时当 checksum 用，漏了就等于不校验
                                        put("digest", asset.digest)
                                    },
                                )
                            }
                        },
                    )
                    item.error?.let { put("error", it) }
                    put("runId", item.runId)
                    put("runUrl", item.runUrl)
                    put("runDate", item.runDate)
                    put("runBranch", item.runBranch)
                    put("installedVersion", item.installedVersion)
                    put("installedVersionCode", item.installedVersionCode)
                    put("remotePackage", item.remotePackage)
                    put("remoteVersionCode", item.remoteVersionCode)
                },
            )
        }
    }.toString()

    fun decode(json: Json, raw: String): List<GithubUpdate> =
        json.parseToJsonElement(raw).jsonArray.mapNotNull { decodeOne(it) }

    fun decodeOne(element: JsonElement): GithubUpdate? {
        val obj = element as? JsonObject ?: return null
        val appObj = obj["app"] as? JsonObject ?: return null
        val owner = appObj.optString("owner")
        val repo = appObj.optString("repo")
        if (owner.isBlank() || repo.isBlank()) return null
        val packageName = appObj.optString("packageName")
        val app = GithubTrackedApp(
            owner = owner,
            repo = repo,
            packageName = packageName,
            label = appObj.optString("label").ifBlank { repo },
            preferPrerelease = appObj.optBoolean("preferPrerelease"),
            ignoredTag = appObj.optString("ignoredTag"),
            checkActions = appObj.optBoolean("checkActions"),
        )
        val assets = (obj["assets"] as? JsonArray)?.mapNotNull { assetElement ->
            val entry = assetElement as? JsonObject ?: return@mapNotNull null
            val name = entry.optString("name")
            val url = entry.optString("url")
            if (name.isBlank() || url.isBlank()) return@mapNotNull null
            GithubAsset(
                name = name,
                url = url,
                size = entry.optLong("size"),
                id = entry.optLong("id"),
                digest = sha256Hex(entry.optString("digest")),
            )
        }.orEmpty()
        return GithubUpdate(
            app = app,
            tag = obj.optString("tag"),
            releaseUrl = obj.optString("releaseUrl"),
            publishedAt = obj.optString("publishedAt"),
            notes = obj.optString("notes"),
            prerelease = obj.optBoolean("prerelease"),
            assets = assets,
            error = obj.optString("error").takeIf { it.isNotBlank() },
            runId = obj.optLong("runId"),
            runUrl = obj.optString("runUrl"),
            runDate = obj.optString("runDate"),
            runBranch = obj.optString("runBranch"),
            installedVersion = obj.optString("installedVersion"),
            installedVersionCode = obj.optLong("installedVersionCode"),
            remotePackage = obj.optString("remotePackage"),
            remoteVersionCode = obj.optLong("remoteVersionCode"),
        )
    }

    private fun encodeApp(app: GithubTrackedApp): JsonObject = buildJsonObject {
        put("owner", app.owner)
        put("repo", app.repo)
        put("packageName", app.packageName)
        put("label", app.label)
        put("preferPrerelease", app.preferPrerelease)
        put("ignoredTag", app.ignoredTag)
        put("checkActions", app.checkActions)
    }

    /** 缓存里存的是裸 hex；只认 64 位 sha256，其它长度/字符一律当没有。 */
    private fun sha256Hex(raw: String): String {
        val value = raw.trim().lowercase()
        return value.takeIf { it.length == 64 && it.all { ch -> ch in "0123456789abcdef" } }.orEmpty()
    }
}
