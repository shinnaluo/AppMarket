package com.app.market.ui.screen

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.app.market.domain.model.github.GithubUpdate
import com.app.market.ui.component.MainTabScaffold
import com.app.market.ui.component.PageVerticalPadding
import com.app.market.ui.component.SectionTitle
import com.app.market.viewmodel.GithubUpdatesViewModel
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

/**
 * GitHub 页 · 软件更新子页。
 *
 * 跟踪列表按仓库维护：填 owner/repo（或整条链接）+ 已安装包名，检查时取该仓库最新 Release，
 * 与本地已装版本对比后展示；APK 资源按 Assets 列表给出直链，点击用浏览器打开。
 */
@Composable
fun GithubUpdatesTab(
    viewModel: GithubUpdatesViewModel,
    bottomPadding: Dp,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showAdd by remember { mutableStateOf(false) }
    var repoInput by remember { mutableStateOf("") }
    var packageInput by remember { mutableStateOf("") }
    var labelInput by remember { mutableStateOf("") }

    MainTabScaffold(
        title = "GitHub 软件更新",
        actions = {
            Text(
                text = if (state.loading) "检查中…" else "刷新",
                fontWeight = FontWeight.Bold,
                color = MiuixTheme.colorScheme.primary,
                modifier = Modifier
                    .clickable(interactionSource = null, indication = null) { viewModel.check() }
                    .padding(horizontal = 12.dp),
            )
        },
    ) { topPadding, backdropModifier, scrollBehavior ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().then(backdropModifier).scrollEndHaptic().overScrollVertical()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            contentPadding = PaddingValues(
                top = topPadding + PageVerticalPadding,
                bottom = bottomPadding + PageVerticalPadding,
            ),
        ) {
            item {
                Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (showAdd) "收起添加" else "添加仓库",
                            style = MiuixTheme.textStyles.body1,
                            modifier = Modifier.weight(1f).clickable { showAdd = !showAdd },
                        )
                        Text(
                            text = "${state.items.count { it.hasRelease }} / ${state.items.size}",
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                    if (showAdd) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            TextField(
                                value = repoInput,
                                onValueChange = { repoInput = it },
                                label = "仓库（owner/repo 或链接）",
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            TextField(
                                value = packageInput,
                                onValueChange = { packageInput = it },
                                label = "已安装包名（如 com.example.app）",
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            TextField(
                                value = labelInput,
                                onValueChange = { labelInput = it },
                                label = "显示名称（可空）",
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Text(
                                text = "保存并检查",
                                fontWeight = FontWeight.Bold,
                                color = MiuixTheme.colorScheme.primary,
                                modifier = Modifier
                                    .clickable {
                                        viewModel.add(repoInput, packageInput, labelInput)
                                        repoInput = ""
                                        packageInput = ""
                                        labelInput = ""
                                        showAdd = false
                                    }
                                    .padding(vertical = 8.dp),
                            )
                        }
                    }
                }
            }

            if (state.items.isEmpty() && state.checked) {
                item {
                    Text(
                        text = "还没有跟踪任何 GitHub 仓库。添加后这里会列出各仓库最新 Release。",
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                    )
                }
            } else {
                item { SectionTitle(text = "跟踪的仓库") }
                items(state.items, key = { it.app.key }) { item ->
                    GithubUpdateCard(item, onOpen = viewModel::openUrl, onRemove = viewModel::remove)
                }
            }
        }
    }
}

@Composable
private fun GithubUpdateCard(
    item: GithubUpdate,
    onOpen: (String) -> Unit,
    onRemove: (String) -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = item.app.label,
                    style = MiuixTheme.textStyles.body1,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                if (item.prerelease) {
                    Text(
                        text = "预发布",
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.primary,
                    )
                }
            }
            Text(
                text = "${item.app.owner}/${item.app.repo} · ${item.app.packageName}",
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            when {
                item.error != null -> Text(
                    text = item.error.orEmpty(),
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.error,
                )
                item.tag.isEmpty() -> Text(
                    text = "该仓库还没有发布 Release",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                else -> {
                    Text(
                        text = listOf(item.tag, item.publishedAt).filter { it.isNotEmpty() }.joinToString(" · "),
                        style = MiuixTheme.textStyles.body2,
                    )
                    if (item.notes.isNotEmpty()) {
                        Text(
                            text = item.notes,
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            maxLines = 3,
                        )
                    }
                    if (item.assets.isNotEmpty()) {
                        Text(
                            text = "APK 资源：" + item.assets.joinToString("、") { it.name },
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            maxLines = 2,
                        )
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp), modifier = Modifier.padding(top = 6.dp)) {
                if (item.releaseUrl.isNotEmpty()) {
                    Text(
                        text = "打开 Release",
                        style = MiuixTheme.textStyles.footnote1,
                        fontWeight = FontWeight.Bold,
                        color = MiuixTheme.colorScheme.primary,
                        modifier = Modifier.clickable { onOpen(item.releaseUrl) },
                    )
                }
                Text(
                    text = "移除跟踪",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.clickable { onRemove(item.app.key) },
                )
            }
        }
    }
}
