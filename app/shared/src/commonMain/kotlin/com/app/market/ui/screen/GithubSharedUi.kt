package com.app.market.ui.screen

import com.app.market.domain.model.github.CheckFailure
import com.app.market.resources.Res
import com.app.market.resources.check_err_timeout
import com.app.market.resources.check_err_connect
import com.app.market.resources.check_err_dns
import com.app.market.resources.fork_err_network_line
import com.app.market.resources.fork_err_timeout
import com.app.market.resources.fork_err_other
import com.app.market.resources.fork_err_missing
import com.app.market.resources.fork_err_token
import com.app.market.resources.fork_err_rate_limit
import com.app.market.resources.fork_err_line
import org.jetbrains.compose.resources.stringResource
import com.app.market.resources.copy
import com.app.market.resources.dl_downloaded_full
import com.app.market.resources.downloading_short
import com.app.market.resources.dl_failed_full
import com.app.market.resources.install
import com.app.market.resources.dl_install_full
import com.app.market.resources.dl_installing_full
import com.app.market.resources.dl_installing_short
import com.app.market.resources.dl_paused_full
import com.app.market.resources.download_paused
import com.app.market.resources.dl_queued_full
import com.app.market.resources.dl_queued_short
import com.app.market.resources.dl_update_short
import com.app.market.resources.download
import com.app.market.resources.open
import com.app.market.resources.retry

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
import com.app.market.ui.util.formatSize

/**
 * 下载按钮文案的唯一实现：列表胶囊传 [compact] = true 用短文案，详情用长文案。
 * 之前 GithubScreen 里还有一份 updatePillLabel，同一组状态两套措辞，已合并到这里。
 */
@Composable
internal fun downloadLabel(state: DownloadState?, compact: Boolean = false): String = when {
    state == null -> if (compact) stringResource(Res.string.dl_update_short) else stringResource(Res.string.dl_install_full)
    state.phase == DownloadPhase.DOWNLOADING -> {
        val pct = state.progress ?: 0
        if (compact) "$pct%" else stringResource(Res.string.downloading_short) + " $pct%"
    }
    state.phase == DownloadPhase.PAUSED -> if (compact) stringResource(Res.string.download_paused) else stringResource(Res.string.dl_paused_full)
    state.phase == DownloadPhase.QUEUED -> if (compact) stringResource(Res.string.dl_queued_short) else stringResource(Res.string.dl_queued_full)
    state.phase == DownloadPhase.INSTALLING -> if (compact) stringResource(Res.string.dl_installing_short) else stringResource(Res.string.dl_installing_full)
    state.phase == DownloadPhase.DOWNLOADED -> if (compact) stringResource(Res.string.install) else stringResource(Res.string.dl_downloaded_full)
    state.phase == DownloadPhase.FAILED -> if (compact) stringResource(Res.string.retry) else stringResource(Res.string.dl_failed_full)
    else -> if (compact) stringResource(Res.string.dl_update_short) else stringResource(Res.string.dl_install_full)
}

@Composable
internal fun AssetRow(
    asset: com.app.market.domain.model.github.GithubAsset,
    onDownload: () -> Unit,
    onOpen: (String) -> Unit,
    onCopy: ((String) -> Unit)? = null,
) {
    val isApk = asset.name.endsWith(".apk", ignoreCase = true)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp)
            .background(MiuixTheme.colorScheme.surfaceContainer, AppShapes.Small)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = asset.name,
                style = MiuixTheme.textStyles.footnote1,
                maxLines = 1,
            )
            Text(
                text = formatSize(asset.size),
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
        if (onCopy != null) {
            Text(
                text = stringResource(Res.string.copy),
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.padding(start = 10.dp).clickable { onCopy(asset.url) },
            )
        }
        Text(
            text = if (isApk) stringResource(Res.string.download) else stringResource(Res.string.open),
            style = MiuixTheme.textStyles.footnote1,
            fontWeight = FontWeight.Bold,
            color = MiuixTheme.colorScheme.primary,
            modifier = Modifier
                .padding(start = 12.dp)
                .clickable { if (isApk) onDownload() else onOpen(asset.url) },
        )
    }
}

@Composable
internal fun checkFailureText(raw: String): String {
    // 新格式：仓库层给出机器可读编码（net_dns / timeout / rate_limit …），界面只翻译
    val kind = CheckFailure.kindOf(raw)
    val detail = CheckFailure.detailOf(raw)
    if (kind != null) {
        return when (kind) {
            CheckFailure.DNS -> stringResource(Res.string.check_err_dns, detail)
            CheckFailure.CONNECT -> stringResource(Res.string.check_err_connect, detail)
            CheckFailure.TIMEOUT -> stringResource(Res.string.check_err_timeout)
            CheckFailure.RATE_LIMIT ->
                stringResource(Res.string.fork_err_line, stringResource(Res.string.fork_err_rate_limit), detail)
            CheckFailure.AUTH ->
                stringResource(Res.string.fork_err_line, stringResource(Res.string.fork_err_token), detail)
            CheckFailure.NOT_FOUND ->
                stringResource(Res.string.fork_err_line, stringResource(Res.string.fork_err_missing), detail)
            CheckFailure.UNKNOWN ->
                stringResource(Res.string.fork_err_line, stringResource(Res.string.fork_err_other), detail)
        }
    }
    // 旧缓存里存的还是纯中文句子，按原样兜底（不再作为主判定路径）
    val text = raw.lowercase()
    val legacy = when {
        "403" in text || "rate limit" in text || "限额" in text || "限流" in raw ->
            stringResource(Res.string.fork_err_rate_limit)
        "401" in text || "bad credentials" in text || "令牌" in text ->
            stringResource(Res.string.fork_err_token)
        "404" in text || "not found" in text || "找不到" in raw ->
            stringResource(Res.string.fork_err_missing)
        "超时" in raw || "timeout" in text -> stringResource(Res.string.fork_err_timeout)
        "解析不到" in raw || "连不上" in raw || "network" in text ||
            "unable to resolve" in text || "connection" in text ->
            return stringResource(Res.string.fork_err_network_line, raw)
        else -> null
    }
    return if (legacy != null) stringResource(Res.string.fork_err_line, legacy, raw) else stringResource(Res.string.fork_err_other)
}
