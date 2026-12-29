package com.app.market.ui.screen

import com.app.market.resources.Res
import org.jetbrains.compose.resources.stringResource
import com.app.market.resources.actions_off
import com.app.market.resources.actions_on
import com.app.market.resources.app_details
import com.app.market.resources.back
import com.app.market.resources.changelog
import com.app.market.resources.github_assets_count
import com.app.market.resources.github_latest_version
import com.app.market.resources.github_local_version
import com.app.market.resources.github_not_installed
import com.app.market.resources.github_remote_package
import com.app.market.resources.github_repo_line
import com.app.market.resources.ignore_tag
import com.app.market.resources.no_assets_yet
import com.app.market.resources.no_release_yet
import com.app.market.resources.open_release_page
import com.app.market.resources.prerelease_off
import com.app.market.resources.prerelease_on
import com.app.market.resources.remove_tracking
import com.app.market.resources.state_up_to_date
import com.app.market.resources.state_update_available
import com.app.market.resources.state_version_unknown
import com.app.market.resources.unignore_tag

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.app.market.domain.model.download.DownloadState
import com.app.market.ui.component.MarkdownText
import com.app.market.domain.model.github.GithubUpdate
import com.app.market.ui.component.SectionTitle
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import com.app.market.ui.component.AppShapes
import com.app.market.resources.remove_tracking_confirm
import com.app.market.resources.cancel
import com.app.market.resources.confirm
import com.app.market.ui.component.AppTextButton
import top.yukonga.miuix.kmp.window.WindowDialog
import top.yukonga.miuix.kmp.basic.ButtonDefaults

