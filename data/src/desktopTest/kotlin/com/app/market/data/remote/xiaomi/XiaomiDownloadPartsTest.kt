package com.app.market.data.remote.xiaomi

import com.app.market.domain.exception.MarketException
import com.app.market.domain.model.download.DownloadPart
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * 下载包体这一段的两个纯函数。
 *
 * 守着两件事：
 *  1. base 一定要排在第一位，否则安装器会把某个 split 写成 base.apk；
 *  2. apks 非空但一条地址都没有时，必须在解析处就报「无 APK 包体 / 服务端原因」，
 *     不能把空 url 放到下载器里。
 */
class XiaomiDownloadPartsTest {

    private fun part(name: String, type: String, url: String = "https://cdn/$name.apk", size: Long = 100L) =
        DownloadPart(name = name, type = type, url = url, size = size)

    @Test
    fun baseMovesToFrontWhateverComesFirst() {
        val split = part("config.arm64_v8a", "split")
        val base = part("base", "base")

        assertEquals(listOf("base", "config.arm64_v8a"), canonicalizeXiaomiParts(listOf(split, base)).map { it.name })
        // 已经是 base 打头：原样返回，不重建列表
        assertEquals(listOf("base", "config.arm64_v8a"), canonicalizeXiaomiParts(listOf(base, split)).map { it.name })
    }

    @Test
    fun baseIsFoundByNameOrTypeAlone() {
        val split = part("config.xxhdpi", "split")
        val byName = part("base", "-")
        assertEquals("base", canonicalizeXiaomiParts(listOf(split, byName)).first().name)

        val byType = part("-", "base")
        assertEquals("base", canonicalizeXiaomiParts(listOf(split, byType)).first().type)
    }

    @Test
    fun noBaseLeavesTheListUntouched() {
        val first = part("config.arm64_v8a", "split")
        val second = part("config.xxhdpi", "split")
        assertEquals(listOf(first, second), canonicalizeXiaomiParts(listOf(first, second)))
        assertTrue(canonicalizeXiaomiParts(emptyList()).isEmpty())
    }

    @Test
    fun missingDownloadAddressFailsEarlyWithServerReason() {
        // 一条地址都没有（apks 里只有元信息）：以前会把空 url 的占位 part 交给下载器
        val blank = listOf(part("base", "base", url = ""))
        val error = assertFailsWith<MarketException> { requireUsableDownloadPart(blank, "该版本暂不可下载") }
        assertEquals("下载失败: 该版本暂不可下载", error.message)

        // 服务端没给原因时用固定文案
        val empty = assertFailsWith<MarketException> { requireUsableDownloadPart(emptyList(), "") }
        assertEquals("下载失败: 无 APK 包体", empty.message)

        // 有任意一条可用地址就放行（split 有地址、base 没地址也算有包体，交给下游按地址挑）
        requireUsableDownloadPart(listOf(part("base", "base", url = ""), part("config", "split")), "x")
    }

    @Test
    fun serverReasonPrefersUnfitnessThenErrorThenMessage() {
        assertEquals("a", noApkBodyReason(kotlinx.serialization.json.buildJsonObject {
            put("unfitnessDesc", kotlinx.serialization.json.JsonPrimitive("a"))
            put("errorDesc", kotlinx.serialization.json.JsonPrimitive("b"))
            put("message", kotlinx.serialization.json.JsonPrimitive("c"))
        }))
        assertEquals("b", noApkBodyReason(kotlinx.serialization.json.buildJsonObject {
            put("errorDesc", kotlinx.serialization.json.JsonPrimitive("b"))
            put("message", kotlinx.serialization.json.JsonPrimitive("c"))
        }))
        assertEquals("c", noApkBodyReason(kotlinx.serialization.json.buildJsonObject {
            put("message", kotlinx.serialization.json.JsonPrimitive("c"))
        }))
        assertEquals("", noApkBodyReason(kotlinx.serialization.json.buildJsonObject { }))
    }
}