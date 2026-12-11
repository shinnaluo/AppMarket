package com.app.market.domain.model.github

/**
 * 检测失败的机器可读分类。
 *
 * 以前界面靠中文字面量（"限额" / "超时" / "解析不到"）猜失败原因，
 * 一旦切到英文界面或改了文案，分类立刻失效，全部退化成「对比失败」。
 * 现在由仓库层给出结论编码，界面只负责翻译，文案怎么改都不影响判断。
 *
 * 线上形态是 `编码|细节`，例如 `net_dns|api.github.com`；
 * 旧缓存里没有「|」的纯中文串会自动走 [kindOf] 返回 null 的老路径。
 */
enum class CheckFailure(val code: String) {
    DNS("net_dns"),
    CONNECT("net_connect"),
    TIMEOUT("timeout"),
    RATE_LIMIT("rate_limit"),
    AUTH("auth"),
    NOT_FOUND("not_found"),
    UNKNOWN("unknown"),
    ;

    companion object {
        private val byCode = entries.associateBy { it.code }

        fun of(code: String): CheckFailure? = byCode[code]

        fun format(kind: CheckFailure, detail: String): String =
            if (detail.isBlank()) kind.code else "${kind.code}|$detail"

        fun kindOf(raw: String): CheckFailure? = of(raw.substringBefore('|'))

        fun detailOf(raw: String): String = if ('|' in raw) raw.substringAfter('|') else raw

        /** 网络类失败：值得在批次末尾补跑一轮。 */
        fun isNetwork(raw: String): Boolean =
            kindOf(raw) == DNS || kindOf(raw) == CONNECT || kindOf(raw) == TIMEOUT

        fun isAuth(raw: String): Boolean = kindOf(raw) == AUTH
    }
}