package com.app.market.viewmodel

import com.app.market.domain.model.github.CheckFailure
import io.ktor.client.plugins.HttpRequestTimeoutException
import kotlinx.io.IOException

/**
 * 把异常转成能给用户看的一句话。
 *
 * 直接 `error.message` 有两个问题：网络层抛的 `IOException` / 请求超时，message 是
 * 「Unable to resolve host "…": No address associated with hostname」这类英文技术文本，
 * 中文界面里突然冒一行英文；而业务层自己拼的中文提示（如「该应用未上架」）又必须原样保留。
 *
 * 所以这里只吃掉“确定是传输问题”的那几类，其余（含空 message）按 [fallback] 兜底，
 * 业务消息一律不改写。
 */
internal fun Throwable.friendlyErrorMessage(fallback: String): String {
    val raw = message?.takeIf { it.isNotBlank() }
    return when {
        this is HttpRequestTimeoutException -> fallback
        this is IOException -> fallback
        raw == null -> fallback
        // 仓库层给的机器可读编码（`auth|401` / `rate_limit|403` …）不是业务句子，
        // 不能原样抛给用户；界面翻译只在 Composable 层做，这里统一收成通用兜底。
        isCheckFailureCode(raw) -> fallback
        // 英文界面下别把数据层的中文业务句子原样抛出来：那半句中文比「出错了」更难读。
        // 但直接退成兜底又等于「什么都不告诉用户」，先按站点 + 失败类型翻成一句英文
        AppTextLocale.isEnglish && AppTextLocale.looksChinese(raw) -> marketErrorSentence(raw) ?: fallback
        // 平台实现没套 kotlinx.io 的异常时，靠关键字识别，避免英文原句漏出去
        looksLikeTransportFailure(raw) -> fallback
        else -> raw
    }
}

/** 识别 `CheckFailure` 编码（`code|detail` 或纯 `code`），编码集合以 domain 枚举为准。 */
private fun isCheckFailureCode(raw: String): Boolean {
    val head = raw.substringBefore('|')
    return CheckFailure.entries.any { it.code == head }
}

private val TRANSPORT_HINTS = listOf(
    "unable to resolve host",
    "failed to connect",
    "connection reset",
    "connection refused",
    "software caused connection abort",
    "timeout",
    "timed out",
    "ssl",
    "handshake",
    "unexpected end of stream",
)

private fun looksLikeTransportFailure(text: String): Boolean {
    val lower = text.lowercase()
    return TRANSPORT_HINTS.any { it in lower }
}