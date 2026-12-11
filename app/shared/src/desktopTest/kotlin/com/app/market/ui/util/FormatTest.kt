package com.app.market.ui.util

import kotlin.test.Test
import kotlin.test.assertEquals

class FormatTest {
    private val zhThresholds = listOf(10_000L, 100_000_000L, 100_000_000L)
    private val zhUnits = listOf("万", "亿", "亿")

    @Test
    fun scaledCountKeepsSmallNumbersAsIs() {
        assertEquals("", scaledCount(0, zhThresholds, zhUnits))
        assertEquals("9999", scaledCount(9_999, zhThresholds, zhUnits))
    }

    @Test
    fun scaledCountUsesWanAndYi() {
        assertEquals("5万", scaledCount(50_000, zhThresholds, zhUnits))
        assertEquals("2192.3万", scaledCount(21_923_487L, zhThresholds, zhUnits))
        assertEquals("2.5亿", scaledCount(250_000_000L, zhThresholds, zhUnits))
    }

    @Test
    fun scaledCountSupportsEnglishUnits() {
        val thresholds = listOf(1_000L, 1_000_000L, 1_000_000_000L)
        val units = listOf("K", "M", "B")
        assertEquals("999", scaledCount(999, thresholds, units))
        assertEquals("21.9M", scaledCount(21_923_487L, thresholds, units))
        assertEquals("2.5B", scaledCount(2_500_000_000L, thresholds, units))
    }

    @Test
    fun summaryJoinsCategoryAndInstalls() {
        assertEquals(
            "经营策略 | 2192.3万次安装",
            summaryJoin("经营策略", "2192.3万次安装", "开发者", "com.example.beauty"),
        )
    }

    @Test
    fun summaryFallsBackWhenStoreMetadataIsAbsent() {
        assertEquals("开发者", summaryJoin("", null, "开发者", "com.example.app"))
        assertEquals("com.example.app", summaryJoin("", null, "", "com.example.app"))
    }
}
