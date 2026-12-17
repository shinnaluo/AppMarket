package com.app.market.ui.component

import androidx.compose.runtime.Composable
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
import com.app.market.resources.download_redirect_insecure
import com.app.market.resources.download_https_only
import org.jetbrains.compose.resources.stringResource

/**
 * 把数据层的原始失败串翻成一句能行动的话。
 *
 * 数据层抛的是「Package download failed: HTTP 404」这种给日志看的信息，原来直接摊在
 * 下载卡片上；这里按模式识别，能说清原因的给原因（文件不存在 / 被限流 / 服务器出错），
 * 说不清的保留原文——宁可露出线索，也不要只说「下载失败」。
 */
@Composable
fun downloadFailureText(raw: String): String {
    val text = raw.trim()
    if (text.isEmpty()) return stringResource(Res.string.download_failed)

    HTTP_STATUS.find(text)?.let { match ->
        val code = match.groupValues[1]
        val hint = when (code.toIntOrNull() ?: 0) {
            401, 403 -> stringResource(Res.string.download_http_denied)
            404, 410 -> stringResource(Res.string.download_http_missing)
            416 -> stringResource(Res.string.download_http_range)
            429 -> stringResource(Res.string.download_http_rate)
            in 500..599 -> stringResource(Res.string.download_http_server)
            else -> stringResource(Res.string.download_http_other)
        }
        return stringResource(Res.string.download_failed_http, code, hint)
    }

    return when {
        text.startsWith("Checksum mismatch") -> stringResource(Res.string.download_bad_checksum)
        text.startsWith("Package redirect left HTTPS") -> stringResource(Res.string.download_redirect_insecure)
        text.startsWith("Only HTTPS package URLs") -> stringResource(Res.string.download_https_only)
        else -> text
    }
}

private val HTTP_STATUS = Regex("HTTP (\\d{3})")