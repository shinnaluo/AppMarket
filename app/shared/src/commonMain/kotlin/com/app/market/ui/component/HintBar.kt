package com.app.market.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 应用内统一提示条。
 *
 * 以前同一类「操作结果」有四种载体：系统 Toast（19 处）、详情页底部浮层、
 * 缩放对话框、通知结果卡，同一个动作在不同页面长得完全不一样。
 * 现在轻结果一律走这里：底部居中一颗胶囊，[HINT_AUTO_DISMISS_MS] 后自动收起，点一下也能收，
 * 由 [HintHost] 在 App 根部统一渲染。
 */
data class Hint(val id: Long, val text: String)

object HintBus {

    private val _current = MutableStateFlow<Hint?>(null)
    val current: StateFlow<Hint?> = _current.asStateFlow()

    private var counter = 0L

    fun show(text: String) {
        if (text.isBlank()) return
        counter += 1
        _current.value = Hint(counter, text)
    }

    fun dismiss(id: Long) {
        val now = _current.value ?: return
        if (now.id == id) _current.value = null
    }
}

/** [HintHost] 是否已经挂上：没挂上时提示退回系统 Toast，避免消息被吞掉。 */
object HintHostAttached {
    var attached: Boolean = false
}

/**
 * 挂在 App 根部，浮在所有页面之上（含底部导航栏）。
 *
 * @param bottomInset 让出底部导航栏的高度，否则胶囊会压在导航栏上。
 */
@Composable
fun HintHost(
    modifier: Modifier = Modifier,
    bottomInset: Dp = 96.dp,
) {
    val hint by HintBus.current.collectAsStateWithLifecycle()
    DisposableEffect(Unit) {
        HintHostAttached.attached = true
        onDispose { HintHostAttached.attached = false }
    }
    LaunchedEffect(hint?.id) {
        val showing = hint ?: return@LaunchedEffect
        delay(HINT_AUTO_DISMISS_MS)
        HintBus.dismiss(showing.id)
    }
    val showing = hint ?: return
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 40.dp, vertical = bottomInset),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Text(
            text = showing.text,
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .background(MiuixTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(AppCorners.Pill))
                .clickable { HintBus.dismiss(showing.id) }
                .padding(horizontal = 18.dp, vertical = 10.dp),
        )
    }
}