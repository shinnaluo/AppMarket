package com.app.market.ui.screen

import com.app.market.resources.run_log_title
import com.app.market.resources.run_log_summary
import com.app.market.resources.run_log_empty
import com.app.market.resources.run_log_show
import com.app.market.resources.copy
import com.app.market.resources.already_latest
import com.app.market.resources.check_failed
import com.app.market.resources.check_updates
import com.app.market.resources.checking_ellipsis
import com.app.market.resources.clear_record
import com.app.market.resources.collapse
import com.app.market.resources.config_backup
import com.app.market.resources.config_backup_summary
import com.app.market.resources.current_version
import com.app.market.resources.downloading_short
import com.app.market.resources.dl_install_full
import com.app.market.resources.dl_queued_short
import com.app.market.resources.dl_installing_short
import com.app.market.resources.expand
import com.app.market.resources.export_config
import com.app.market.resources.export_with_token
import com.app.market.resources.import_latest
import com.app.market.resources.import_latest_hint
import com.app.market.resources.import_pick_file
import com.app.market.resources.last_crash
import com.app.market.resources.nav_software
import com.app.market.resources.new_version_found
import com.app.market.resources.no_release_ever
import com.app.market.resources.platform_no_file_write
import com.app.market.resources.pref_auto_refresh_summary
import com.app.market.resources.pref_auto_refresh_title
import com.app.market.resources.pref_bg_guard_action
import com.app.market.resources.pref_bg_guard_summary
import com.app.market.resources.pref_bg_guard_title
import com.app.market.resources.pref_download_accel_moved
import com.app.market.resources.pref_download_route_title
import com.app.market.resources.pref_language_title
import com.app.market.resources.pref_language_summary
import com.app.market.resources.pref_language_system
import com.app.market.resources.pref_notify_progress_title
import com.app.market.resources.pref_notify_progress_summary
import com.app.market.resources.pref_notify_result_title
import com.app.market.resources.pref_notify_result_summary
import com.app.market.resources.pref_github_quota_hint
import com.app.market.resources.pref_github_quota_summary
import com.app.market.resources.pref_github_quota_title
import com.app.market.resources.pref_search_github_summary
import com.app.market.resources.pref_search_github_title
import com.app.market.resources.pref_wifi_only_summary
import com.app.market.resources.pref_wifi_only_title
import com.app.market.resources.processing
import com.app.market.resources.settings_section_general
import com.app.market.resources.nav_today
import com.app.market.resources.tab_app_updates

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import kotlin.math.roundToInt
import androidx.compose.ui.zIndex
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.app.market.domain.model.market.AppSource
import com.app.market.domain.model.preference.HomePage
import com.app.market.resources.Res
import com.app.market.resources.app_version_unknown
import com.app.market.resources.about
import com.app.market.resources.about_summary
import com.app.market.resources.device_profile
import com.app.market.resources.device_profile_summary
import com.app.market.resources.downloading_apps
import com.app.market.resources.downloading_apps_summary
import com.app.market.resources.filter_quick_games
import com.app.market.resources.filter_quick_games_summary
import com.app.market.resources.filter_reservation_apps
import com.app.market.resources.filter_reservation_apps_summary
import com.app.market.resources.focus_notification_optimization
import com.app.market.resources.home_page
import com.app.market.resources.home_page_summary
import com.app.market.resources.ignored_apps
import com.app.market.resources.ignored_apps_summary
import com.app.market.resources.installer_delta_fallback_notice
import com.app.market.resources.installer_delta_fallback_notice_summary
import com.app.market.resources.installer_delta_update
import com.app.market.resources.installer_delta_update_summary
import com.app.market.resources.installer_section
import com.app.market.resources.installer_section_summary
import com.app.market.resources.manual_update
import com.app.market.resources.manual_update_summary
import com.app.market.resources.nav_search
import com.app.market.resources.settings
import com.app.market.resources.remove_search_ads
import com.app.market.resources.remove_search_ads_summary
import com.app.market.resources.saved_packages
import com.app.market.resources.saved_packages_summary
import com.app.market.resources.search_source_active
import com.app.market.resources.search_source_order
import com.app.market.resources.search_source_order_summary
import com.app.market.resources.show_app_comments
import com.app.market.resources.show_app_comments_summary
import com.app.market.resources.show_promotions
import com.app.market.resources.show_promotions_summary
import com.app.market.resources.show_same_developer
import com.app.market.resources.show_same_developer_summary
import com.app.market.resources.show_system_apps
import com.app.market.resources.show_system_apps_summary
import com.app.market.resources.strip_name_subtitle
import com.app.market.resources.strip_name_subtitle_summary
import com.app.market.resources.theme
import com.app.market.resources.theme_summary
import com.app.market.resources.update_history
import com.app.market.resources.update_history_summary
import com.app.market.resources.update_source
import com.app.market.resources.update_source_summary
import com.app.market.resources.xiaomi_island_optimization
import com.app.market.resources.xiaomi_island_optimization_summary
import com.app.market.ui.component.AppCompactButton
import com.app.market.ui.component.AppQuietButton
import com.app.market.ui.component.DragHandle
import com.app.market.ui.component.MainTabScaffold
import com.app.market.ui.component.PageVerticalPadding
import com.app.market.ui.component.SectionTitle
import com.app.market.ui.component.MessageAutoDismiss
import com.app.market.ui.util.appSourceLabel
import com.app.market.ui.screen.GithubTokenPreference
import com.app.market.platform.UiPlatform
import kotlinx.coroutines.launch
import com.app.market.platform.rememberBackupFilePicker
import com.app.market.viewmodel.ConfigBackupUiState
import com.app.market.viewmodel.ConfigBackupViewModel
import com.app.market.viewmodel.GithubForkViewModel
import com.app.market.viewmodel.InstallerSettingsViewModel
import com.app.market.viewmodel.UpdatesViewModel
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.preference.WindowDropdownPreference
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

