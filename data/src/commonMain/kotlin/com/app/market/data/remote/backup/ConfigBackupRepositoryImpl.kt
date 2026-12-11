package com.app.market.data.remote.backup

import com.app.market.domain.model.github.GithubTrackedApp
import com.app.market.domain.model.market.AppSource
import com.app.market.domain.repository.BackupImportResult
import com.app.market.domain.repository.ConfigBackupRepository
import com.app.market.domain.repository.GithubForkRepository
import com.app.market.domain.repository.GithubUpdateRepository
import com.app.market.domain.repository.ThemePreferencesRepository
import com.app.market.domain.repository.UpdatePreferencesRepository
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * 备份口径照抄 G-Update 的 Backup / Exporter / ImportParser：外壳 gupdate.backup/v1，
 * 跟踪清单放 gupdate.github.tracked/v4，条目同时写扁平字段和 source/settings 嵌套块，
 * 这样两边文件互导都能用。
 *
 * AppMarket 只支持 github_repository 一种来源，其它来源（gitlab / 直链 / f-droid）导入时跳过并计数。
 */
@OptIn(ExperimentalTime::class)
internal class ConfigBackupRepositoryImpl(
    private val json: Json,
    private val github: GithubUpdateRepository,
    private val fork: GithubForkRepository,
    private val updates: UpdatePreferencesRepository,
    private val theme: ThemePreferencesRepository,
) : ConfigBackupRepository {

    override suspend fun export(includeToken: Boolean): String {
        val items = github.tracked.value
        val root = buildJsonObject {
            put("format", BACKUP_FORMAT)
            put("schemaVersion", 1)
            put("app", "com.app.market")
            put("exportedAtMillis", Clock.System.now().toEpochMilliseconds())
            put("settings", settingsJson())
            put(
                "tracked",
                buildJsonObject {
                    put("format", TRACKED_FORMAT)
                    put("schemaVersion", 4)
                    put("exportedAtMillis", Clock.System.now().toEpochMilliseconds())
                    put("itemCount", items.size)
                    put("items", buildJsonArray { items.forEach { add(itemJson(it)) } })
                },
            )
            if (includeToken) {
                val token = fork.token.value
                if (token.isNotBlank()) put("token", token)
            }
        }
        return json.encodeToString(JsonObject.serializer(), root)
    }

    override suspend fun import(raw: String): BackupImportResult {
        val text = raw.trim().removePrefix("\uFEFF")
        require(text.isNotEmpty()) { "文件是空的" }
        val root = runCatching { json.parseToJsonElement(text).jsonObject }
            .getOrElse { error("不是有效的 JSON 备份文件") }

        val holder = (root["payload"] as? JsonObject) ?: root
        val trackedObject = holder["tracked"] as? JsonObject
        val items: JsonArray = (trackedObject?.get("items") as? JsonArray)
            ?: (trackedObject?.get("trackedItems") as? JsonArray)
            ?: (holder["items"] as? JsonArray)
            ?: (holder["trackedItems"] as? JsonArray)
            ?: error(
                "没找到 items 字段（format=${root.str("format").ifBlank { "空" }}）。" +
                    "支持 gupdate.backup/v1、gupdate.github.tracked/v4 或裸数组清单。"
            )

        var imported = 0
        var skipped = 0
        for (element in items) {
            val obj = element as? JsonObject
            if (obj == null) {
                skipped++
                continue
            }
            val source = obj["source"] as? JsonObject
            val mode = obj.str("sourceMode").ifBlank { source?.str("mode").orEmpty() }
            if (mode.isNotBlank() && mode !in GITHUB_MODES) {
                skipped++
                continue
            }
            val repoUrl = obj.str("repoUrl").ifBlank {
                val owner = obj.str("owner").ifBlank { source?.str("owner").orEmpty() }
                val repo = obj.str("repo").ifBlank { source?.str("repo").orEmpty() }
                if (owner.isNotBlank() && repo.isNotBlank()) "$owner/$repo" else ""
            }
            val pair = github.parseRepoUrl(repoUrl)
            if (pair == null) {
                skipped++
                continue
            }
            val packageName = obj.str("packageName").ifBlank { source?.str("packageName").orEmpty() }
            val label = obj.str("appLabel").ifBlank { obj.str("label") }.ifBlank { pair.second }
            if (!github.add(pair.first, pair.second, packageName, label)) {
                skipped++
                continue
            }
            imported++
            val key = GithubTrackedApp(pair.first, pair.second, packageName, label).key
            val preferPre = obj.bool("preferPreRelease") ?: obj.bool("checkPreRelease") ?: false
            if (preferPre) github.setPreferPrerelease(key, true)
            if (obj.bool("checkActionsUpdates") == true) github.setCheckActions(key, true)
            val ignored = obj.str("ignoredStableReleaseKey")
            if (ignored.isNotBlank()) github.ignoreTag(key, ignored)
        }

        val appliedSettings = importSettings(root["settings"] as? JsonObject)

        var tokenApplied = false
        val token = root.str("token")
        if (token.isNotBlank()) {
            fork.setToken(token)
            tokenApplied = true
        }
        return BackupImportResult(
            tracked = imported,
            skipped = skipped,
            settings = appliedSettings,
            token = tokenApplied,
        )
    }

    private fun itemJson(app: GithubTrackedApp): JsonObject {
        val ignoreMode = if (app.ignoredTag.isBlank()) "none" else "current_stable"
        return buildJsonObject {
            put("sourceMode", "github_repository")
            put("repoUrl", app.repoUrl)
            put("packageName", app.packageName)
            put("appLabel", app.label)
            put("owner", app.owner)
            put("repo", app.repo)
            put("preferPreRelease", app.preferPrerelease)
            put("checkPreRelease", app.preferPrerelease)
            put("checkActionsUpdates", app.checkActions)
            put("updateIntervalMode", "follow_global")
            put("ignoreMode", ignoreMode)
            put("ignoredStableReleaseKey", app.ignoredTag)
            put("ignoredPreReleaseKey", "")
            put(
                "source",
                buildJsonObject {
                    put("mode", "github_repository")
                    put("url", app.repoUrl)
                    put("owner", app.owner)
                    put("repo", app.repo)
                    put("packageName", app.packageName)
                },
            )
            put(
                "settings",
                buildJsonObject {
                    put("sourceMode", "github_repository")
                    put("preferPreRelease", app.preferPrerelease)
                    put("checkActionsUpdates", app.checkActions)
                    put("updateIntervalMode", "follow_global")
                    put("ignoreMode", ignoreMode)
                    put("ignoredStableReleaseKey", app.ignoredTag)
                },
            )
        }
    }

    private fun settingsJson(): JsonObject = buildJsonObject {
        put("searchSourceOrder", updates.searchSourceOrder.value.joinToString(",") { it.name })
        put("updateSource", updates.updateSource.value.name)
        put("showSystemUpdates", updates.showSystemUpdates.value)
        put("removeSearchAds", updates.removeSearchAds.value)
        put("filterQuickGames", updates.filterQuickGames.value)
        put("filterReservationApps", updates.filterReservationApps.value)
        put("showAppComments", updates.showAppComments.value)
        put("showSameDeveloper", updates.showSameDeveloper.value)
        put("showPromotions", updates.showPromotions.value)
        put("stripAppNameSubtitle", updates.stripAppNameSubtitle.value)
        put("enableFloatingBottomBar", theme.enableFloatingBottomBar.value)
        put("enableNavigationBadge", theme.enableNavigationBadge.value)
        put("enablePredictiveBack", theme.enablePredictiveBack.value)
        put("pageScale", theme.pageScale.value)
        // GitHub 检查 / 下载相关：以前只在设置页里，换机导入后要重设一遍
        put("githubSearchEnabled", github.githubSearchEnabled.value)
        put("githubAutoRefreshOnOpen", github.autoRefreshOnOpen.value)
        put("githubWifiOnly", github.wifiOnly.value)
        put("githubMirrorPrefix", github.mirrorPrefix.value)
        put("githubCheckIntervalHours", github.checkIntervalHours.value)
    }

    private suspend fun importSettings(settings: JsonObject?): Int {
        if (settings == null) return 0
        var applied = 0
        val order = settings.str("searchSourceOrder")
        if (order.isNotBlank()) {
            val parsed = order.split(',').mapNotNull { name ->
                AppSource.entries.firstOrNull { it.name == name.trim() }
            }
            if (parsed.isNotEmpty()) {
                updates.setSearchSourceOrder(parsed)
                applied++
            }
        }
        settings.str("updateSource").takeIf { it.isNotBlank() }?.let { name ->
            AppSource.entries.firstOrNull { it.name == name }?.let {
                updates.setUpdateSource(it)
                applied++
            }
        }
        settings.bool("showSystemUpdates")?.let { updates.setShowSystemUpdates(it); applied++ }
        settings.bool("removeSearchAds")?.let { updates.setRemoveSearchAds(it); applied++ }
        settings.bool("filterQuickGames")?.let { updates.setFilterQuickGames(it); applied++ }
        settings.bool("filterReservationApps")?.let { updates.setFilterReservationApps(it); applied++ }
        settings.bool("showAppComments")?.let { updates.setShowAppComments(it); applied++ }
        settings.bool("showSameDeveloper")?.let { updates.setShowSameDeveloper(it); applied++ }
        settings.bool("githubSearchEnabled")?.let { github.setGithubSearchEnabled(it); applied++ }
        settings.bool("githubAutoRefreshOnOpen")?.let { github.setAutoRefreshOnOpen(it); applied++ }
        settings.bool("githubWifiOnly")?.let { github.setWifiOnly(it); applied++ }
        settings.str("githubMirrorPrefix")?.let { github.setMirrorPrefix(it); applied++ }
        settings.str("githubCheckIntervalHours")?.takeIf { it.toIntOrNull() != null }?.let {
            github.setCheckInterval(it.toInt()); applied++
        }
        settings.bool("showPromotions")?.let { updates.setShowPromotions(it); applied++ }
        settings.bool("stripAppNameSubtitle")?.let { updates.setStripAppNameSubtitle(it); applied++ }
        settings.bool("enableFloatingBottomBar")?.let { theme.setEnableFloatingBottomBar(it); applied++ }
        settings.bool("enableNavigationBadge")?.let { theme.setEnableNavigationBadge(it); applied++ }
        settings.bool("enablePredictiveBack")?.let { theme.setEnablePredictiveBack(it); applied++ }
        settings["pageScale"]?.jsonPrimitive?.let { primitive ->
            primitive.content.toFloatOrNull()?.let {
                theme.setPageScale(it)
                applied++
            }
        }
        return applied
    }

    private companion object {
        const val BACKUP_FORMAT = "gupdate.backup/v1"
        const val TRACKED_FORMAT = "gupdate.github.tracked/v4"
        val GITHUB_MODES = setOf("github_repository", "github", "repo", "repository")
    }
}

private fun JsonObject.str(key: String): String =
    (this[key] as? JsonPrimitive)?.let { runCatching { it.content }.getOrNull() }.orEmpty()

private fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull
