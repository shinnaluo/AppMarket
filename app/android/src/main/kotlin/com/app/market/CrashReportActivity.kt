package com.app.market

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.io.File

/**
 * 崩溃报告页。
 *
 * 跑在独立进程 `:crash` 里，主进程崩掉之后它还能起来：把 `crash-last.txt` 里的堆栈铺开，
 * 用户截图或点「复制」就能把现场发出来，省掉「装个 adb 连电脑」这一步。
 */
class CrashReportActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val text = runCatching { File(filesDir, "crash-last.txt").readText() }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: "没有找到崩溃记录（crash-last.txt 为空）"
        val body = TextView(this).apply {
            this.text = text
            textSize = 11f
            // 等宽字体：帧号对齐，截图或复制出来更好读
            typeface = android.graphics.Typeface.MONOSPACE
            setTextIsSelectable(true)
            setPadding(40, 40, 40, 40)
        }
        val scroll = ScrollView(this).apply { addView(body) }
        val copy = Button(this).apply {
            this.text = "复制"
            setOnClickListener {
                val ok = runCatching {
                    val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("crash", text))
                }.isSuccess
                // 复制完给个反馈，不然点下去没有任何反应，看着像没生效
                android.widget.Toast.makeText(
                    this@CrashReportActivity,
                    if (ok) "已复制到剪贴板" else "复制失败，可长按文本手动选择",
                    android.widget.Toast.LENGTH_SHORT,
                ).show()
            }
        }
        val close = Button(this).apply {
            this.text = "关闭"
            setOnClickListener { finish() }
        }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            addView(copy)
            addView(close)
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(scroll, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
            addView(bar)
        }
        setContentView(root)
    }
}
