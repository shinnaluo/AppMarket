package com.app.market.viewmodel

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MarketErrorSentenceTest {

    @Test
    fun notListedBecomesStoreSentence() {
        assertEquals(
            "HONOR Store doesn't list this app",
            marketErrorSentence("荣耀未收录该应用"),
        )
        assertEquals(
            "vivo Store doesn't list this app",
            marketErrorSentence("vivo 未返回该应用的有效信息"),
        )
    }

    @Test
    fun httpStatusIsKept() {
        assertEquals(
            "OPPO Store returned HTTP 500",
            marketErrorSentence("OPPO 服务器返回异常状态 HTTP 500"),
        )
    }

    @Test
    fun missingPackageSaysDownloadLink() {
        assertEquals(
            "TapTap didn't provide a download link",
            marketErrorSentence("TapTap 暂未提供该应用的安装包"),
        )
        assertEquals(
            "HONOR Store didn't provide a download link",
            marketErrorSentence("荣耀未提供可下载的 APK"),
        )
    }

    @Test
    fun tokenAndUsernameHaveActionableHints() {
        assertEquals(
            "Add your GitHub token in Settings first",
            marketErrorSentence("需要先填写 GitHub 令牌（至少 repo 权限）"),
        )
        assertEquals(
            "Fill in your GitHub username first",
            marketErrorSentence("请填写 GitHub 用户名"),
        )
    }

    @Test
    fun unparseableFallsBackToNull() {
        assertNull(marketErrorSentence("当前不需要快进"))
        assertNull(marketErrorSentence("Samsung 付费应用需要 Galaxy Store 账号，当前不支持购买"))
    }
}