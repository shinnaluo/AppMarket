package com.app.market.ui.screen

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.app.market.domain.model.installer.SavedPackage
import com.app.market.resources.Res
import com.app.market.resources.cancel
import com.app.market.resources.confirm
import com.app.market.resources.delete
import com.app.market.resources.install
import com.app.market.resources.install_success_message
import com.app.market.resources.install_success_title
import com.app.market.resources.install_waiting_message
import com.app.market.resources.installing_short
import com.app.market.resources.no_saved_packages
import com.app.market.resources.saved_package_delete_confirm
import com.app.market.resources.saved_package_archive_tag
import com.app.market.resources.saved_package_archive_hint
import com.app.market.resources.saved_packages
import com.app.market.ui.component.AppCompactButton
import com.app.market.ui.component.AppIcon
import com.app.market.ui.component.AppTextButton
import com.app.market.ui.component.CardSegmentContainer
import com.app.market.ui.component.LoadingBox
import com.app.market.ui.component.MarketScaffold
import com.app.market.ui.component.PageVerticalPadding
import com.app.market.ui.util.formatSize
import com.app.market.ui.util.rememberApkIcon
import com.app.market.ui.util.formatTimeHm
import com.app.market.viewmodel.SavedPackagesViewModel
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import top.yukonga.miuix.kmp.window.WindowDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import com.app.market.resources.saved_packages_manage
import com.app.market.resources.saved_packages_select_all
import com.app.market.resources.saved_packages_unselect_all
import com.app.market.resources.saved_packages_selected_count
import com.app.market.resources.saved_packages_delete_selected
import com.app.market.resources.saved_packages_delete_selected_confirm
import com.app.market.ui.component.EmptyHint
import com.app.market.resources.saved_packages_total
import com.app.market.resources.saved_packages_selected_size
import com.app.market.resources.saved_packages_search_hint
import com.app.market.resources.empty_filtered

