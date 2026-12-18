package com.app.market.data.remote.honor

import com.app.market.domain.model.profile.MarketProfile
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * sysVersion / magicVersion 是协议里的版本号字段，统一成三段数字。
 * 以前 magicVersion 为空时返回 ".0.0"（开头一个孤零零的点），"10.0." 会原样留下尾点。
 */
class HonorSysVersionTest {

    @Test
    fun blankMagicVersionFallsBackToThreeZeroSegments() {
        assertEquals("0.0.0", honorSysVersion(profile().copy(magicVersion = "")))
        assertEquals("0.0.0", honorSysVersion(profile().copy(magicVersion = "   ")))
        assertEquals("0.0.0", honorSysVersion(profile().copy(magicVersion = "MagicOS_")))
    }

    @Test
    fun everyResultHasThreeNumericSegments() {
        assertEquals("10.0.0", honorSysVersion(profile().copy(magicVersion = "MagicOS_10.0.0")))
        assertEquals("9.0.0", honorSysVersion(profile().copy(magicVersion = "9")))
        assertEquals("8.1.0", honorSysVersion(profile().copy(magicVersion = "8.1")))
        assertEquals("7.2.3", honorSysVersion(profile().copy(magicVersion = "7.2.3.4")))
        assertEquals("10.0.0", honorSysVersion(profile().copy(magicVersion = "10.0.")))
        assertEquals("0.0.0", honorSysVersion(profile().copy(magicVersion = ".")))
        for (raw in listOf("", "9", "8.1", "7.2.3.4", "10.0.", ".", "MagicOS_10")) {
            val value = honorSysVersion(profile().copy(magicVersion = raw))
            assertEquals(3, value.split('.').size, "magicVersion=$raw 归一化成了 $value")
            assertEquals(true, value.split('.').all { it.isNotEmpty() }, "magicVersion=$raw 归一化成了 $value")
        }
    }

    private fun profile() = MarketProfile(
        co = "CN",
        la = "zh",
        lo = "CN",
        cpuArchitecture = "arm64-v8a",
        device = "example-device",
        model = "Example model",
        os = "16",
        osV2 = "MagicOS_10.0.0",
        androidVersion = "16",
        sdk = "36",
        resolution = "1264*2800",
        densityDpi = "560",
        densityScaleFactor = "3.5",
        miuiBigVersionCode = "",
        miuiBigVersionName = "",
        osBigVersionCode = "10",
        osBigVersionName = "MagicOS 10.0.0",
        marketVersion = "160107301",
        pageConfigVersion = "",
        webResVersion = "",
        hybridFrameworkVersion = "",
        buildId = "example-build",
        instanceId = "11111111-2222-3333-4444-555555555555",
        hasGMSCore = "false",
        supportedIslandVersion = "",
        hman = "HONOR",
        htype = "example-device",
        spreadModelName = "Example model",
        deliveryCountry = "CN",
        roamingCountry = "CN",
        osVer = "16",
        magicVersion = "MagicOS_10.0.0",
        androidApiVersion = "36",
        apkVer = "160107301",
        apkVerName = "16.1.7.301",
        language = "zh_CN",
        dpi = "560",
        cpu = "arm64-v8a",
        supportGms = "0",
        terminalType = "1",
        honorDeviceMode = "1",
        honorIsParallelSpace = "1",
        honorUserType = "0",
    )
}