@Composable
fun SettingsTab(
    updatesViewModel: UpdatesViewModel,
    githubUpdatesViewModel: com.app.market.viewmodel.GithubUpdatesViewModel,
    forkViewModel: GithubForkViewModel,
    backupViewModel: ConfigBackupViewModel,
    installerSettingsViewModel: InstallerSettingsViewModel,
    bottomPadding: Dp,
    appManagementSupported: Boolean = true,
    onNavigateDeviceProfile: () -> Unit,
    onNavigateInstaller: () -> Unit,
    onNavigateIgnored: () -> Unit,
    onNavigateManualUpdate: () -> Unit,
    onNavigateUpdateHistory: () -> Unit,
    onNavigateSavedPackages: () -> Unit,
    onNavigateDownloadingApps: () -> Unit,
    onNavigateAbout: () -> Unit,
    onNavigateTheme: () -> Unit,
) {
    val updatesState by updatesViewModel.uiState.collectAsStateWithLifecycle()
    val installerState by installerSettingsViewModel.uiState.collectAsStateWithLifecycle()
    val homePage by updatesViewModel.homePage.collectAsStateWithLifecycle()
    val appLanguage by updatesViewModel.appLanguage.collectAsStateWithLifecycle()
    val searchSource by updatesViewModel.searchSource.collectAsStateWithLifecycle()
    val searchSourceOrder by updatesViewModel.searchSourceOrder.collectAsStateWithLifecycle()
    val backupState by backupViewModel.uiState.collectAsStateWithLifecycle()
    val pickBackup = rememberBackupFilePicker { picked ->
        if (picked != null) backupViewModel.importText(picked.first, picked.second)
    }
    val showAppComments by updatesViewModel.showAppComments.collectAsStateWithLifecycle()
    val showSameDeveloper by updatesViewModel.showSameDeveloper.collectAsStateWithLifecycle()
    val showPromotions by updatesViewModel.showPromotions.collectAsStateWithLifecycle()
    val stripAppNameSubtitle by updatesViewModel.stripAppNameSubtitle.collectAsStateWithLifecycle()
    val selectedSource = searchSource
    val selectedUpdateSource by updatesViewModel.updateSource.collectAsStateWithLifecycle()
    // 每个开关自己判断能力位，不再预先算「整组是否显示」的汇总布尔（算出来的两个变量没人读）
    val searchCapabilities = selectedSource.capabilities

    MainTabScaffold(title = stringResource(Res.string.settings)) { topPadding, backdropModifier, scrollBehavior ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().then(backdropModifier).scrollEndHaptic().overScrollVertical()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            contentPadding = PaddingValues(
                top = topPadding + PageVerticalPadding,
                bottom = bottomPadding + PageVerticalPadding,
            ),
        ) {
            item { SectionTitle(text = stringResource(Res.string.nav_today)) }
            item {
                // 一个分类一整块卡，不再按功能切成好几张，滚动时不再出现断裂的圆角块
                val updateSourceOptions = AppSource.entries.filter { it.capabilities.supportsUpdates }
                Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                    if (appManagementSupported) {
                        WindowDropdownPreference(
                            title = stringResource(Res.string.update_source),
                            summary = stringResource(Res.string.update_source_summary),
                            items = updateSourceOptions.map { appSourceLabel(it) },
                            selectedIndex = updateSourceOptions.indexOf(selectedUpdateSource).coerceAtLeast(0),
                            onSelectedIndexChange = { updatesViewModel.setUpdateSource(updateSourceOptions[it]) },
                        )
                    }
                    SearchSourceOrderPreference(
                        order = searchSourceOrder,
                        active = selectedSource,
                        onSelect = updatesViewModel::setSearchSource,
                        onMove = { from, to -> updatesViewModel.moveSearchSource(from, to) },
                    )
                    if (searchCapabilities.supportsSearchAdsFilter) {
                        SwitchPreference(
                            title = stringResource(Res.string.remove_search_ads),
                            summary = stringResource(Res.string.remove_search_ads_summary),
                            checked = updatesState.removeSearchAds,
                            onCheckedChange = updatesViewModel::setRemoveSearchAds,
                        )
                    }
                    if (searchCapabilities.supportsQuickAppFilter) {
                        SwitchPreference(
                            title = stringResource(Res.string.filter_quick_games),
                            summary = stringResource(Res.string.filter_quick_games_summary),
                            checked = updatesState.filterQuickGames,
                            onCheckedChange = updatesViewModel::setFilterQuickGames,
                        )
                    }
                    if (searchCapabilities.supportsReservationFilter) {
                        SwitchPreference(
                            title = stringResource(Res.string.filter_reservation_apps),
                            summary = stringResource(Res.string.filter_reservation_apps_summary),
                            checked = updatesState.filterReservationApps,
                            onCheckedChange = updatesViewModel::setFilterReservationApps,
                        )
                    }
                    if (searchCapabilities.supportsPromotions) {
                        SwitchPreference(
                            title = stringResource(Res.string.show_promotions),
                            summary = stringResource(Res.string.show_promotions_summary),
                            checked = showPromotions,
                            onCheckedChange = updatesViewModel::setShowPromotions,
                        )
                    }
                    if (searchCapabilities.supportsComments) {
                        SwitchPreference(
                            title = stringResource(Res.string.show_app_comments),
                            summary = stringResource(Res.string.show_app_comments_summary),
                            checked = showAppComments,
                            onCheckedChange = updatesViewModel::setShowAppComments,
                        )
                    }
                    if (searchCapabilities.supportsSameDeveloperApps) {
                        SwitchPreference(
                            title = stringResource(Res.string.show_same_developer),
                            summary = stringResource(Res.string.show_same_developer_summary),
                            checked = showSameDeveloper,
                            onCheckedChange = updatesViewModel::setShowSameDeveloper,
                        )
                    }
                }
            }
            item { SectionTitle(text = stringResource(Res.string.nav_software)) }
            item {
                Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                    if (appManagementSupported) {
                        SwitchPreference(
                            title = stringResource(Res.string.show_system_apps),
                            summary = stringResource(Res.string.show_system_apps_summary),
                            checked = updatesState.showSystemUpdates,
                            onCheckedChange = updatesViewModel::setShowSystemUpdates,
                        )
                        if (installerState.deltaUpdateSupported && selectedUpdateSource.capabilities.supportsDeltaUpdates) {
                            SwitchPreference(
                                title = stringResource(Res.string.installer_delta_update),
                                summary = stringResource(Res.string.installer_delta_update_summary),
                                checked = installerState.deltaUpdateEnabled,
                                onCheckedChange = installerSettingsViewModel::setDeltaUpdateEnabled,
                            )
                            if (installerState.deltaUpdateEnabled) {
                                SwitchPreference(
                                    title = stringResource(Res.string.installer_delta_fallback_notice),
                                    summary = stringResource(Res.string.installer_delta_fallback_notice_summary),
                                    checked = installerState.deltaFallbackNoticeEnabled,
                                    onCheckedChange = installerSettingsViewModel::setDeltaFallbackNoticeEnabled,
                                )
                            }
                        }
                    }
                    ArrowPreference(
                        title = stringResource(Res.string.downloading_apps),
                        summary = stringResource(Res.string.downloading_apps_summary),
                        onClick = onNavigateDownloadingApps,
                    )
                    if (installerState.installationSupported) {
                        ArrowPreference(
                            title = stringResource(Res.string.saved_packages),
                            summary = stringResource(Res.string.saved_packages_summary),
                            onClick = onNavigateSavedPackages,
                        )
                        ArrowPreference(
                            title = stringResource(Res.string.installer_section),
                            summary = stringResource(Res.string.installer_section_summary),
                            onClick = onNavigateInstaller,
                        )
                        if (installerState.focusNotificationSupported) {
                            SwitchPreference(
                                // OS3 带岛胶囊称「超级岛」，OS2 仅焦点通知
                                title = stringResource(
                                    if (installerState.xiaomiIslandSupported) {
                                        Res.string.xiaomi_island_optimization
                                    } else {
                                        Res.string.focus_notification_optimization
                                    }
                                ),
                                summary = stringResource(Res.string.xiaomi_island_optimization_summary),
                                checked = installerState.xiaomiIslandOptimizationEnabled,
                                onCheckedChange = installerSettingsViewModel::setXiaomiIslandOptimizationEnabled,
                            )
                        }
                    }
                    if (appManagementSupported) {
                        ArrowPreference(
                            title = stringResource(Res.string.ignored_apps),
                            summary = stringResource(Res.string.ignored_apps_summary),
                            onClick = onNavigateIgnored,
                        )
                        ArrowPreference(
                            title = stringResource(Res.string.manual_update),
                            summary = stringResource(Res.string.manual_update_summary),
                            onClick = onNavigateManualUpdate,
                        )
                        ArrowPreference(
                            title = stringResource(Res.string.update_history),
                            summary = stringResource(Res.string.update_history_summary),
                            onClick = onNavigateUpdateHistory,
                        )
                    }
                }
            }
            item { SectionTitle(text = "GitHub") }
            item {
                // 检查 / 下载 / 刷新 / 令牌：同属 GitHub，放进同一块
                Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                    GithubCheckSettingsContent(
                        viewModel = githubUpdatesViewModel,
                        updatesViewModel = updatesViewModel,
                        // 这一块里的安装设置入口只有「下载线路」一行，进去直接定位到线路那段
                        onNavigateInstaller = {
                            installerSettingsViewModel.requestSection(InstallerSettingsViewModel.SECTION_MIRRORS)
                            onNavigateInstaller()
                        },
                    )
                    GithubTokenPreference(forkViewModel)
                }
            }
            item { SectionTitle(text = stringResource(Res.string.settings_section_general)) }
            item {
                Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                    CrashLogPreference()
                    RunLogPreference()
                    AppSelfUpdatePreference(githubUpdatesViewModel)
                    ConfigBackupSection(backupViewModel = backupViewModel, backupState = backupState, onPickFile = { pickBackup() })
                    // 选项直接取 dock 的四页：商店 / 软件 / 搜索 / 设置，文案也用 dock 的写法，
                    // 不再出现「更新」这种和底部图标对不上的叫法
                    val homePageOptions = HomePage.entries
                    WindowDropdownPreference(
                        title = stringResource(Res.string.home_page),
                        summary = stringResource(Res.string.home_page_summary),
                        items = homePageOptions.map { stringResource(it.labelRes) },
                        selectedIndex = homePageOptions.indexOf(homePage).coerceAtLeast(0),
                        onSelectedIndexChange = { updatesViewModel.setHomePage(homePageOptions[it]) },
                    )
                    // 语言名用各自的语言写，切错也能认回来
                    val languageTags = listOf("", "zh", "en")
                    WindowDropdownPreference(
                        title = stringResource(Res.string.pref_language_title),
                        summary = stringResource(Res.string.pref_language_summary),
                        items = listOf(
                            stringResource(Res.string.pref_language_system),
                            "中文",
                            "English",
                        ),
                        selectedIndex = languageTags.indexOf(appLanguage).coerceAtLeast(0),
                        onSelectedIndexChange = { updatesViewModel.setAppLanguage(languageTags[it]) },
                    )
                    SwitchPreference(
                        title = stringResource(Res.string.strip_name_subtitle),
                        summary = stringResource(Res.string.strip_name_subtitle_summary),
                        checked = stripAppNameSubtitle,
                        onCheckedChange = updatesViewModel::setStripAppNameSubtitle,
                    )
                    ArrowPreference(
                        title = stringResource(Res.string.device_profile),
                        summary = stringResource(Res.string.device_profile_summary),
                        onClick = onNavigateDeviceProfile,
                    )
                    ArrowPreference(
                        title = stringResource(Res.string.theme),
                        summary = stringResource(Res.string.theme_summary),
                        onClick = onNavigateTheme,
                    )
                    ArrowPreference(
                        title = stringResource(Res.string.about),
                        summary = stringResource(Res.string.about_summary),
                        onClick = onNavigateAbout,
                    )
                }
            }
        }
    }
}

