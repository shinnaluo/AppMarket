package com.app.market.data.github

import com.app.market.domain.model.github.compareVersion
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 版本比较的标签前缀：`Release-1.2.3`、`AppMarket-v1.2.3` 这种发版标签，
 * 以前第一段是纯文字，和已装版本的数字段比字典序（"r" > "1"），
 * 于是装的就是这一版也一直提示「有新版本」——和当年 `16-2.6.0` 前缀是同一类问题。
 */
class VersionCompareTest {

    @Test
    fun textLabelPrefixIsNotPartOfTheVersion() {
        assertEquals(0, compareVersion("Release-2.10.93", "2.10.93"))
        assertEquals(0, compareVersion("AppMarket-v2.10.93", "2.10.93"))
        assertEquals(0, compareVersion("market_v1.2.3", "1.2.3"))
        // 剥掉前缀之后仍然要比大小
        assertTrue(compareVersion("Release-2.10.94", "2.10.93") > 0)
        assertTrue(compareVersion("Release-2.10.92", "2.10.93") < 0)
    }

    @Test
    fun existingPrefixesStillWork() {
        assertEquals(0, compareVersion("v2.10.93", "2.10.93"))
        assertEquals(0, compareVersion("16-2.6.0", "2.6.0"))
        assertEquals(0, compareVersion("2.6.0-20240101", "2.6.0"))
        assertEquals(0, compareVersion("2.0", "2.0.0"))
        assertEquals(0, compareVersion("1.2.3.0", "1.2.3"))
        assertTrue(compareVersion("1.2.3.1", "1.2.3") > 0)
    }

    @Test
    fun prereleaseIsStillOlderThanTheSameRelease() {
        assertTrue(compareVersion("2.10.90-rc1", "2.10.90") < 0)
        assertTrue(compareVersion("2.10.90", "2.10.90-rc1") > 0)
        assertTrue(compareVersion("2.0-beta", "2.0") < 0)
    }

    @Test
    fun comparisonIsSymmetric() {
        val pairs = listOf(
            "Release-2.10.93" to "2.10.93",
            "AppMarket-v2.10.94" to "2.10.93",
            "2.10.90-rc1" to "2.10.90",
            "1.2.3.1" to "1.2.3",
            "2.0" to "2.0.0",
        )
        for ((a, b) in pairs) {
            val forward = compareVersion(a, b).coerceIn(-1, 1)
            val backward = compareVersion(b, a).coerceIn(-1, 1)
            assertEquals(-forward, backward, "$a 与 $b 的比较不对称")
        }
    }
}