@Composable
fun SavedPackagesScreen(
    viewModel: SavedPackagesViewModel,
    onBack: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var deletingPackage by remember { mutableStateOf<SavedPackage?>(null) }
    // 批量清理：安装包会越攒越多，逐条删太慢
    // 选择态跟着页面一起进 saved state，旋转/进程重建后不会丢
    var selecting by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable(
        stateSaver = listSaver<Set<String>, String>(
            save = { it.toList() },
            restore = { it.toSet() },
        ),
    ) { mutableStateOf(emptySet<String>()) }
    var deletingSelected by remember { mutableStateOf(false) }
    // 安装包会越攒越多（几十个常见），没有搜索只能一屏屏翻
    var keyword by rememberSaveable { mutableStateOf("") }
    var retainedInstallingName by remember { mutableStateOf("") }
    var retainedInstalledName by remember { mutableStateOf("") }
    val visible = remember(state.packages, keyword) {
        val q = keyword.trim()
        if (q.isEmpty()) {
            state.packages
        } else {
            state.packages.filter { pkg ->
                pkg.displayName.contains(q, ignoreCase = true) ||
                    pkg.packageName.contains(q, ignoreCase = true) ||
                    pkg.versionName.contains(q, ignoreCase = true) ||
                    pkg.fileName.contains(q, ignoreCase = true)
            }
        }
    }
    // 「压缩包不能直接安装」原来是每行各写一遍：一屏三个压缩包就重复三句。
    // 同一条解释属于整页，说一次就够
    val hasArchive = remember(visible) {
        visible.any { !it.fileName.endsWith(".apk", ignoreCase = true) }
    }
    LaunchedEffect(state.installingPackage?.displayName) {
        state.installingPackage?.displayName?.let { retainedInstallingName = it }
    }
    LaunchedEffect(state.installedPackage?.displayName) {
        state.installedPackage?.displayName?.let { retainedInstalledName = it }
    }

    MarketScaffold(
        title = stringResource(Res.string.saved_packages),
        onBack = onBack,
    ) { innerPadding, backdropModifier, scrollBehavior ->
        val layoutDirection = LocalLayoutDirection.current
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .then(backdropModifier)
                .scrollEndHaptic()
                .overScrollVertical()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            contentPadding = PaddingValues(
                start = innerPadding.calculateStartPadding(layoutDirection),
                end = innerPadding.calculateEndPadding(layoutDirection),
                top = innerPadding.calculateTopPadding() + PageVerticalPadding,
                bottom = innerPadding.calculateBottomPadding() + PageVerticalPadding,
            ),
        ) {
            // 只有「页面上还什么都没有」时才占满整屏转圈；列表已在屏幕上时再来一次加载态，
            // 会把已有内容整块顶到屏幕外（搜索页用的是同一条规则：非空时只挂一条细指示）
            when {
                state.loading && state.packages.isEmpty() ->
                    item(key = "loading") { LoadingBox(Modifier.fillParentMaxSize()) }
                !state.loading && state.packages.isEmpty() -> item(key = "empty") {
                    EmptyHint(
                        text = stringResource(Res.string.no_saved_packages),
                        verticalPadding = 96,
                    )
                }
            }
            if (state.packages.isNotEmpty()) {
                item(key = "search") {
                    TextField(
                        value = keyword,
                        onValueChange = { keyword = it },
                        label = stringResource(Res.string.saved_packages_search_hint),
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
                item(key = "manage") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Text(
                            text = if (selecting) {
                                stringResource(Res.string.cancel)
                            } else {
                                stringResource(Res.string.saved_packages_manage)
                            },
                            modifier = Modifier.clickable {
                                selecting = !selecting
                                if (!selecting) selected = emptySet()
                            },
                            fontWeight = FontWeight.SemiBold,
                            color = MiuixTheme.colorScheme.primary,
                        )
                        if (!selecting) {
                            Text(
                                text = stringResource(
                                    Res.string.saved_packages_total,
                                    state.packages.size,
                                    formatSize(state.packages.sumOf { it.size }),
                                ),
                                modifier = Modifier.weight(1f),
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                        if (selecting) {
                            // 全选之后这个按钮就是「取消全选」，文字跟着状态走，别让人以为点了没反应
                            val allVisibleSelected = visible.isNotEmpty() && visible.all { it.id in selected }
                            Text(
                                text = stringResource(
                                    if (allVisibleSelected) {
                                        Res.string.saved_packages_unselect_all
                                    } else {
                                        Res.string.saved_packages_select_all
                                    },
                                ),
                                modifier = Modifier.clickable {
                                    selected = if (allVisibleSelected) {
                                        emptySet()
                                    } else {
                                        visible.mapTo(mutableSetOf()) { it.id }
                                    }
                                },
                                fontWeight = FontWeight.SemiBold,
                                color = MiuixTheme.colorScheme.primary,
                            )
                            Text(
                                text = buildString {
                                    append(
                                        stringResource(
                                            Res.string.saved_packages_selected_count,
                                            selected.size,
                                        ),
                                    )
                                    val bytes = visible.filter { it.id in selected }.sumOf { it.size }
                                    if (bytes > 0) {
                                        append(" · ")
                                        append(stringResource(Res.string.saved_packages_selected_size, formatSize(bytes)))
                                    }
                                },
                                modifier = Modifier.weight(1f),
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                            if (selected.isNotEmpty()) {
                                Text(
                                    text = stringResource(Res.string.saved_packages_delete_selected),
                                    modifier = Modifier.clickable { deletingSelected = true },
                                    fontWeight = FontWeight.Bold,
                                    color = MiuixTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                }
            }
            if (state.packages.isNotEmpty() && visible.isEmpty()) {
                item(key = "empty-filtered") {
                    EmptyHint(
                        text = stringResource(Res.string.empty_filtered),
                        verticalPadding = 96,
                    )
                }
            }
            if (hasArchive) {
                item(key = "archive-hint") {
                    Text(
                        text = stringResource(Res.string.saved_package_archive_hint),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
            itemsIndexed(
                visible,
                key = { _, pkg -> pkg.id },
            ) { index, pkg ->
                val isSelected = pkg.id in selected
                CardSegmentContainer(
                    isFirst = index == 0,
                    isLast = index == visible.lastIndex,
                    modifier = Modifier.animateItem(placementSpec = null),
                ) {
                    Box(
                        Modifier.clickable(enabled = selecting) {
                            selected = if (isSelected) selected - pkg.id else selected + pkg.id
                        },
                    ) {
                        SavedPackageRow(
                            pkg = pkg,
                            onInstall = { viewModel.install(pkg) },
                            onDelete = { deletingPackage = pkg },
                            selecting = selecting,
                            selected = isSelected,
                        )
                    }
                }
            }
        }
    }

    DeleteSavedPackageDialog(
        show = deletingPackage != null,
        packageName = deletingPackage?.fileName.orEmpty(),
        onDismiss = { deletingPackage = null },
        onDelete = {
            deletingPackage?.let(viewModel::delete)
            deletingPackage = null
        },
    )
    DeleteSavedPackagesDialog(
        show = deletingSelected,
        count = selected.size,
        onDismiss = { deletingSelected = false },
        onDelete = {
            val targets = state.packages.filter { it.id in selected }
            deletingSelected = false
            selecting = false
            selected = emptySet()
            viewModel.deleteMany(targets)
        },
    )
    InstallWaitingDialog(
        show = state.installingPackage != null,
        packageName = state.installingPackage?.displayName ?: retainedInstallingName,
    )
    InstallSuccessDialog(
        show = state.installedPackage != null,
        packageName = state.installedPackage?.displayName ?: retainedInstalledName,
        onDismiss = viewModel::dismissInstallSuccess,
    )
}

@Composable
private fun InstallWaitingDialog(
    show: Boolean,
    packageName: String,
) {
    WindowDialog(
        show = show,
        title = stringResource(Res.string.installing_short),
        onDismissRequest = {},
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            InfiniteProgressIndicator(size = 24.dp)
            Text(
                text = stringResource(Res.string.install_waiting_message, packageName),
                modifier = Modifier.weight(1f),
                color = MiuixTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun InstallSuccessDialog(
    show: Boolean,
    packageName: String,
    onDismiss: () -> Unit,
) {
    WindowDialog(
        show = show,
        title = stringResource(Res.string.install_success_title),
        onDismissRequest = onDismiss,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = stringResource(Res.string.install_success_message, packageName),
                modifier = Modifier.fillMaxWidth(),
                color = MiuixTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            AppTextButton(
                modifier = Modifier.fillMaxWidth(),
                text = stringResource(Res.string.confirm),
                colors = ButtonDefaults.textButtonColorsPrimary(),
                onClick = onDismiss,
            )
        }
    }
}

@Composable
private fun DeleteSavedPackageDialog(
    show: Boolean,
    packageName: String,
    onDismiss: () -> Unit,
    onDelete: () -> Unit,
) {
    WindowDialog(
        show = show,
        title = stringResource(Res.string.delete),
        onDismissRequest = onDismiss,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = stringResource(Res.string.saved_package_delete_confirm, packageName),
                color = MiuixTheme.colorScheme.onSurface,
            )
            Row(modifier = Modifier.fillMaxWidth()) {
                AppTextButton(
                    modifier = Modifier.weight(1f),
                    text = stringResource(Res.string.cancel),
                    onClick = onDismiss,
                )
                Spacer(Modifier.width(16.dp))
                AppTextButton(
                    modifier = Modifier.weight(1f),
                    text = stringResource(Res.string.confirm),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    onClick = onDelete,
                )
            }
        }
    }
}

@Composable
private fun DeleteSavedPackagesDialog(
    show: Boolean,
    count: Int,
    onDismiss: () -> Unit,
    onDelete: () -> Unit,
) {
    WindowDialog(
        show = show,
        title = stringResource(Res.string.saved_packages_delete_selected),
        onDismissRequest = onDismiss,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = stringResource(Res.string.saved_packages_delete_selected_confirm, count),
                color = MiuixTheme.colorScheme.onSurface,
            )
            Row(modifier = Modifier.fillMaxWidth()) {
                AppTextButton(
                    modifier = Modifier.weight(1f),
                    text = stringResource(Res.string.cancel),
                    onClick = onDismiss,
                )
                Spacer(Modifier.width(16.dp))
                AppTextButton(
                    modifier = Modifier.weight(1f),
                    text = stringResource(Res.string.confirm),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    onClick = onDelete,
                )
            }
        }
    }
}

@Composable
private fun SavedPackageRow(
    pkg: SavedPackage,
    onInstall: () -> Unit,
    onDelete: () -> Unit,
    selecting: Boolean = false,
    selected: Boolean = false,
) {
    val isApk = pkg.fileName.endsWith(".apk", ignoreCase = true)
    Column(
        Modifier
            .fillMaxWidth()
            .then(
                if (selected) {
                    Modifier.background(MiuixTheme.colorScheme.primaryContainer)
                } else {
                    Modifier
                },
            )
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val apkIcon = if (isApk) rememberApkIcon(pkg.artifacts.firstOrNull()?.uri.orEmpty()) else null
            when {
                apkIcon != null -> Image(
                    bitmap = apkIcon,
                    contentDescription = pkg.displayName,
                    modifier = Modifier.size(48.dp),
                    contentScale = ContentScale.Fit,
                )

                pkg.icon.isNotBlank() -> AppIcon(
                    url = pkg.icon,
                    contentDescription = pkg.displayName,
                    size = 48.dp,
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    pkg.displayName,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    pkg.packageName,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                Text(
                    packageSummary(pkg),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        }
        if (!selecting) Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (isApk) {
                AppCompactButton(
                    text = stringResource(Res.string.install),
                    onClick = onInstall,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
            } else {
                Text(
                    text = stringResource(Res.string.saved_package_archive_tag),
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
            AppCompactButton(
                text = stringResource(Res.string.delete),
                onClick = onDelete,
                modifier = Modifier.weight(1f).fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun packageSummary(pkg: SavedPackage): String {
    val parts = listOfNotNull(
        pkg.versionName.takeIf { it.isNotBlank() },
        formatSize(pkg.size).takeIf { it.isNotBlank() },
        formatTimeHm(pkg.modifiedAt),
    )
    return parts.joinToString("  ")
}
