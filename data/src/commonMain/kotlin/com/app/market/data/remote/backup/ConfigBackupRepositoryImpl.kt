package com.app.market.data.remote.backup

import com.app.market.data.install.network.MirrorPreferenceKeys
import com.app.market.data.local.PreferencesDataSource
import com.app.market.domain.model.github.GithubGroup
import com.app.market.domain.model.github.GithubTrackedApp
import com.app.market.domain.model.installer.DownloadTarget
import com.app.market.domain.model.installer.InstallerMode
import com.app.market.domain.model.market.AppSource
import com.app.market.domain.model.preference.HomePage
import com.app.market.domain.model.profile.MarketProfile
import com.app.market.domain.model.profile.MarketProfileFields
import com.app.market.domain.model.profile.OppoRequestContext
import com.app.market.domain.model.profile.OppoStoreRegion
import com.app.market.domain.model.profile.ProfileSource
import com.app.market.domain.model.profile.SamsungRequestContext
import com.app.market.domain.model.profile.SamsungStoreRegion
import com.app.market.domain.model.update.IgnoredUpdate
import com.app.market.domain.model.update.UpdateHistoryEntry
import com.app.market.domain.repository.BackupImportResult
import com.app.market.domain.repository.ConfigBackupRepository
import com.app.market.domain.repository.GithubForkRepository
import com.app.market.domain.repository.GithubUpdateRepository
import com.app.market.domain.repository.InstallerPreferencesRepository
import com.app.market.domain.repository.ProfileRepository
import com.app.market.domain.repository.SearchHistoryRepository
import com.app.market.domain.repository.ThemePreferencesRepository
import com.app.market.domain.repository.UpdateHistoryRepository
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
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * 备份口径照抄 G-Update 的 Backup / Exporter / ImportParser：外壳 gupdate.backup/v1，
 * 跟踪清单放 gupdate.github.tracked/v4，条目同时写扁平字段和 source/settings 嵌套块，
 * 这样两边文件互导都能用。
 *
 * AppMarket 只支持 github_repository 一种来源，其它来源（gitlab / 直链 / f-droid）导入时跳过并计数。
 *
 * 除 G-Update 那套字段外，这里还多带三块只属于本应用的配置：
 * `forkIgnored`（Fork 跟进页的忽略清单）、`mirror`（下载线路：自动择优 / 启用项 / 自建线路）、
 * `deviceProfile`（各应用源的字段覆盖、当前模板、OPPO 与三星店面区域及请求上下文）。
 * 老版本导入时看不到这三块就跳过，向前兼容。
 */
