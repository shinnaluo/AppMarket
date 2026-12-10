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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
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
        val heads = getJson("https://api.github.com/user/repos?per_page=100&affiliation=owner&sort=updated")
            .jsonArray
            .mapNotNull { it as? JsonObject }
            .filter { it.optBoolean("fork") }
            .take(20)
            .mapNotNull { it.toForkHead() }
        heads.map { compare(it) }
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

    private suspend fun getJson(url: String): JsonObject {
        val response = client.get(url) {
            header(HttpHeaders.Accept, "application/vnd.github+json")
            header(HttpHeaders.UserAgent, "AppMarket")
            header(HttpHeaders.Authorization, "Bearer ${_token.value}")
        }
        if (response.status.value == 401) error("令牌无效或已过期")
        if (response.status.value == 403) error("GitHub 接口限流，稍后再试")
        if (response.status.value !in 200..299) error("HTTP ${response.status.value}")
        val text = response.bodyAsText()
        return runCatching { json.parseToJsonElement(text).jsonObject }.getOrElse { error("响应解析失败") }
    }

    private fun JsonObject.optString(name: String): String =
        (this[name] as? JsonPrimitive)?.content.orEmpty()

    private fun JsonObject.optInt(name: String): Int =
        (this[name] as? JsonPrimitive)?.content?.toIntOrNull() ?: 0

    private fun JsonObject.optBoolean(name: String): Boolean =
        (this[name] as? JsonPrimitive)?.content?.toBooleanStrictOrNull() ?: false
}