private val HomePage.labelRes
    get() = when (this) {
        HomePage.TODAY -> Res.string.nav_today
        // 「软件」页就是 dock 第二个图标，以前叫「更新」会和「应用更新」子页混淆
        HomePage.UPDATES -> Res.string.nav_software
        HomePage.SEARCH -> Res.string.nav_search
        HomePage.SETTINGS -> Res.string.settings
    }

/** 搜索来源排序：长按任意行上下拖动，顺序同步到搜索框右侧的来源选择器。 */
@Composable
private fun SearchSourceOrderPreference(
    order: List<AppSource>,
    active: AppSource,
    onSelect: (AppSource) -> Unit,
    onMove: (Int, Int) -> Unit,
) {
    val rowHeight = 44.dp
    val rowHeightPx = with(LocalDensity.current) { rowHeight.toPx() }
    var draggingIndex by remember { mutableStateOf<Int?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }

    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(
            text = stringResource(Res.string.search_source_order),
            style = MiuixTheme.textStyles.body1,
        )
        Text(
            text = stringResource(Res.string.search_source_order_summary),
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            modifier = Modifier.padding(top = 2.dp, bottom = 6.dp),
        )
        order.forEachIndexed { index, source ->
            val isDragging = draggingIndex == index
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(rowHeight)
                    .zIndex(if (isDragging) 1f else 0f)
                    .graphicsLayer { translationY = if (isDragging) dragOffset else 0f }
                    .pointerInput(order) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = {
                                draggingIndex = index
                                dragOffset = 0f
                            },
                            onDrag = { change, amount ->
                                change.consume()
                                dragOffset += amount.y
                            },
                            onDragEnd = {
                                val shift = (dragOffset / rowHeightPx).roundToInt()
                                draggingIndex = null
                                dragOffset = 0f
                                if (shift != 0) onMove(index, (index + shift).coerceIn(0, order.lastIndex))
                            },
                            onDragCancel = {
                                draggingIndex = null
                                dragOffset = 0f
                            },
                        )
                    }
                    .clickable { onSelect(source) },
            ) {
                Text(
                    text = appSourceLabel(source),
                    style = MiuixTheme.textStyles.body1,
                    modifier = Modifier.weight(1f),
                )
                if (source == active) {
                    Text(
                        text = stringResource(Res.string.search_source_active),
                        style = MiuixTheme.textStyles.footnote1,
                        fontWeight = FontWeight.Bold,
                        color = MiuixTheme.colorScheme.primary,
                    )
                }
                DragHandle(
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(start = 4.dp),
                )
            }
        }
    }
}

