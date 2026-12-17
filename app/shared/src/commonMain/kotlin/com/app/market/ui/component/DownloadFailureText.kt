package com.app.market.ui.component

import androidx.compose.runtime.Composable
import com.app.market.domain.model.install.InstallFailureCode
import com.app.market.resources.Res
import com.app.market.resources.download_bad_checksum
import com.app.market.resources.download_failed
import com.app.market.resources.download_failed_http
import com.app.market.resources.download_http_denied
import com.app.market.resources.download_http_missing
import com.app.market.resources.download_http_other
import com.app.market.resources.download_http_range
import com.app.market.resources.download_http_rate
import com.app.market.resources.download_http_server
import com.app.market.resources.download_https_only
import com.app.market.resources.download_redirect_insecure
import com.app.market.resources.install_failed_cancelled
import com.app.market.resources.install_failed_integrity
import com.app.market.resources.install_failed_network
import com.app.market.resources.install_failed_root
import com.app.market.resources.install_failed_session
import com.app.market.resources.install_failed_shizuku_denied
import com.app.market.resources.install_failed_shizuku_missing
import com.app.market.resources.install_failed_storage
import com.app.market.resources.install_failed_third_party
import com.app.market.resources.install_failed_unknown_sources
import org.jetbrains.compose.resources.stringResource

/**
 * 把一次失败翻成一句能行动的话。
 *
 * 顺序是「先具体、后归类」：原文里能认出 HTTP 状态、摘要不符、协议不合规这类硬信息，
 * 就优先用它（信息量最大）；认不出来的再按 [InstallFailureCode] 归类说人话；
 * 都没有才退到「失败」两个字。数据层的中文长句只作最后的兜底，不再直接当主文案。
 */
@Composable
fun downloadFailureText(raw: String, code: InstallFailureCode? = null): String {
    val text = raw.trim()
    detailFailureText(text)?.let { return it }
    installFailureText(code)?.let { return it }
    return text.ifBlank { stringResource(Res.string.download_failed) }
}

/** 原文里能认出的具体原因；认不出返回 null。 */
@Composable
fun detailFailureText(text: String): String? {
    if (text.isEmpty()) return null
    HTTP_STATUS.find(text)?.let { match ->
        val status = match.groupValues[1]
        val hint = when (status.toIntOrNull() ?: 0) {
            401, 403 -> stringResource(Res.string.download_http_denied)
            404, 410 -> stringResource(Res.string.download_http_missing)
            416 -> stringResource(Res.string.download_http_range)
            429 -> stringResource(Res.string.download_http_rate)
            in 500..599 -> stringResource(Res.string.download_http_server)
            else -> stringResource(Res.string.download_http_other)
        }
        return stringResource(Res.string.download_failed_http, status, hint)
    }
    return when {
        text.startsWith("Checksum mismatch") -> stringResource(Res.string.download_bad_checksum)
        text.startsWith("Package redirect left HTTPS") -> stringResource(Res.string.download_redirect_insecure)
        text.startsWith("Only HTTPS package URLs") -> stringResource(Res.string.download_https_only)
        else -> null
    }
}

/** 错误归类对应的文案；UNKNOWN 与 null 返回 null（交给原文兜底）。 */
@Composable
fun installFailureText(code: InstallFailureCode?): String? = when (code) {
    InstallFailureCode.UNKNOWN_SOURCES_PERMISSION -> stringResource(Res.string.install_failed_unknown_sources)
    InstallFailureCode.SHIZUKU_UNAVAILABLE -> stringResource(Res.string.install_failed_shizuku_missing)
    InstallFailureCode.SHIZUKU_PERMISSION_DENIED -> stringResource(Res.string.install_failed_shizuku_denied)
    InstallFailureCode.ROOT_UNAVAILABLE -> stringResource(Res.string.install_failed_root)
    InstallFailureCode.THIRD_PARTY_UNAVAILABLE -> stringResource(Res.string.install_failed_third_party)
    InstallFailureCode.NETWORK -> stringResource(Res.string.install_failed_network)
    InstallFailureCode.STORAGE -> stringResource(Res.string.install_failed_storage)
    InstallFailureCode.INTEGRITY -> stringResource(Res.string.install_failed_integrity)
    InstallFailureCode.SESSION -> stringResource(Res.string.install_failed_session)
    InstallFailureCode.CANCELLED -> stringResource(Res.string.install_failed_cancelled)
    InstallFailureCode.UNKNOWN, null -> null
}

private val HTTP_STATUS = Regex("HTTP (\\d{3})")
