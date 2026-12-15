package com.app.market.viewmodel

/**
 * 当前界面是不是英文。
 *
 * 数据层自己拼了一批中文业务提示（「需要先填写 GitHub 令牌」「荣耀未收录该应用」等），
 * 中文界面里正好，但切成英文后这些句子会原样漏出来。这里只记一个开关，
 * 由应用层在语言就绪时写入；[friendlyErrorMessage] 据此把含中文的业务消息换成通用兜底。
 */
object AppTextLocale {
    @Volatile
    private var english: Boolean = false

    /** 应用层在语言就绪时调用；中文界面保持 false，数据层的中文句子照常显示。 */
    fun setEnglish(value: Boolean) {
        english = value
    }

    internal val isEnglish: Boolean get() = english

    /** 句子里含中日韩统一表意文字：够用来判断「这句是中文拼的」而不误伤英文原文。 */
    internal fun looksChinese(text: String): Boolean =
        text.any { it in '\u4e00'..'\u9fff' }
}