/** 单个跟踪项的详情页：版本对比、安装包、更新内容、开关与低频操作都放这里，列表只留结论。 */
@Composable
internal fun GithubUpdateDetail(
    item: GithubUpdate,
    downloadState: DownloadState?,
    onBack: () -> Unit,
    onDownload: () -> Unit,
    onDownloadAsset: (com.app.market.domain.model.github.GithubAsset) -> Unit,
    onOpen: (String) -> Unit,
    onRemove: () -> Unit,
    onIgnore: () -> Unit,
    onTogglePrerelease: () -> Unit,
    onToggleActions: () -> Unit,
) {
    // 移除跟踪会连这个仓库的忽略标记、预发布/Actions 偏好一起删掉，属于不可撤销，先确认
    var confirmingRemove by remember { mutableStateOf(false) }
    // 本页是软件页内的全屏内联详情，没有压入导航栈；返回手势必须先由本页消费，
    // 否则会落到主页签的“返回首页签”处理器，被切到商店（今日）页，回不到 GitHub 软件更新列表。
    // 移除确认弹窗打开时，返回先关弹窗，不直接退出详情。
    val backState = rememberNavigationEventState(NavigationEventInfo.None)
    NavigationBackHandler(
        state = backState,
        isBackEnabled = !confirmingRemove,
        onBackCompleted = onBack,
    )
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MiuixTheme.colorScheme.surface),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "‹ " + stringResource(Res.string.back),
                style = MiuixTheme.textStyles.body1,
                color = MiuixTheme.colorScheme.primary,
                modifier = Modifier.clickable { onBack() },
            )
            Spacer(Modifier.width(14.dp))
            Text(
                text = stringResource(Res.string.app_details),
                style = MiuixTheme.textStyles.body1,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
        }
        LazyColumn(contentPadding = PaddingValues(bottom = 32.dp)) {
            item(key = "head") {
                Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .background(MiuixTheme.colorScheme.surfaceContainer, AppShapes.Small),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = item.app.label.trim().take(1).ifBlank { "?" },
                                    style = MiuixTheme.textStyles.title3,
                                    fontWeight = FontWeight.Bold,
                                    color = MiuixTheme.colorScheme.primary,
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = item.app.label.ifBlank { item.app.repo },
                                    style = MiuixTheme.textStyles.title4,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                )
                                Text(
                                    text = item.app.packageName.ifBlank { "${item.app.owner}/${item.app.repo}" },
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    maxLines = 1,
                                )
                            }
                        }
                        Text(
                            text = stringResource(Res.string.github_repo_line, item.app.owner, item.app.repo),
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.clickable { onOpen(item.app.repoUrl) },
                        )
                        Text(
                            text = buildString {
                                append(
                                    if (item.installedVersion.isBlank()) {
                                        stringResource(Res.string.github_not_installed)
                                    } else {
                                        stringResource(Res.string.github_local_version, item.installedVersion)
                                    },
                                )
                                if (item.tag.isNotEmpty()) {
                                    append(stringResource(Res.string.github_latest_version, item.tag))
                                }
                            },
                            style = MiuixTheme.textStyles.body2,
                        )
                        Text(
                            text = when {
                                item.error != null -> checkFailureText(item.error.orEmpty())
                                item.tag.isEmpty() -> stringResource(Res.string.no_release_yet)
                                item.hasUpdate -> stringResource(Res.string.state_update_available) +
                                    if (item.publishedAt.isNotEmpty()) " · ${item.publishedAt}" else ""
                                item.upToDate -> stringResource(Res.string.state_up_to_date) +
                                    if (item.publishedAt.isNotEmpty()) " · ${item.publishedAt}" else ""
                                else -> stringResource(Res.string.state_version_unknown)
                            },
                            style = MiuixTheme.textStyles.footnote1,
                            color = when {
                                item.error != null -> MiuixTheme.colorScheme.error
                                item.hasUpdate -> MiuixTheme.colorScheme.primary
                                else -> MiuixTheme.colorScheme.onSurfaceVariantSummary
                            },
                        )
                        if (item.remotePackage.isNotEmpty()) {
                            Text(
                                text = stringResource(Res.string.github_remote_package, item.remotePackage, item.remoteVersionCode),
                                style = MiuixTheme.textStyles.footnote1,
                                color = if (item.packageMismatch) {
                                    MiuixTheme.colorScheme.error
                                } else {
                                    MiuixTheme.colorScheme.onSurfaceVariantSummary
                                },
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp)
                                .background(
                                    if (item.hasRelease) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.surfaceContainer,
                                    AppShapes.Card,
                                )
                                .clickable(enabled = item.hasRelease) { onDownload() }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = if (item.hasRelease) downloadLabel(downloadState) else stringResource(Res.string.no_assets_yet),
                                fontWeight = FontWeight.Bold,
                                color = if (item.hasRelease) {
                                    MiuixTheme.colorScheme.onPrimary
                                } else {
                                    MiuixTheme.colorScheme.onSurfaceVariantSummary
                                },
                            )
                        }
                    }
                }
            }

            if (item.assets.isNotEmpty()) {
                item(key = "assets-title") {
                    SectionTitle(text = stringResource(Res.string.github_assets_count, item.assets.size))
                }
                items(item.assets, key = { "asset-${it.name}-${it.url}" }) { asset ->
                    AssetRow(
                        asset = asset,
                        onDownload = { onDownloadAsset(asset) },
                        onOpen = onOpen,
                    )
                }
            }

            if (item.notes.isNotEmpty()) {
                item(key = "notes-title") { SectionTitle(text = stringResource(Res.string.changelog)) }
                item(key = "notes") {
                    Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                        Column(Modifier.fillMaxWidth().padding(14.dp)) {
                            MarkdownText(
                                text = item.notes,
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }
                }
            }

            item(key = "actions") {
                Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        DetailActionRow(
                            title = if (item.app.preferPrerelease) {
                                stringResource(Res.string.prerelease_on)
                            } else {
                                stringResource(Res.string.prerelease_off)
                            },
                            color = MiuixTheme.colorScheme.onSurface,
                            onClick = onTogglePrerelease,
                        )
                        DetailActionRow(
                            title = if (item.app.checkActions) {
                                stringResource(Res.string.actions_on)
                            } else {
                                stringResource(Res.string.actions_off)
                            },
                            color = MiuixTheme.colorScheme.onSurface,
                            onClick = onToggleActions,
                        )
                        if (item.hasRelease) {
                            DetailActionRow(
                                title = if (item.ignored) {
                                stringResource(Res.string.unignore_tag, item.tag)
                            } else {
                                stringResource(Res.string.ignore_tag, item.tag)
                            },
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                onClick = onIgnore,
                            )
                        }
                        if (item.releaseUrl.isNotEmpty()) {
                            DetailActionRow(
                                title = stringResource(Res.string.open_release_page),
                                color = MiuixTheme.colorScheme.primary,
                                onClick = { onOpen(item.releaseUrl) },
                            )
                        }
                        DetailActionRow(
                            title = stringResource(Res.string.remove_tracking),
                            color = MiuixTheme.colorScheme.error,
                            onClick = { confirmingRemove = true },
                        )
                    }
                }
            }
        }
    }
    WindowDialog(
        show = confirmingRemove,
        title = stringResource(Res.string.remove_tracking),
        onDismissRequest = { confirmingRemove = false },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = stringResource(Res.string.remove_tracking_confirm),
                color = MiuixTheme.colorScheme.onSurface,
            )
            Row(modifier = Modifier.fillMaxWidth()) {
                AppTextButton(
                    modifier = Modifier.weight(1f),
                    text = stringResource(Res.string.cancel),
                    onClick = { confirmingRemove = false },
                )
                Spacer(Modifier.width(16.dp))
                AppTextButton(
                    modifier = Modifier.weight(1f),
                    text = stringResource(Res.string.confirm),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    onClick = {
                        confirmingRemove = false
                        onRemove()
                    },
                )
            }
        }
    }
}

@Composable
private fun DetailActionRow(
    title: String,
    color: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
) {
    Text(
        text = title,
        style = MiuixTheme.textStyles.body2,
        color = color,
        modifier = Modifier.fillMaxWidth().clickable { onClick() },
    )
}