@OptIn(ExperimentalTime::class)
internal class ConfigBackupRepositoryImpl(
    private val json: Json,
    private val github: GithubUpdateRepository,
    private val fork: GithubForkRepository,
    private val updates: UpdatePreferencesRepository,
    private val theme: ThemePreferencesRepository,
    private val searchHistory: SearchHistoryRepository,
    private val updateHistory: UpdateHistoryRepository,
    private val installer: InstallerPreferencesRepository,
    private val profile: ProfileRepository,
    private val preferences: PreferencesDataSource,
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
            put("ignored", ignoredJson())
            put(
                "githubGroups",
                buildJsonArray {
                    github.groups.value.forEach { group ->
                        add(
                            buildJsonObject {
                                put("id", group.id)
                                put("name", group.name)
                                put("keys", buildJsonArray { group.keys.forEach { add(JsonPrimitive(it)) } })
                            },
                        )
                    }
                },
            )
            put("searchHistory", buildJsonArray { searchHistory.load().forEach { add(JsonPrimitive(it)) } })
            put(
                "updateHistory",
                buildJsonArray { updateHistory.entries.value.forEach { add(historyJson(it)) } },
            )
            put(
                "forkIgnored",
                buildJsonArray { fork.ignoredForks.value.sorted().forEach { add(JsonPrimitive(it)) } },
            )
            put("mirror", mirrorJson())
            put("deviceProfile", deviceProfileJson())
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

        // settings 与 token 必须和下面七块同一口径：holder 优先、root 兜底。
        // 只读 root 的话，包裹式备份（G-Update 外壳 / 旧版多包一层 payload）导入后
        // 跟踪清单、忽略清单、历史、分组、线路、设备档案都能回来，设置项和令牌却静默丢失。
        val appliedSettings = importSettings(
            (holder["settings"] as? JsonObject) ?: (root["settings"] as? JsonObject)
        )
        val appliedExtra = importLists(holder, root)
        val appliedProfile = importDeviceProfile(
            (holder["deviceProfile"] as? JsonObject) ?: (root["deviceProfile"] as? JsonObject)
        )

        var tokenApplied = false
        val token = holder.str("token").ifBlank { root.str("token") }
        if (token.isNotBlank()) {
            fork.setToken(token)
            tokenApplied = true
        }
        return BackupImportResult(
            tracked = imported,
            skipped = skipped,
            settings = appliedSettings + appliedExtra + appliedProfile,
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

    private fun ignoredJson(): JsonObject = buildJsonObject {
        put("permanent", buildJsonArray { updates.permanentIgnores.value.forEach { add(ignoreJson(it)) } })
        put("once", buildJsonArray { updates.onceIgnores.value.forEach { add(ignoreJson(it)) } })
        // 导入页里被「忽略」的仓库：换机后不该又把整批 star 重新推一遍
        put(
            "starIgnored",
            buildJsonArray { github.starIgnored.value.forEach { add(JsonPrimitive(it)) } },
        )
    }

    private fun ignoreJson(item: IgnoredUpdate): JsonObject = buildJsonObject {
        put("appId", item.appId)
        put("packageName", item.packageName)
        put("displayName", item.displayName)
        put("versionName", item.versionName)
        put("versionCode", item.versionCode)
        put("icon", item.icon)
        put("isSystemApp", item.isSystemApp)
        put("source", item.source?.name ?: "")
    }

    private fun historyJson(item: UpdateHistoryEntry): JsonObject = buildJsonObject {
        put("appId", item.appId)
        put("packageName", item.packageName)
        put("displayName", item.displayName)
        put("versionName", item.versionName)
        put("versionCode", item.versionCode)
        put("previousVersionName", item.previousVersionName)
        put("icon", item.icon)
        put("changeLog", item.changeLog)
        put("installedAt", item.installedAt)
        put("source", item.source?.name ?: "")
    }

    private fun parseIgnored(array: JsonArray?): List<IgnoredUpdate> {
        if (array == null) return emptyList()
        return array.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val pkg = obj.str("packageName")
            if (pkg.isBlank()) return@mapNotNull null
            IgnoredUpdate(
                appId = obj.str("appId").toLongOrNull() ?: 0L,
                packageName = pkg,
                displayName = obj.str("displayName"),
                versionName = obj.str("versionName"),
                versionCode = obj.str("versionCode").toLongOrNull() ?: 0L,
                icon = obj.str("icon"),
                isSystemApp = obj.bool("isSystemApp") ?: false,
                source = AppSource.entries.firstOrNull { it.name == obj.str("source") },
            )
        }
    }

    private fun parseHistory(array: JsonArray?): List<UpdateHistoryEntry> {
        if (array == null) return emptyList()
        return array.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            val pkg = obj.str("packageName")
            if (pkg.isBlank()) return@mapNotNull null
            UpdateHistoryEntry(
                appId = obj.str("appId").toLongOrNull() ?: 0L,
                packageName = pkg,
                displayName = obj.str("displayName"),
                versionName = obj.str("versionName"),
                versionCode = obj.str("versionCode").toLongOrNull() ?: 0L,
                previousVersionName = obj.str("previousVersionName"),
                icon = obj.str("icon"),
                changeLog = obj.str("changeLog"),
                installedAt = obj.str("installedAt").toLongOrNull() ?: 0L,
                source = AppSource.entries.firstOrNull { it.name == obj.str("source") },
            )
        }
    }

    /** 忽略清单 / 搜索历史 / 更新历史：老备份里没有这几段就跳过。 */
    private suspend fun importLists(holder: JsonObject, root: JsonObject): Int {
        var applied = 0
        val ignored = holder["ignored"] as? JsonObject ?: root["ignored"] as? JsonObject
        if (ignored != null) {
            val permanent = parseIgnored(ignored["permanent"] as? JsonArray)
            val once = parseIgnored(ignored["once"] as? JsonArray)
            if (permanent.isNotEmpty() || once.isNotEmpty()) {
                updates.restoreIgnores(permanent, once)
                applied += permanent.size + once.size
            }
            // 导入页的忽略清单：逐条补进当前集合，不清空用户已有的
            val starIgnored = (ignored["starIgnored"] as? JsonArray)?.mapNotNull {
                (it as? JsonPrimitive)?.contentOrNull?.takeIf { v -> v.isNotBlank() }
            }.orEmpty()
            val existing = github.starIgnored.value.map { it.lowercase() }.toSet()
            starIgnored.forEach { full ->
                if (full.lowercase() !in existing) {
                    github.ignoreStar(full)
                    applied++
                }
            }
        }
        val searchArray = (holder["searchHistory"] as? JsonArray) ?: (root["searchHistory"] as? JsonArray)
        if (searchArray != null) {
            searchArray.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
                .filter { it.isNotBlank() }
                .asReversed()
                .forEach { searchHistory.add(it) }
            if (searchArray.isNotEmpty()) applied += searchArray.size
        }
        val historyArray = (holder["updateHistory"] as? JsonArray) ?: (root["updateHistory"] as? JsonArray)
        if (historyArray != null) {
            val items = parseHistory(historyArray)
            if (items.isNotEmpty()) {
                updateHistory.restore(items)
                applied += items.size
            }
        }
        // 自定义分组：备份里带了就整批还原（用户口的分组属于配置，不该换机就丢）
        val groupArray = (holder["githubGroups"] as? JsonArray) ?: (root["githubGroups"] as? JsonArray)
        if (groupArray != null) {
            val groups = parseGroups(groupArray)
            if (groups.isNotEmpty()) {
                github.replaceGroups(groups)
                applied += groups.size
            }
        }
        // Fork 跟进页的忽略清单：同 starIgnored 的口径，逐条补，不清空本机已有
        val forkArray = (holder["forkIgnored"] as? JsonArray) ?: (root["forkIgnored"] as? JsonArray)
        if (forkArray != null) {
            val existingForks = fork.ignoredForks.value.map { it.lowercase() }.toSet()
            forkArray.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.takeIf { v -> v.isNotBlank() } }
                .forEach { full ->
                    if (full.lowercase() !in existingForks) {
                        fork.ignoreFork(full)
                        applied++
                    }
                }
        }
        // 下载线路：自动择优 / 启用清单 / 自建线路原样回写，编码由 DownloadMirrorRepository 负责
        val mirror = (holder["mirror"] as? JsonObject) ?: (root["mirror"] as? JsonObject)
        if (mirror != null) {
            mirror.bool("autoSelect")?.let {
                preferences.put(MirrorPreferenceKeys.AutoSelect, it)
                applied++
            }
            mirror.str("enabled").takeIf { it.isNotBlank() }?.let {
                preferences.put(MirrorPreferenceKeys.Enabled, it)
                applied++
            }
            mirror.str("custom").takeIf { it.isNotBlank() }?.let {
                preferences.put(MirrorPreferenceKeys.Custom, it)
                applied++
            }
        }
        return applied
    }

    private fun parseGroups(array: JsonArray): List<GithubGroup> = array.mapNotNull { element ->
        val obj = element as? JsonObject ?: return@mapNotNull null
        val id = obj.str("id").ifBlank { return@mapNotNull null }
        GithubGroup(
            id = id,
            name = obj.str("name").ifBlank { id },
            keys = (obj["keys"] as? JsonArray)?.mapNotNull {
                (it as? JsonPrimitive)?.contentOrNull?.takeIf { k -> k.isNotBlank() }?.lowercase()
            }.orEmpty().distinct(),
        )
    }

    private suspend fun settingsJson(): JsonObject = buildJsonObject {
        // 页面与语言
        put("homePage", updates.homePage.value.token)
        put("appLanguage", updates.appLanguage.value)
        // 搜索 / 商店来源
        put("searchSourceOrder", updates.searchSourceOrder.value.joinToString(",") { it.name })
        put("searchSources", updates.searchSource.value.name)
        // 搜索页当前是不是 GitHub 源：以前漏了这一项，换机导入后搜索页会静默退回商店源
        put("githubSearchMode", updates.githubSearchMode.value)
        put("todaySource", updates.todaySource.value.name)
        put("updateSource", updates.updateSource.value.name)
        // 列表筛选
        put("showSystemUpdates", updates.showSystemUpdates.value)
        put("removeSearchAds", updates.removeSearchAds.value)
        put("filterQuickGames", updates.filterQuickGames.value)
        put("filterReservationApps", updates.filterReservationApps.value)
        put("showAppComments", updates.showAppComments.value)
        put("showSameDeveloper", updates.showSameDeveloper.value)
        put("showPromotions", updates.showPromotions.value)
        put("stripAppNameSubtitle", updates.stripAppNameSubtitle.value)
        // 检测通知
        put("notifyCheckProgress", updates.notifyCheckProgress.value)
        put("notifyCheckResult", updates.notifyCheckResult.value)
        // 外观
        put("enableBlur", theme.enableBlur.value)
        put("enableFloatingBottomBar", theme.enableFloatingBottomBar.value)
        put("enableFloatingBottomBarBlur", theme.enableFloatingBottomBarBlur.value)
        put("enableNavigationBadge", theme.enableNavigationBadge.value)
        put("navRailExpanded", theme.navRailExpanded.value)
        put("enablePredictiveBack", theme.enablePredictiveBack.value)
        put("pageScale", theme.pageScale.value)
        // GitHub 检查 / 下载
        put("githubSearchEnabled", github.githubSearchEnabled.value)
        put("githubAutoRefreshOnOpen", github.autoRefreshOnOpen.value)
        put("githubWifiOnly", github.wifiOnly.value)
        // 安装器：这几项以前完全没进备份，换机后要重设一遍
        put(
            "installer",
            buildJsonObject {
                put("mode", installer.mode().key)
                put("thirdPartyPackage", installer.thirdPartyInstallerPackage())
                put("saveToDownloads", installer.saveToDownloads())
                put("downloadTarget", installer.downloadTarget().key)
                if (installer.userActionNotRequiredConfigurable()) {
                    put("userActionNotRequired", installer.userActionNotRequiredEnabled())
                }
                if (installer.deltaUpdateSupported()) {
                    put("deltaUpdate", installer.deltaUpdateEnabled())
                    put("deltaFallbackNotice", installer.deltaFallbackNoticeEnabled())
                }
                if (installer.focusNotificationSupported()) {
                    put("xiaomiIslandOptimization", installer.xiaomiIslandOptimizationEnabled())
                }
            },
        )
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
        // str() 取不到键时返回空串：镜像前缀必须确认键真的存在，
        // 否则导入一份没带这项的旧备份会把用户设的加速前缀抹成空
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
        // 页面与语言
        settings.str("homePage").takeIf { it.isNotBlank() }?.let { token ->
            updates.setHomePage(HomePage.fromToken(token))
            applied++
        }
        settings.str("appLanguage").takeIf { settings.containsKey("appLanguage") }?.let { tag ->
            updates.setAppLanguage(tag)
            applied++
        }
        // 搜索来源集合与商店来源
        settings.str("searchSources").takeIf { it.isNotBlank() }?.let { raw ->
            val parsed = raw.split(',').mapNotNull { name ->
                AppSource.entries.firstOrNull { it.name == name.trim() }
            }
            // 旧备份可能存了多源，取第一个作为生效来源
            parsed.firstOrNull()?.let {
                updates.setSearchSource(it)
                applied++
            }
        }
        settings.bool("githubSearchMode")?.let { updates.setGithubSearchMode(it); applied++ }
        settings.str("todaySource").takeIf { it.isNotBlank() }?.let { name ->
            AppSource.entries.firstOrNull { it.name == name }?.let {
                updates.setTodaySource(it)
                applied++
            }
        }
        // 检测通知
        settings.bool("notifyCheckProgress")?.let { updates.setNotifyCheckProgress(it); applied++ }
        settings.bool("notifyCheckResult")?.let { updates.setNotifyCheckResult(it); applied++ }
        // 外观
        settings.bool("enableBlur")?.let { theme.setEnableBlur(it); applied++ }
        settings.bool("enableFloatingBottomBarBlur")?.let { theme.setEnableFloatingBottomBarBlur(it); applied++ }
        settings.bool("navRailExpanded")?.let { theme.setNavRailExpanded(it); applied++ }
        // 安装器
        (settings["installer"] as? JsonObject)?.let { block ->
            block.str("mode").takeIf { it.isNotBlank() }?.let {
                installer.setMode(InstallerMode.fromKey(it))
                applied++
            }
            if (block.containsKey("thirdPartyPackage")) {
                installer.setThirdPartyInstallerPackage(block.str("thirdPartyPackage"))
                applied++
            }
            block.bool("saveToDownloads")?.let { installer.setSaveToDownloads(it); applied++ }
            block.bool("userActionNotRequired")?.let {
                if (installer.userActionNotRequiredConfigurable()) {
                    installer.setUserActionNotRequiredEnabled(it)
                    applied++
                }
            }
            block.bool("deltaUpdate")?.let {
                if (installer.deltaUpdateSupported()) {
                    installer.setDeltaUpdateEnabled(it)
                    applied++
                }
            }
            block.bool("deltaFallbackNotice")?.let {
                if (installer.deltaUpdateSupported()) {
                    installer.setDeltaFallbackNoticeEnabled(it)
                    applied++
                }
            }
            block.bool("xiaomiIslandOptimization")?.let {
                if (installer.focusNotificationSupported()) {
                    installer.setXiaomiIslandOptimizationEnabled(it)
                    applied++
                }
            }
            // 下载位置（内置下载器 / 系统下载器 / 浏览器）：安装器设置页里能看到，以前没带
            if (block.containsKey("downloadTarget")) {
                block.str("downloadTarget").takeIf { it.isNotBlank() }?.let {
                    installer.setDownloadTarget(DownloadTarget.fromKey(it))
                    applied++
                }
            }
        }
        return applied
    }

    /** 下载线路：只存用户改过的三样，编码仍归 DownloadMirrorRepository 管。 */
    private suspend fun mirrorJson(): JsonObject = buildJsonObject {
        put("autoSelect", preferences.read(MirrorPreferenceKeys.AutoSelect))
        put("enabled", preferences.read(MirrorPreferenceKeys.Enabled).orEmpty())
        put("custom", preferences.read(MirrorPreferenceKeys.Custom).orEmpty())
    }

    /**
     * 设备档案：模板、各应用源的字段覆盖与来源模式、OPPO/三星店面区域与请求上下文。
     * 只导出被用户覆盖过的字段——未覆盖的本来就从预设或本机取值，换机重算即可。
     */
    private suspend fun deviceProfileJson(): JsonObject = buildJsonObject {
        put(
            "templates",
            buildJsonArray {
                profile.templates().forEach { template ->
                    add(
                        buildJsonObject {
                            put("name", template.name)
                            put("fields", profileFieldsJson(template.profile))
                        },
                    )
                }
            },
        )
        put(
            "sources",
            buildJsonObject {
                AppSource.entries.forEach { source ->
                    val current = profile.load(source)
                    val overridden = MarketProfileFields.ALL.filter { profile.isOverridden(it, source) }
                    put(
                        source.name,
                        buildJsonObject {
                            put("source", profile.currentSource(source).name)
                            put("currentTemplate", profile.currentTemplateName(source).orEmpty())
                            put(
                                "overridden",
                                buildJsonArray { overridden.forEach { add(JsonPrimitive(it)) } },
                            )
                            put(
                                "fields",
                                buildJsonObject {
                                    overridden.forEach { put(it, MarketProfileFields.valueOf(current, it)) }
                                },
                            )
                        },
                    )
                }
            },
        )
        put("oppoRegion", profile.currentOppoStoreRegion().name)
        put("samsungRegion", profile.currentSamsungStoreRegion().name)
        put(
            "oppoContexts",
            buildJsonObject {
                OppoStoreRegion.entries.forEach { put(it.name, oppoContextJson(profile.oppoRequestContext(it))) }
            },
        )
        put(
            "samsungContexts",
            buildJsonObject {
                SamsungStoreRegion.entries.forEach { put(it.name, samsungContextJson(profile.samsungRequestContext(it))) }
            },
        )
        // 实例 ID：不管有没有被用户手改过都带上，换机后商店侧的设备身份才和备份时一致
        put(
            "identities",
            buildJsonObject {
                AppSource.entries.forEach { source ->
                    val id = profile.load(source).instanceId.trim()
                    if (id.length == 36 && id.count { ch -> ch == '-' } == 4) put(source.name, id)
                }
            },
        )
    }

    private fun profileFieldsJson(item: MarketProfile): JsonObject =
        buildJsonObject {
            MarketProfileFields.ALL.forEach { put(it, MarketProfileFields.valueOf(item, it)) }
        }

    private fun oppoContextJson(item: OppoRequestContext): JsonObject = buildJsonObject {
        put("userRegion", item.userRegion)
        put("systemLocale", item.systemLocale)
        put("supportedLocales", item.supportedLocales)
        put("locale", item.locale)
    }

    private fun samsungContextJson(item: SamsungRequestContext): JsonObject = buildJsonObject {
        put("countryCode", item.countryCode)
        put("language", item.language)
        put("mcc", item.mcc)
        put("mnc", item.mnc)
        put("csc", item.csc)
    }

    /** 设备档案导入。老备份没有 deviceProfile 段时直接返回 0，不动本机档案。 */
    private suspend fun importDeviceProfile(block: JsonObject?): Int {
        if (block == null) return 0
        var applied = 0
        // 先落模板：saveTemplate 会把模板应用到小米源（整份写 overrides），
        // 下面再按各源的备份值重写，副作用就被盖掉了。
        (block["templates"] as? JsonArray)?.forEach { element ->
            val obj = element as? JsonObject ?: return@forEach
            val name = obj.str("name").trim()
            val fields = obj["fields"] as? JsonObject ?: return@forEach
            if (name.isBlank()) return@forEach
            var built = profile.load(AppSource.XIAOMI)
            MarketProfileFields.ALL.forEach { field ->
                if (fields.containsKey(field)) built = MarketProfileFields.set(built, field, fields.str(field))
            }
            profile.saveTemplate(name, built, AppSource.XIAOMI)
            applied++
        }
        (block["sources"] as? JsonObject)?.forEach { (rawSource, rawValue) ->
            val source = AppSource.entries.firstOrNull { it.name.equals(rawSource, ignoreCase = true) }
                ?: return@forEach
            val obj = rawValue as? JsonObject ?: return@forEach
            // 顺序不能换：setSource 会清空该源的字段覆盖并把当前模板名置空
            obj.str("source").takeIf { it.isNotBlank() }?.let { raw ->
                ProfileSource.entries.firstOrNull { it.name.equals(raw, ignoreCase = true) }?.let {
                    profile.setSource(it, source)
                    applied++
                }
            }
            val fields = obj["fields"] as? JsonObject
            val overridden = (obj["overridden"] as? JsonArray)
                ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
                ?.filter { it in MarketProfileFields.ALL }
                ?.toSet()
                .orEmpty()
            if (fields != null && overridden.isNotEmpty()) {
                val values = fields
                var built = profile.load(source)
                MarketProfileFields.ALL.forEach { field ->
                    if (values.containsKey(field)) built = MarketProfileFields.set(built, field, values.str(field))
                }
                profile.save(built, overridden, source)
                applied++
            }
            if (obj.containsKey("currentTemplate")) {
                profile.setCurrentTemplateName(obj.str("currentTemplate").ifBlank { null }, source)
                applied++
            }
        }
        block.str("oppoRegion").takeIf { it.isNotBlank() }?.let { raw ->
            OppoStoreRegion.entries.firstOrNull { it.name.equals(raw, ignoreCase = true) }?.let {
                profile.setOppoStoreRegion(it)
                applied++
            }
        }
        block.str("samsungRegion").takeIf { it.isNotBlank() }?.let { raw ->
            SamsungStoreRegion.entries.firstOrNull { it.name.equals(raw, ignoreCase = true) }?.let {
                profile.setSamsungStoreRegion(it)
                applied++
            }
        }
        (block["oppoContexts"] as? JsonObject)?.forEach { (rawRegion, value) ->
            val region = OppoStoreRegion.entries.firstOrNull { it.name.equals(rawRegion, ignoreCase = true) }
                ?: return@forEach
            val obj = value as? JsonObject ?: return@forEach
            profile.saveOppoRequestContext(
                region,
                OppoRequestContext(
                    userRegion = obj.str("userRegion"),
                    systemLocale = obj.str("systemLocale"),
                    supportedLocales = obj.str("supportedLocales"),
                    locale = obj.str("locale"),
                ),
            )
            applied++
        }
        (block["samsungContexts"] as? JsonObject)?.forEach { (rawRegion, value) ->
            val region = SamsungStoreRegion.entries.firstOrNull { it.name.equals(rawRegion, ignoreCase = true) }
                ?: return@forEach
            val obj = value as? JsonObject ?: return@forEach
            profile.saveSamsungRequestContext(
                region,
                SamsungRequestContext(
                    countryCode = obj.str("countryCode"),
                    language = obj.str("language"),
                    mcc = obj.str("mcc"),
                    mnc = obj.str("mnc"),
                    csc = obj.str("csc"),
                ),
            )
            applied++
        }
        // 实例 ID 最后落：前面 save()/saveTemplate 会整份写一遍档案，先把身份写回去会被盖掉
        (block["identities"] as? JsonObject)?.forEach { (rawSource, value) ->
            val source = AppSource.entries.firstOrNull { it.name.equals(rawSource, ignoreCase = true) }
                ?: return@forEach
            val id = (value as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
            if (id.length == 36 && id.count { ch -> ch == '-' } == 4) {
                profile.restoreInstanceId(id, source)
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
