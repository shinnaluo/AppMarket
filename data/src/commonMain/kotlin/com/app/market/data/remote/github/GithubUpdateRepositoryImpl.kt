package com.app.market.data.remote.github

import com.app.market.data.local.PreferencesDataSource
import com.app.market.data.local.preferences.GithubPreferenceKeys
import com.app.market.domain.model.github.GithubAsset
import com.app.market.domain.model.github.GithubTrackedApp
import com.app.market.domain.model.github.GithubUpdate
import com.app.market.domain.repository.GithubUpdateRepository
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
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
internal class GithubUpdateRepositoryImpl(
    private val client: HttpClient,
    private val preferences: PreferencesDataSource,
    private val json: Json,
    scope: CoroutineScope,
) : GithubUpdateRepository {

    private val _tracked = MutableStateFlow<List<GithubTrackedApp>>(emptyList())
    private val _token = MutableStateFlow("")

    override val tracked: StateFlow<List<GithubTrackedApp>> = _tracked.asStateFlow()

    init {
        scope.launch {
            preferences.observe(GithubPreferenceKeys.Token).collect { _token.value = it.orEmpty() }
        }
        scope.launch {
            preferences.observe(GithubPreferenceKeys.Tracked).collect { raw ->
                _tracked.value = parseTracked(raw)
            }
        }
    }

    override suspend fun add(owner: String, repo: String, packageName: String, label: String): Boolean {
        val key = "$owner/$repo#$packageName"
        if (owner.isBlank() || repo.isBlank() || packageName.isBlank()) return false
        if (_tracked.value.any { it.key == key }) return false
        val next = _tracked.value + GithubTrackedApp(
            owner = owner,
            repo = repo,
            packageName = packageName,
            label = label.ifBlank { repo },
        )
        persist(next)
        return true
    }

    override suspend fun remove(key: String) {
        persist(_tracked.value.filterNot { it.key == key })
    }

    override suspend fun setPreferPrerelease(key: String, value: Boolean) {
        persist(_tracked.value.map { if (it.key == key) it.copy(preferPrerelease = value) else it })
    }

    override suspend fun setCheckActions(key: String, value: Boolean) {
        persist(_tracked.value.map { if (it.key == key) it.copy(checkActions = value) else it })
    }

    override suspend fun ignoreTag(key: String, tag: String) {
        persist(_tracked.value.map { if (it.key == key) it.copy(ignoredTag = tag) else it })
    }

    override suspend fun checkAll(): List<GithubUpdate> =
        _tracked.value.map { app -> runCatching { fetchLatest(app) }.getOrElse { GithubUpdate(app, error = describe(it)) } }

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

    private suspend fun fetchLatest(app: GithubTrackedApp): GithubUpdate {
        val url = "https://api.github.com/repos/${app.owner}/${app.repo}/releases?per_page=10"
        val response = client.get(url) {
            header(HttpHeaders.Accept, "application/vnd.github+json")
            header(HttpHeaders.UserAgent, "AppMarket")
            if (_token.value.isNotBlank()) header(HttpHeaders.Authorization, "Bearer ${_token.value}")
        }
        when (response.status.value) {
            404 -> return GithubUpdate(app, error = "仓库不存在或没有发布 Release")
            403, 429 -> return GithubUpdate(app, error = "GitHub 接口限流，稍后再试")
        }
        if (response.status.value !in 200..299) {
            return GithubUpdate(app, error = "HTTP ${response.status.value}")
        }
        val releases = json.parseToJsonElement(response.bodyAsText()).jsonArray
        val usable = releases.mapNotNull { it as? JsonObject }
            .filterNot { it.optBoolean("draft") }
        if (usable.isEmpty()) return GithubUpdate(app)

        val stable = usable.firstOrNull { !it.optBoolean("prerelease") }
        val pre = usable.firstOrNull { it.optBoolean("prerelease") }
        val picked = when {
            app.preferPrerelease -> pre ?: stable
            else -> stable ?: usable.first()
        } ?: return GithubUpdate(app)

        val latest = GithubUpdate(
            app = app,
            tag = picked.optString("tag_name"),
            releaseUrl = picked.optString("html_url"),
            publishedAt = picked.optString("published_at").take(10),
            notes = picked.optString("body").trim(),
            prerelease = picked.optBoolean("prerelease"),
            assets = readAssets(picked["assets"] as? JsonArray),
        )
        return if (app.checkActions) latest.withLatestRun(fetchRun(app)) else latest
    }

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
        val entries = array.mapNotNull { it as? JsonObject }
        val hasArm64 = entries.any { it.optString("name").contains("arm64-v8a") }
        return entries.mapNotNull { entry ->
            val name = entry.optString("name")
            val url = entry.optString("browser_download_url")
            if (name.isBlank() || url.isBlank()) return@mapNotNull null
            val lower = name.lowercase()
            val otherAbi = lower.contains("armeabi") || lower.contains("x86_64") || lower.contains("x86")
            if (hasArm64 && otherAbi) return@mapNotNull null
            GithubAsset(
                name = name,
                url = url,
                size = entry["size"]?.jsonPrimitive?.longOrNull ?: 0L,
            )
        }
    }

    private fun describe(error: Throwable): String = error.message?.take(120) ?: "检查失败"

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
            if (owner.isBlank() || repo.isBlank() || packageName.isBlank()) return@mapNotNull null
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

    private fun JsonObject.optString(name: String): String =
        (this[name] as? JsonPrimitive)?.content.orEmpty()

    private fun JsonObject.optBoolean(name: String): Boolean =
        (this[name] as? JsonPrimitive)?.booleanOrNull ?: false
}