/** 设置 · 通用段：应用自更新（查本仓库 Release 和已装版本比较）。 */
@Composable
private fun AppSelfUpdatePreference(viewModel: com.app.market.viewmodel.GithubUpdatesViewModel) {
    val checking by viewModel.selfChecking.collectAsStateWithLifecycle()
    val update by viewModel.selfUpdate.collectAsStateWithLifecycle()
    val selfError by viewModel.selfError.collectAsStateWithLifecycle()
    val downloadStates by viewModel.downloadStates.collectAsStateWithLifecycle()
    val downloadState = update?.let { downloadStates[it.app.packageName] }
    Column(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(text = stringResource(Res.string.tab_app_updates), style = MiuixTheme.textStyles.body1)
        Text(
            text = stringResource(
                Res.string.current_version,
                viewModel.appVersionName.ifBlank { stringResource(Res.string.app_version_unknown) },
            ),
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
        selfError?.let { reason ->
            // 检查失败以前被 runCatching().getOrNull() 静默吞掉：第一次失败界面毫无反应，
            // 第二次失败还会留着上一轮「已是最新」的结论，等于给错答案。
            // reason 已经是完整句子（检查失败/没有安装包/仅 Wi-Fi），不再二次套壳。
            Text(
                text = reason,
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.error,
            )
        }
        update?.let { item ->
            // tag 是非空 String，以前写成 `item.tag != null` 恒真，
            // 结果「还没有正式版」那条文案永远走不到，空仓库会被显示成「已是最新 」
            val text = when {
                item.error != null -> stringResource(Res.string.check_failed, checkFailureText(item.error.orEmpty()))
                item.tag.isBlank() -> stringResource(Res.string.no_release_ever)
                item.hasUpdate -> stringResource(Res.string.new_version_found, item.tag)
                else -> stringResource(Res.string.already_latest, item.tag)
            }
            Text(
                text = text,
                style = MiuixTheme.textStyles.body2,
                color = if (item.error != null) MiuixTheme.colorScheme.error else MiuixTheme.colorScheme.onSurface,
            )
            if (item.hasUpdate) {
                // 已经在下载/安装时不该再显示「安装 vX」还能点：重复点只会被队列拒掉，
                // 用户看到的是「点了没反应」。这里按阶段换文案并去掉点击。
                val phase = downloadState?.phase
                val busy = when (phase) {
                    com.app.market.domain.model.download.DownloadPhase.QUEUED,
                    com.app.market.domain.model.download.DownloadPhase.DOWNLOADING,
                    com.app.market.domain.model.download.DownloadPhase.INSTALLING,
                    com.app.market.domain.model.download.DownloadPhase.AWAITING_USER_ACTION,
                    -> true
                    else -> false
                }
                val label = when (phase) {
                    com.app.market.domain.model.download.DownloadPhase.DOWNLOADING ->
                        stringResource(Res.string.downloading_short) + " ${downloadState?.progress ?: 0}%"
                    com.app.market.domain.model.download.DownloadPhase.QUEUED ->
                        stringResource(Res.string.dl_queued_short)
                    com.app.market.domain.model.download.DownloadPhase.INSTALLING,
                    com.app.market.domain.model.download.DownloadPhase.AWAITING_USER_ACTION ->
                        stringResource(Res.string.dl_installing_short)
                    else -> stringResource(Res.string.dl_install_full) + " ${item.tag}"
                }
                Text(
                    text = label,
                    style = MiuixTheme.textStyles.footnote1,
                    fontWeight = FontWeight.Bold,
                    color = if (busy) MiuixTheme.colorScheme.onSurfaceVariantSummary else MiuixTheme.colorScheme.primary,
                    modifier = if (busy) Modifier else Modifier.clickable { viewModel.downloadSelf() },
                )
            }
        }
        AppCompactButton(
            text = if (checking) stringResource(Res.string.checking_ellipsis) else stringResource(Res.string.check_updates),
            enabled = !checking,
            onClick = { viewModel.checkSelf() },
        )
    }
}

/** 设置 · 通用段：上一次崩溃的堆栈（有才显示）。 */
@Composable
private fun CrashLogPreference() {
    val uiPlatform: UiPlatform = remember {
        org.koin.core.context.GlobalContext.get().get<UiPlatform>()
    }
    var crash by remember { mutableStateOf<String?>(null) }
    var expanded by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { crash = uiPlatform.readLastCrash() }
    val text = crash ?: return
    Column(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(text = stringResource(Res.string.last_crash), style = MiuixTheme.textStyles.body1)
        Text(
            text = text.lineSequence().take(if (expanded) Int.MAX_VALUE else 3).joinToString("\n"),
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppCompactButton(
                text = if (expanded) stringResource(Res.string.collapse) else stringResource(Res.string.expand),
                onClick = { expanded = !expanded },
            )
            AppQuietButton(
                text = stringResource(Res.string.copy),
                onClick = { uiPlatform.copyToClipboard(text) },
            )
            AppQuietButton(
                text = stringResource(Res.string.clear_record),
                onClick = { scope.launch { uiPlatform.clearLastCrash(); crash = null } },
            )
        }
    }
}

/** 设置 · 通用段：运行日志（下载换线 / 安装失败的记录），默认折叠，点开才读文件。 */
@Composable
private fun RunLogPreference() {
    val uiPlatform: UiPlatform = remember {
        org.koin.core.context.GlobalContext.get().get<UiPlatform>()
    }
    var log by remember { mutableStateOf<String?>(null) }
    var expanded by remember { mutableStateOf(false) }
    var loaded by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Column(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(text = stringResource(Res.string.run_log_title), style = MiuixTheme.textStyles.body1)
        Text(
            text = stringResource(Res.string.run_log_summary),
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
        if (loaded) {
            val raw = log.orEmpty()
            // stringResource 不能在 ifBlank 的 lambda 里调，先取出来
            val shown = if (raw.isBlank()) stringResource(Res.string.run_log_empty) else raw
            val all = shown.lines()
            val limit = if (expanded) 300 else 6
            val head = (all.size - limit).coerceAtLeast(0)
            Text(
                text = all.subList(head, all.size).joinToString("\n"),
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppCompactButton(
                text = if (expanded) stringResource(Res.string.collapse) else stringResource(Res.string.run_log_show),
                onClick = {
                    scope.launch {
                        if (!loaded) {
                            log = uiPlatform.recentRunLog()
                            loaded = true
                        }
                        expanded = !expanded
                    }
                },
            )
            if (loaded) {
                AppQuietButton(
                    text = stringResource(Res.string.copy),
                    onClick = { uiPlatform.copyToClipboard(log.orEmpty()) },
                )
                AppQuietButton(
                    text = stringResource(Res.string.clear_record),
                    onClick = {
                        scope.launch {
                            uiPlatform.clearRunLog()
                            log = ""
                            loaded = true
                        }
                    },
                )
            }
        }
    }
}

/** GitHub 相关的全部检查 / 下载 / 刷新设置，原来散在 GitHub 页和设置页两处，这里统一放一处。 */
@Composable
private fun GithubCheckSettingsContent(
    viewModel: com.app.market.viewmodel.GithubUpdatesViewModel,
    updatesViewModel: com.app.market.viewmodel.UpdatesViewModel,
    onNavigateInstaller: () -> Unit,
) {
    val autoRefresh by viewModel.autoRefreshOnOpen.collectAsStateWithLifecycle()
    val notifyProgress by updatesViewModel.notifyCheckProgress.collectAsStateWithLifecycle()
    val notifyResult by updatesViewModel.notifyCheckResult.collectAsStateWithLifecycle()
    val searchEnabled by viewModel.githubSearchEnabled.collectAsStateWithLifecycle()
    val wifiOnly by viewModel.wifiOnly.collectAsStateWithLifecycle()
    val rate by viewModel.rate.collectAsStateWithLifecycle()

    Column {
        SwitchPreference(
            title = stringResource(Res.string.pref_notify_progress_title),
            summary = stringResource(Res.string.pref_notify_progress_summary),
            checked = notifyProgress,
            onCheckedChange = updatesViewModel::setNotifyCheckProgress,
        )
        SwitchPreference(
            title = stringResource(Res.string.pref_notify_result_title),
            summary = stringResource(Res.string.pref_notify_result_summary),
            checked = notifyResult,
            onCheckedChange = updatesViewModel::setNotifyCheckResult,
        )
        SwitchPreference(
            title = stringResource(Res.string.pref_auto_refresh_title),
            summary = stringResource(Res.string.pref_auto_refresh_summary),
            checked = autoRefresh,
            onCheckedChange = viewModel::setAutoRefreshOnOpen,
        )
        SwitchPreference(
            title = stringResource(Res.string.pref_search_github_title),
            summary = stringResource(Res.string.pref_search_github_summary),
            checked = searchEnabled,
            onCheckedChange = viewModel::setGithubSearchEnabled,
        )
        SwitchPreference(
            title = stringResource(Res.string.pref_wifi_only_title),
            summary = stringResource(Res.string.pref_wifi_only_summary),
            checked = wifiOnly,
            onCheckedChange = viewModel::setWifiOnly,
        )
        // 老的「下载加速前缀」只有三条写死线路，且会把地址改成非 github.com 导致换线失效；
        // 现在统一由「安装设置 → 下载线路」管理。原来这里只是一句死文字，用户读完还得自己找入口，
        // 改成可点的一行，直接落到下载线路那一段。
        ArrowPreference(
            title = stringResource(Res.string.pref_download_route_title),
            summary = stringResource(Res.string.pref_download_accel_moved),
            onClick = onNavigateInstaller,
        )
        // 前台服务只能保证不被当 cached 冻结；系统还要求应用被允许「后台运行」，
        // 没放开时检测仍可能停在中途，这里直接给状态和入口。
        if (viewModel.batteryGuardSupported) {
            val protected by viewModel.batteryProtected.collectAsStateWithLifecycle()
            LaunchedEffect(Unit) { viewModel.refreshBatteryGuard() }
            if (!protected) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = stringResource(Res.string.pref_bg_guard_title),
                        style = MiuixTheme.textStyles.body1,
                    )
                    Text(
                        text = stringResource(Res.string.pref_bg_guard_summary),
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    AppQuietButton(
                        text = stringResource(Res.string.pref_bg_guard_action),
                        onClick = viewModel::requestBatteryGuard,
                    )
                }
            }
        }
        ArrowPreference(
            title = stringResource(Res.string.pref_github_quota_title),
            summary = rate?.let {
                    stringResource(Res.string.pref_github_quota_summary, it.remaining, it.limit)
                } ?: stringResource(Res.string.pref_github_quota_hint),
            onClick = viewModel::refreshRate,
        )
    }
}

/** 设置 · 通用段：配置备份的四个操作。 */
@Composable
private fun ConfigBackupSection(
    backupViewModel: ConfigBackupViewModel,
    backupState: ConfigBackupUiState,
    onPickFile: () -> Unit,
) {
    // 「已导出到 / 导入完成」这类结果看完就该收掉，不然下次进来还挂着上次的结论
    MessageAutoDismiss(backupState.message, backupViewModel::clearMessage)
    Column(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(text = stringResource(Res.string.config_backup), style = MiuixTheme.textStyles.body1)
        Text(
            text = stringResource(Res.string.config_backup_summary),
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BackupAction(
                text = stringResource(Res.string.export_config),
                modifier = Modifier.weight(1f),
                onClick = { backupViewModel.export(includeToken = false) },
            )
            BackupAction(
                text = stringResource(Res.string.export_with_token),
                modifier = Modifier.weight(1f),
                onClick = { backupViewModel.export(includeToken = true) },
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BackupAction(
                text = stringResource(Res.string.import_pick_file),
                modifier = Modifier.weight(1f),
                onClick = onPickFile,
            )
            BackupAction(
                text = stringResource(Res.string.import_latest),
                modifier = Modifier.weight(1f),
                onClick = { backupViewModel.importLatest() },
            )
        }
        Text(
            text = stringResource(Res.string.import_latest_hint),
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
        val hint = when {
            backupState.busy -> stringResource(Res.string.processing)
            backupState.message != null -> backupState.message
            !backupState.supported -> stringResource(Res.string.platform_no_file_write)
            else -> null
        }
        if (hint != null) {
            Text(
                text = hint,
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun BackupAction(
    text: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    AppCompactButton(text = text, onClick = onClick, modifier = modifier)
}
