package com.app.market.ui.screen

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.app.market.domain.model.update.IgnoredUpdate
import com.app.market.resources.Res
import com.app.market.resources.ignored_apps
import com.app.market.resources.clear_once_ignored
import com.app.market.resources.ignored_once
import com.app.market.resources.ignored_search_hint
import com.app.market.resources.ignored_permanent
import com.app.market.resources.no_ignored
import com.app.market.resources.no_results
import com.app.market.resources.restore
import com.app.market.resources.system_app_tag
import com.app.market.ui.component.AppCompactButton
import com.app.market.ui.component.AppIcon
import com.app.market.ui.component.CardSegmentContainer
import com.app.market.ui.component.MarketScaffold
import com.app.market.ui.component.PageVerticalPadding
import com.app.market.ui.component.SectionTitle
import com.app.market.ui.util.appDisplayName
import com.app.market.viewmodel.IgnoredAppsViewModel
import org.jetbrains.compose.resources.stringResource
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.app.market.resources.cancel
import com.app.market.resources.clear_once_ignored_confirm
import com.app.market.resources.confirm
import com.app.market.ui.component.AppTextButton
import top.yukonga.miuix.kmp.window.WindowDialog
import top.yukonga.miuix.kmp.basic.ButtonDefaults

@Composable
fun IgnoredAppsScreen(
    viewModel: IgnoredAppsViewModel,
    onOpenDetail: (IgnoredUpdate) -> Unit,
    onBack: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val query by viewModel.query.collectAsStateWithLifecycle()
    // 清空是一次性忽略里唯一的批量破坏性操作，跟「已保存安装包」「更新历史」一样先问一句
    var confirmingClear by remember { mutableStateOf(false) }
    val permanentTitle = stringResource(Res.string.ignored_permanent)
    val permanent = remember(state.permanent, query) {
        state.permanent.filter { it.matches(query) }
    }
    val once = remember(state.once, query) {
        state.once.filter { it.matches(query) }
    }
    val onceTitle = stringResource(Res.string.ignored_once)
    // 搜索无匹配 ≠ 一项都没忽略：前者该说「没有匹配」，后者才是「暂无忽略」
    val emptyHint = if (query.isBlank()) {
        stringResource(Res.string.no_ignored)
    } else {
        stringResource(Res.string.no_results)
    }
    val systemTag = stringResource(Res.string.system_app_tag)

    MarketScaffold(title = stringResource(Res.string.ignored_apps), onBack = onBack) { innerPadding, backdropModifier, scrollBehavior ->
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
            item(key = "search") {
                Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        TextField(
                            value = query,
                            onValueChange = viewModel::setQuery,
                            label = stringResource(Res.string.ignored_search_hint),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (state.once.isNotEmpty()) {
                            Text(
                                text = stringResource(Res.string.clear_once_ignored, state.once.size),
                                style = MiuixTheme.textStyles.footnote1,
                                fontWeight = FontWeight.Bold,
                                color = MiuixTheme.colorScheme.primary,
                                modifier = Modifier
                                    .padding(top = 8.dp)
                                    .clickable { confirmingClear = true },
                            )
                        }
                    }
                }
            }
            ignoredSection(
                title = permanentTitle,
                entries = permanent,
                emptyHint = emptyHint,
                systemTag = systemTag,
                isFirst = true,
                onOpenDetail = onOpenDetail,
                onRestore = { viewModel.removePermanent(it.packageName) },
            )
            ignoredSection(
                title = onceTitle,
                entries = once,
                emptyHint = emptyHint,
                systemTag = systemTag,
                // 一次性忽略是绑在版本号上的：不写版本，用户会误当「这个应用永久不提醒了」
                showVersion = true,
                onOpenDetail = onOpenDetail,
                onRestore = { viewModel.removeOnce(it.packageName) },
            )
        }

    WindowDialog(
        show = confirmingClear,
        title = stringResource(Res.string.clear_once_ignored, state.once.size),
        onDismissRequest = { confirmingClear = false },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = stringResource(Res.string.clear_once_ignored_confirm),
                color = MiuixTheme.colorScheme.onSurface,
            )
            Row(modifier = Modifier.fillMaxWidth()) {
                AppTextButton(
                    modifier = Modifier.weight(1f),
                    text = stringResource(Res.string.cancel),
                    onClick = { confirmingClear = false },
                )
                Spacer(Modifier.width(16.dp))
                AppTextButton(
                    modifier = Modifier.weight(1f),
                    text = stringResource(Res.string.confirm),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    onClick = {
                        confirmingClear = false
                        viewModel.clearOnce()
                    },
                )
            }
        }
    }
    }
}

private fun LazyListScope.ignoredSection(
    title: String,
    entries: List<IgnoredUpdate>,
    emptyHint: String,
    systemTag: String,
    onOpenDetail: (IgnoredUpdate) -> Unit,
    onRestore: (IgnoredUpdate) -> Unit,
    isFirst: Boolean = false,
    showVersion: Boolean = false,
) {
    item(key = "title-$title") {
        SectionTitle(text = title, topPadding = if (isFirst) 0.dp else 20.dp)
    }
    if (entries.isEmpty()) {
        item(key = "card-$title") {
            Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                Text(
                    text = emptyHint,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    style = MiuixTheme.textStyles.main,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }
    } else {
        itemsIndexed(entries, key = { _, entry -> "$title:${entry.packageName}" }) { index, entry ->
            CardSegmentContainer(
                isFirst = index == 0,
                isLast = index == entries.lastIndex,
                modifier = Modifier.animateItem(placementSpec = null),
            ) {
                IgnoredAppRow(
                    entry = entry,
                    systemTag = systemTag,
                    showVersion = showVersion,
                    onOpenDetail = onOpenDetail,
                    onRestore = onRestore,
                )
            }
        }
    }
}

@Composable
private fun IgnoredAppRow(
    entry: IgnoredUpdate,
    systemTag: String,
    onOpenDetail: (IgnoredUpdate) -> Unit,
    onRestore: (IgnoredUpdate) -> Unit,
    showVersion: Boolean = false,
) {
    // 系统应用原来只写「系统应用」，包名整个丢掉，同名应用无从分辨
    val subtitle = buildList {
        if (entry.isSystemApp) add(systemTag)
        add(entry.packageName)
        if (showVersion && entry.versionName.isNotBlank()) add("v${entry.versionName}")
    }.joinToString(" · ")
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onOpenDetail(entry) }
            .padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIcon(
            url = entry.icon,
            contentDescription = appDisplayName(entry.displayName, entry.source),
            size = 48.dp,
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = appDisplayName(entry.displayName, entry.source),
                style = MiuixTheme.textStyles.headline1,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
        AppCompactButton(
            text = stringResource(Res.string.restore),
            onClick = { onRestore(entry) },
            modifier = Modifier.width(70.dp),
        )
    }
}

/** 搜索匹配：名称或包名包含关键词（忽略大小写）。 */
private fun IgnoredUpdate.matches(query: String): Boolean {
    val key = query.trim()
    if (key.isEmpty()) return true
    return displayName.contains(key, true) || packageName.contains(key, true)
}
