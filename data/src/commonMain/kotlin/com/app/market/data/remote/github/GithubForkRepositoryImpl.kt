package com.app.market.data.remote.github

import com.app.market.data.local.PreferencesDataSource
import com.app.market.data.local.preferences.GithubPreferenceKeys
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
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import io.ktor.http.contentType
import io.ktor.http.ContentType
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
internal class GithubForkRepositoryImpl(
    private val client: HttpClient,
    private val preferences: PreferencesDataSource,
    private val json: Json,
    scope: CoroutineScope,
) : GithubForkRepository {

    private data class ForkHead(
        val owner: String,
        val name: String,
        val parentOwner: String,
        val parentName: String,
        val branch: String,
        val parentBranch: String,
    )

    private val _token = MutableStateFlow("")
    override val token: StateFlow<String> = _token.asStateFlow()

    init {
        scope.launch {
            preferences.observe(GithubPreferenceKeys.Token).collect { _token.value = it.orEmpty() }
        }
    }

    override suspend fun setToken(value: String) {
        preferences.put(GithubPreferenceKeys.Token, value.trim())
    }

    override suspend fun forks(): Result<List<GithubFork>> = runCatching {
        if (_token.value.isBlank()) error("需要先填写 GitHub 令牌（至少 repo 权限）")
        // 列表接口不返回 parent，只能按名字再取一次仓库详情拿到上游。
        val heads = getJsonArray("https://api.github.com/user/repos?per_page=100&affiliation=owner&sort=updated")
            .mapNotNull { it as? JsonObject }
            .filter { it.optBoolean("fork") }
            .take(20)
            .mapNotNull { repo -> runCatching { forkHeadOf(repo) }.getOrNull() }
        coroutineScope {
            val semaphore = Semaphore(6)
            heads.map { head -> async(Dispatchers.Default) { semaphore.withPermit { compare(head) } } }.awaitAll()
        }
    }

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
        )
    }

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
        )
    }.getOrElse { error ->
        GithubFork(
            owner = head.owner,
            repo = head.name,
            parentOwner = head.parentOwner,
            parentRepo = head.parentName,
            branch = head.branch,
            parentBranch = head.parentBranch,
            error = error.message?.take(120) ?: "对比失败",
        )
    }

    /** 统一发请求并把 GitHub 的错误 body 一并带出来，避免只剩一句「解析失败」。 */
    override suspend fun fastForward(fork: GithubFork): Result<Unit> = runCatching {
        if (!fork.canFastForward) error("当前不需要快进")
        val url = "https://api.github.com/repos/${fork.owner}/${fork.repo}/merges"
        val payload = buildJsonObject {
            put("base", fork.branch)
            put("head", "${fork.parentOwner}:${fork.parentBranch}")
            put("commit_message", "merge upstream ${fork.parentOwner}/${fork.parentRepo}:${fork.parentBranch}")
        }.toString()
        val response = client.post(url) {
            header(HttpHeaders.Accept, "application/vnd.github+json")
            header(HttpHeaders.UserAgent, "AppMarket")
            header(HttpHeaders.Authorization, "Bearer ${_token.value}")
            header("X-GitHub-Api-Version", "2022-11-28")
            contentType(ContentType.Application.Json)
            setBody(payload)
        }
        val code = response.status.value
        if (code !in 200..299) {
            val text = response.bodyAsText()
            val detail = runCatching {
                (json.parseToJsonElement(text).jsonObject["message"] as? JsonPrimitive)?.content
            }.getOrNull()
            error(detail?.takeIf { it.isNotBlank() } ?: "快进失败（HTTP $code）")
        }
        Unit
    }

    override suspend fun triggerPackage(fork: GithubFork): Result<Unit> = runCatching {
        if (_token.value.isBlank()) error("需要先填写 GitHub 令牌")
        // 优先跑仓库里约定名字的打包工作流；没有就给一条能看懂的原因。
        var triggered: String? = null
        var lastError: String? = null
        for (file in PACKAGE_WORKFLOWS) {
            val url = "https://api.github.com/repos/${fork.owner}/${fork.repo}/actions/workflows/$file/dispatches"
            val response = client.post(url) {
                header(HttpHeaders.Accept, "application/vnd.github+json")
                header(HttpHeaders.UserAgent, "AppMarket")
                header(HttpHeaders.Authorization, "Bearer ${_token.value}")
                header("X-GitHub-Api-Version", "2022-11-28")
                contentType(ContentType.Application.Json)
                setBody(buildJsonObject { put("ref", fork.branch) }.toString())
            }
            if (response.status.value in 200..299) {
                triggered = file
                break
            }
            lastError = describeHttp(response.status.value)
        }
        triggered ?: error(lastError ?: "打包失败")
        Unit
    }

    override suspend fun refreshPackage(fork: GithubFork): Result<GithubFork> = runCatching {
        val json = getJson("https://api.github.com/repos/${fork.owner}/${fork.repo}/actions/runs?per_page=1")
        val run = (json["workflow_runs"] as? JsonArray)?.firstOrNull() as? JsonObject
        if (run == null) {
            fork.copy(packStatus = null, packUrl = null)
        } else {
            fork.copy(
                packStatus = describeRun(run.optString("status"), run.optString("conclusion")),
                packUrl = run.optString("html_url").ifBlank { null },
            )
        }
    }

    private fun describeRun(status: String?, conclusion: String?): String = when {
        status == "queued" -> "排队中"
        status == "in_progress" -> "运行中"
        status == "completed" && conclusion == "success" -> "成功"
        status == "completed" -> "失败"
        else -> status ?: "未知"
    }

    private fun describeHttp(code: Int): String = when (code) {
        401 -> "令牌无效（401）"
        403 -> "没有权限触发工作流（403）"
        404 -> "仓库里找不到打包工作流"
        else -> "打包失败（HTTP $code）"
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
            error(
                when (status) {
                    401 -> "令牌无效或已过期"
                    403 -> detail?.takeIf { it.isNotBlank() }?.let { "GitHub 拒绝：$it" }
                        ?: "GitHub 接口限流，稍后再试"
                    404 -> "找不到资源（可能没有该仓库权限，或 Fork 已删除）"
                    else -> "HTTP $status" + (detail?.let { " · $it" } ?: "")
                }
            )
        }
        return text
    }

    private suspend fun getJson(url: String): JsonObject = runCatching {
        json.parseToJsonElement(getBody(url)).jsonObject
    }.getOrElse { error("响应解析失败：${it.message?.take(80)}") }

    /** /user/repos 这类列表接口返回的是数组，不能按对象解析。 */
    private suspend fun getJsonArray(url: String): JsonArray = runCatching {
        json.parseToJsonElement(getBody(url)).jsonArray
    }.getOrElse { error("响应解析失败：${it.message?.take(80)}") }

    private fun JsonObject.optString(name: String): String =
        (this[name] as? JsonPrimitive)?.content.orEmpty()

    private fun JsonObject.optInt(name: String): Int =
        (this[name] as? JsonPrimitive)?.content?.toIntOrNull() ?: 0

    private fun JsonObject.optBoolean(name: String): Boolean =
        (this[name] as? JsonPrimitive)?.content?.toBooleanStrictOrNull() ?: false

    private companion object {
        val PACKAGE_WORKFLOWS = listOf("build-apk.yml", "release.yml", "android.yml")
    }
}
