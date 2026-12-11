package com.app.market.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import androidx.compose.ui.zIndex
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.app.market.domain.model.market.AppSource
import com.app.market.domain.model.preference.HomePage
import com.app.market.resources.Res
import com.app.market.resources.about
import com.app.market.resources.about_summary
import com.app.market.resources.app_detail
import com.app.market.resources.device_profile
import com.app.market.resources.device_profile_summary
import com.app.market.resources.downloading_apps
import com.app.market.resources.downloading_apps_summary
import com.app.market.resources.filter_quick_games
import com.app.market.resources.filter_quick_games_summary
import com.app.market.resources.filter_reservation_apps
import com.app.market.resources.filter_reservation_apps_summary
import com.app.market.resources.focus_notification_optimization
import com.app.market.resources.general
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
import com.app.market.resources.nav_settings
import com.app.market.resources.nav_today
import com.app.market.resources.nav_updates
import com.app.market.resources.remove_search_ads
import com.app.market.resources.remove_search_ads_summary
import com.app.market.resources.saved_packages
import com.app.market.resources.saved_packages_summary
import com.app.market.resources.search_source_active
import com.app.market.resources.search_source_order
import com.app.market.resources.search_source_order_summary
import com.app.market.resources.settings_section_download_install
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
import com.app.market.resources.today_source
import com.app.market.resources.today_source_summary
import com.app.market.resources.update_history
import com.app.market.resources.update_history_summary
import com.app.market.resources.update_source
import com.app.market.resources.update_source_summary
import com.app.market.resources.xiaomi_island_optimization
import com.app.market.resources.xiaomi_island_optimization_summary
import com.app.market.ui.component.MainTabScaffold
import com.app.market.ui.component.PageVerticalPadding
import com.app.market.ui.component.SectionTitle
import com.app.market.ui.util.appSourceLabel
import com.app.market.ui.screen.GithubTokenPreference
import com.app.market.platform.UiPlatform
import kotlinx.coroutines.launch
import com.app.market.platform.rememberBackupFilePicker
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
import com.app.market.ui.component.AppShapes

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
    val searchSources by updatesViewModel.searchSources.collectAsStateWithLifecycle()
    val searchSourceOrder by updatesViewModel.searchSourceOrder.collectAsStateWithLifecycle()
    val backupState by backupViewModel.uiState.collectAsStateWithLifecycle()
    val pickBackup = rememberBackupFilePicker { picked ->
        if (picked != null) backupViewModel.importText(picked.first, picked.second)
    }
    val showAppComments by updatesViewModel.showAppComments.collectAsStateWithLifecycle()
    val showSameDeveloper by updatesViewModel.showSameDeveloper.collectAsStateWithLifecycle()
    val showPromotions by updatesViewModel.showPromotions.collectAsStateWithLifecycle()
    val stripAppNameSubtitle by updatesViewModel.stripAppNameSubtitle.collectAsStateWithLifecycle()
    val selectedSource = AppSource.entries.firstOrNull { it in searchSources } ?: AppSource.Default.first()
    val selectedUpdateSource by updatesViewModel.updateSource.collectAsStateWithLifecycle()
    val searchCapabilities = selectedSource.capabilities
    val showSearchFilters = searchCapabilities.supportsSearchAdsFilter ||
            searchCapabilities.supportsQuickAppFilter ||
            searchCapabilities.supportsReservationFilter
    val showDetailOptions = searchCapabilities.supportsPromotions ||
            searchCapabilities.supportsComments ||
            searchCapabilities.supportsSameDeveloperApps

    MainTabScaffold(title = stringResource(Res.string.nav_settings)) { topPadding, backdropModifier, scrollBehavior ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().then(backdropModifier).scrollEndHaptic().overScrollVertical()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            contentPadding = PaddingValues(
                top = topPadding + PageVerticalPadding,
                bottom = bottomPadding + PageVerticalPadding,
            ),
        ) {
            item { SectionTitle(text = "商店") }
            item {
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
                }
            }
            if (showSearchFilters || showDetailOptions) {
                item {
                    Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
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
            }
            item { SectionTitle(text = "软件") }
            if (appManagementSupported) {
                item {
                    Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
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
                }
            }
            item {
                Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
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
                }
            }
            if (appManagementSupported) {
                item {
                    Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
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
                GithubCheckSettingsCard(githubUpdatesViewModel)
            }
            item {
                Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                    GithubTokenPreference(forkViewModel)
                }
            }
            item { SectionTitle(text = "通用") }
            item {
                Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                    CrashLogPreference()
                }
            }
            item {
                Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                    AppSelfUpdatePreference(githubUpdatesViewModel)
                }
            }
            item {
                Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(text = "配置备份", style = MiuixTheme.textStyles.body1)
                        Text(
                            text = "导出跟踪清单和设置到「下载/AppMarket」，格式与 G-Update 备份互通。",
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            BackupAction(
                                text = "导出配置",
                                modifier = Modifier.weight(1f),
                                onClick = { backupViewModel.export(includeToken = false) },
                            )
                            BackupAction(
                                text = "导出（含令牌）",
                                modifier = Modifier.weight(1f),
                                onClick = { backupViewModel.export(includeToken = true) },
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            BackupAction(
                                text = "导入（选文件）",
                                modifier = Modifier.weight(1f),
                                onClick = { pickBackup() },
                            )
                            BackupAction(
                                text = "导入最近备份",
                                modifier = Modifier.weight(1f),
                                onClick = { backupViewModel.importLatest() },
                            )
                        }
                        Text(
                            text = "导入最近备份会取「下载/AppMarket」里最新的一份 appmarket-backup-*.json。",
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        val hint = when {
                            backupState.busy -> "处理中…"
                            backupState.message != null -> backupState.message
                            !backupState.supported -> "当前平台不支持写文件"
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
            }
            item {
                // 桌面端无「更新」页，首页选项相应剔除
                val homePageOptions = if (appManagementSupported) {
                    listOf(HomePage.TODAY, HomePage.UPDATES, HomePage.SEARCH)
                } else {
                    listOf(HomePage.TODAY, HomePage.SEARCH)
                }
                Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                    WindowDropdownPreference(
                        title = stringResource(Res.string.home_page),
                        summary = stringResource(Res.string.home_page_summary),
                        items = homePageOptions.map { stringResource(it.labelRes) },
                        selectedIndex = homePageOptions.indexOf(homePage).coerceAtLeast(0),
                        onSelectedIndexChange = { updatesViewModel.setHomePage(homePageOptions[it]) },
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
        HomePage.UPDATES -> Res.string.nav_updates
        HomePage.SEARCH -> Res.string.nav_search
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
                Text(
                    text = "≡",
                    fontSize = 20.sp,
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
    val downloadStates by viewModel.downloadStates.collectAsStateWithLifecycle()
    val downloadState = update?.let { downloadStates[it.app.packageName] }
    Column(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(text = "应用更新", style = MiuixTheme.textStyles.body1)
        Text(
            text = "当前版本 ${viewModel.appVersionName}",
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
        update?.let { item ->
            val text = when {
                item.error != null -> "检查失败：${item.error}"
                item.tag != null && item.hasUpdate -> "发现新版本 ${item.tag}，可下载安装"
                item.tag != null -> "已是最新（${item.tag}）"
                else -> "这个仓库还没有发布过 Release"
            }
            Text(
                text = text,
                style = MiuixTheme.textStyles.body2,
                color = if (item.error != null) MiuixTheme.colorScheme.error else MiuixTheme.colorScheme.onSurface,
            )
            if (item.hasUpdate) {
                Text(
                    text = when {
                        downloadState?.phase == com.app.market.domain.model.download.DownloadPhase.DOWNLOADING ->
                            "下载中 ${downloadState?.progress ?: 0}%"
                        else -> "下载并安装 ${item.tag}"
                    },
                    style = MiuixTheme.textStyles.footnote1,
                    fontWeight = FontWeight.Bold,
                    color = MiuixTheme.colorScheme.primary,
                    modifier = Modifier.clickable { viewModel.downloadSelf() },
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(
                text = if (checking) "检查中…" else "检查更新",
                style = MiuixTheme.textStyles.footnote1,
                fontWeight = FontWeight.Bold,
                color = MiuixTheme.colorScheme.primary,
                modifier = Modifier.clickable(enabled = !checking) { viewModel.checkSelf() },
            )
        }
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
        Text(text = "上次崩溃", style = MiuixTheme.textStyles.body1)
        Text(
            text = text.lineSequence().take(if (expanded) 40 else 3).joinToString("\n"),
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(
                text = if (expanded) "收起" else "展开",
                style = MiuixTheme.textStyles.footnote1,
                fontWeight = FontWeight.Bold,
                color = MiuixTheme.colorScheme.primary,
                modifier = Modifier.clickable { expanded = !expanded },
            )
            Text(
                text = "清除记录",
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.clickable {
                    scope.launch {
                        uiPlatform.clearLastCrash()
                        crash = null
                    }
                },
            )
        }
    }
}

/** GitHub 相关的全部检查 / 下载 / 刷新设置，原来散在 GitHub 页和设置页两处，这里统一放一处。 */
@Composable
private fun GithubCheckSettingsCard(viewModel: com.app.market.viewmodel.GithubUpdatesViewModel) {
    val autoRefresh by viewModel.autoRefreshOnOpen.collectAsStateWithLifecycle()
    val searchEnabled by viewModel.githubSearchEnabled.collectAsStateWithLifecycle()
    val wifiOnly by viewModel.wifiOnly.collectAsStateWithLifecycle()
    val mirror by viewModel.mirrorPrefix.collectAsStateWithLifecycle()
    val interval by viewModel.checkIntervalHours.collectAsStateWithLifecycle()
    val rate by viewModel.rate.collectAsStateWithLifecycle()
    val proxies = com.app.market.domain.model.github.GithubMirror.proxies
    val hours = listOf(0, 6, 12, 24)

    Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        SwitchPreference(
            title = "进入页面自动刷新",
            summary = "关闭时切到「GitHub 软件更新 / Fork 跟进」只显示上次结果，下拉或点右上角刷新才检查",
            checked = autoRefresh,
            onCheckedChange = viewModel::setAutoRefreshOnOpen,
        )
        SwitchPreference(
            title = "搜索页显示 GitHub",
            summary = "开关后可在搜索框右侧切到 GitHub，搜到的仓库可直接加入更新跟踪",
            checked = searchEnabled,
            onCheckedChange = viewModel::setGithubSearchEnabled,
        )
        SwitchPreference(
            title = "仅 Wi-Fi 下载",
            summary = "移动网络下不自动开始下载 Release 里的安装包",
            checked = wifiOnly,
            onCheckedChange = viewModel::setWifiOnly,
        )
        WindowDropdownPreference(
            title = "下载加速",
            summary = "下 GitHub 安装包时走的代理前缀",
            items = proxies.map { it.second },
            selectedIndex = proxies.indexOfFirst { it.first == mirror }.coerceAtLeast(0),
            onSelectedIndexChange = { viewModel.setMirror(proxies[it].first) },
        )
        if (viewModel.backgroundCheckSupported) {
            WindowDropdownPreference(
                title = "后台检查",
                summary = "定时静默检查已跟踪仓库和 fork，结果发一条通知",
                items = listOf("关闭", "6 小时", "12 小时", "24 小时"),
                selectedIndex = hours.indexOf(interval).coerceAtLeast(0),
                onSelectedIndexChange = { viewModel.setCheckInterval(hours[it]) },
            )
        }
        ArrowPreference(
            title = "GitHub 额度",
            summary = rate?.let { "剩余 ${it.remaining} / ${it.limit}" } ?: "点我查询当前令牌的剩余额度",
            onClick = viewModel::refreshRate,
        )
    }
}

/** 备份区块的两列按钮：等宽居中，长文案不会像以前那样被挤成竖排。 */
@Composable
private fun BackupAction(
    text: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .background(MiuixTheme.colorScheme.surfaceContainer, AppShapes.Small)
            .clickable(interactionSource = null, indication = null, onClick = onClick)
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MiuixTheme.textStyles.footnote1,
            fontWeight = FontWeight.Bold,
            color = MiuixTheme.colorScheme.primary,
            maxLines = 1,
        )
    }
}
