package com.app.market.ui.component

import top.yukonga.miuix.kmp.basic.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle

/**
 * 极简 Markdown 渲染：Release 说明里最常见的标题、加粗、行内代码、链接、列表、
 * 引用和代码块。不追求完整规范，够把 GitHub 的 release notes 读顺即可。
 */
@Composable
fun MarkdownText(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Text(
        text = renderMarkdown(text, color),
        style = style,
        color = color,
        modifier = modifier,
    )
}

/** 纯文本模型的渲染，方便在没有 Compose 的地方复用（比如测试）。 */
fun renderMarkdown(raw: String, linkColor: Color = Color.Unspecified): AnnotatedString = buildAnnotatedString {
    val lines = raw.replace("\r\n", "\n").split('\n')
    var inCode = false
    lines.forEachIndexed { index, line ->
        val trimmed = line.trim()
        when {
            trimmed.startsWith("```") -> inCode = !inCode
            inCode -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace)) { append(line) }
            trimmed.startsWith("#") -> {
                val level = trimmed.takeWhile { it == '#' }.length.coerceAtMost(3)
                val content = trimmed.dropWhile { it == '#' }.trim()
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(content) }
                if (level >= 2) append("")
            }
            trimmed.startsWith("> ") -> withStyle(SpanStyle(fontStyle = androidx.compose.ui.text.font.FontStyle.Italic)) {
                append(trimmed.removePrefix("> "))
            }
            trimmed.startsWith("- ") || trimmed.startsWith("* ") || trimmed.startsWith("+ ") ->
                append("• ").also { appendInline(trimmed.drop(2), linkColor) }
            trimmed.matches(Regex("^\\d+\\.\\s.*")) -> appendInline(trimmed, linkColor)
            trimmed == "---" || trimmed == "***" -> append("————")
            else -> appendInline(line, linkColor)
        }
        if (index != lines.lastIndex) append("\n")
    }
}

private fun AnnotatedString.Builder.appendInline(line: String, linkColor: Color) {
    var rest = line
    val boldRegex = Regex("\\*\\*(.+?)\\*\\*")
    val codeRegex = Regex("`([^`]+)`")
    val linkRegex = Regex("\\[(.+?)]\\((.+?)\\)")
    while (rest.isNotEmpty()) {
        val boldHit = boldRegex.find(rest)
        val codeHit = codeRegex.find(rest)
        val linkHit = linkRegex.find(rest)
        val candidates: List<Pair<Int, Pair<String, MatchResult>>> = listOfNotNull(
            boldHit?.let { it.range.first to ("bold" to it) },
            codeHit?.let { it.range.first to ("code" to it) },
            linkHit?.let { it.range.first to ("link" to it) },
        )
        val best = candidates.minByOrNull { it.first }
        if (best == null) {
            append(rest)
            return
        }
        val start = best.first
        val kind = best.second.first
        val match = best.second.second
        if (start > 0) append(rest.substring(0, start))
        when (kind) {
            "bold" -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(match.groupValues[1]) }
            "code" -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace)) { append(match.groupValues[1]) }
            else -> withStyle(SpanStyle(color = linkColor, fontWeight = FontWeight.Medium)) {
                append(match.groupValues[1])
            }
        }
        rest = rest.substring(match.range.last + 1)
    }
}
