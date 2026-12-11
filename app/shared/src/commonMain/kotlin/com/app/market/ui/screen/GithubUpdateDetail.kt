package com.app.market.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.app.market.domain.model.download.DownloadPhase
import com.app.market.domain.model.download.DownloadState
import com.app.market.domain.model.github.GithubFork
import com.app.market.ui.component.MarkdownText
import com.app.market.viewmodel.GithubDiscoverViewModel
import org.koin.compose.viewmodel.koinViewModel
import com.app.market.domain.model.github.GithubUpdate
import com.app.market.domain.model.market.MarketAppInfo
import com.app.market.ui.component.MainTabScaffold
import com.app.market.ui.component.PageVerticalPadding
import com.app.market.ui.component.SectionTitle
import com.app.market.viewmodel.GithubForkViewModel
import com.app.market.viewmodel.GithubUpdatesViewModel
import com.app.market.viewmodel.UpdatesViewModel
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.PullToRefresh
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Clear
import top.yukonga.miuix.kmp.icon.extended.ExpandLess
import top.yukonga.miuix.kmp.icon.extended.ExpandMore
import top.yukonga.miuix.kmp.icon.extended.More
import top.yukonga.miuix.kmp.icon.extended.Ok
import top.yukonga.miuix.kmp.icon.extended.Refresh
import top.yukonga.miuix.kmp.icon.extended.Update
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import com.app.market.ui.component.AppShapes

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
                text = "‹ 返回",
                style = MiuixTheme.textStyles.body1,
                color = MiuixTheme.colorScheme.primary,
                modifier = Modifier.clickable { onBack() },
            )
            Spacer(Modifier.width(14.dp))
            Text(
                text = "应用详情",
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
                            text = "仓库 ${item.app.owner}/${item.app.repo}",
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.clickable { onOpen(item.app.repoUrl) },
                        )
                        Text(
                            text = buildString {
                                append(if (item.installedVersion.isBlank()) "本机未安装" else "本地 ${item.installedVersion}")
                                if (item.tag.isNotEmpty()) append(" · 最新 ${item.tag}")
                            },
                            style = MiuixTheme.textStyles.body2,
                        )
                        Text(
                            text = when {
                                item.error != null -> item.error.orEmpty()
                                item.tag.isEmpty() -> "该仓库还没有发布 Release"
                                item.hasUpdate -> "可更新" + if (item.publishedAt.isNotEmpty()) " · ${item.publishedAt}" else ""
                                item.upToDate -> "已是本地最新" + if (item.publishedAt.isNotEmpty()) " · ${item.publishedAt}" else ""
                                else -> "本机版本未知"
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
                                text = "远端包名 ${item.remotePackage} · versionCode ${item.remoteVersionCode}",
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
                                    AppShapes.Popup,
                                )
                                .clickable(enabled = item.hasRelease) { onDownload() }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = if (item.hasRelease) downloadLabel(downloadState) else "暂无安装包",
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
                    SectionTitle(text = "安装包 · ${item.assets.size} 个文件")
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
                item(key = "notes-title") { SectionTitle(text = "更新内容") }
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
                            title = if (item.app.preferPrerelease) "预发布：开" else "预发布：关",
                            color = MiuixTheme.colorScheme.onSurface,
                            onClick = onTogglePrerelease,
                        )
                        DetailActionRow(
                            title = if (item.app.checkActions) "构建跟踪：开" else "构建跟踪：关",
                            color = MiuixTheme.colorScheme.onSurface,
                            onClick = onToggleActions,
                        )
                        if (item.hasRelease) {
                            DetailActionRow(
                                title = if (item.ignored) "取消忽略 ${item.tag}" else "忽略 ${item.tag}",
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                onClick = onIgnore,
                            )
                        }
                        if (item.releaseUrl.isNotEmpty()) {
                            DetailActionRow(
                                title = "打开 Release 页面",
                                color = MiuixTheme.colorScheme.primary,
                                onClick = { onOpen(item.releaseUrl) },
                            )
                        }
                        DetailActionRow(
                            title = "移除跟踪",
                            color = MiuixTheme.colorScheme.error,
                            onClick = onRemove,
                        )
                    }
                }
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

