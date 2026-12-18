package com.app.market.data.remote.vivo

import com.app.market.data.repository.vivoSelfPatch
import com.app.market.domain.model.installed.InstalledPackage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * `sfPatchs` 里同一 (目标版本, 基线版本, 旧包哈希) 可能同时存在多种 plan 的记录。
 * 差量合成只支持 plan=3（sfpat21），挑选时必须把 plan 一起纳入筛选，
 * 否则排在前面的 v2 记录会把后面能用的 v3 挡掉，用户白白走全量下载。
 */
class VivoPatchPlanSelectTest {

    private val target = 78005000L
    private val base = 77415000L
    private val oldHash = 96109337L

    @Test
    fun planFilterSkipsEarlierEntryWithAnotherPlan() {
        val raw = "v2_78005000_77415000:24000:4444:96109337," +
            "v3_78005000_77415000:19281:1508331082:96109337"

        // 不指定 plan 时行为保持原样：取第一条命中项。
        assertEquals(2, selectVivoPatch(raw, target, base, oldHash)?.plan)

        // 指定 plan 时要跳过前面的 v2，拿到真正能合成的 v3。
        val picked = requireNotNull(selectVivoPatch(raw, target, base, oldHash, plan = 3))
        assertEquals(3, picked.plan)
        assertEquals(19281L, picked.sizeKiB)
        assertEquals(1508331082L, picked.patchHash)
        assertEquals(oldHash, picked.oldApkHash)
    }

    @Test
    fun planFilterWithoutMatchingEntryFallsBackToFullDownload() {
        val onlyV2 = "v2_78005000_77415000:24000:4444:96109337"
        assertNull(selectVivoPatch(onlyV2, target, base, oldHash, plan = 3))
        assertEquals(2, selectVivoPatch(onlyV2, target, base, oldHash)?.plan)
    }

    @Test
    fun versionOrHashMismatchStillRejected() {
        val raw = "v3_78005000_77415000:19281:1508331082:96109337"
        assertNull(selectVivoPatch(raw, target + 1, base, oldHash, plan = 3))
        assertNull(selectVivoPatch(raw, target, base - 1, oldHash, plan = 3))
        assertNull(selectVivoPatch(raw, target, base, oldHash + 1, plan = 3))
    }

    @Test
    fun malformedTokensAreIgnored() {
        val raw = listOf(
            "v3_78005000_77415000:19281:1508331082", // 少一段
            "v3_78005000:19281:1508331082:96109337", // 版本段不完整
            "v3_78005000_77415000:0:1508331082:96109337", // 体积非法
            "v3_78005000_77415000:19281:x:96109337", // 哈希非数字
            "v3_78005000_77415000:19281:1508331082:96109337",
        ).joinToString(",")

        val descriptors = parseVivoPatchDescriptors(raw)
        assertEquals(1, descriptors.size)
        assertEquals(19281L, descriptors.single().sizeKiB)
    }

    @Test
    fun selfPatchUsesPlanThreeEntryEvenWhenOlderPlanIsListedFirst() {
        val entry = requireNotNull(
            parseVivoSelfUpdateResponse(
                parseVivoObject(
                    """
                    {"retcode":0,"data":{
                      "pkgName":"com.vivo.hiboard","versionCode":78005000,"versionName":"7.80.5.0",
                      "downloadUrl":"https://appupgrade.vivo.com.cn/appDownload?releaseId=44360&pkgName=com.vivo.hiboard",
                      "apkSize":48819180,"apkMd5":"26afdb22c20f135a0a19830ba156a330",
                      "apkSha256":"4121f843af5c4c116956248e24608cad700dbab43e02d82a0cf7c68aa7bafe30",
                      "patch":"v2_78005000_77415000:24000:4444:96109337,v3_78005000_77415000:19281:1508331082:96109337",
                      "patchSize":19744217,"patchMd5":"23629ee6c630663593b6e8153858f6be",
                      "patchSha256":"2fbaf45c61af45652c869edaf12970974d2c52b04d92547941c27f99b1bb15a2"}}
                    """.trimIndent()
                )
            )
        )
        val local = InstalledPackage(
            packageName = "com.vivo.hiboard",
            versionCode = base,
            versionName = "7.74.15.0",
            isSystemApp = false,
            oldApkHash = oldHash.toString(),
            baseApkPath = "/data/app/com.vivo.hiboard/base.apk",
        )

        val patch = requireNotNull(vivoSelfPatch(entry, local))
        assertEquals(3, patch.version)
        assertEquals(19744217L, patch.size)
        assertTrue(
            patch.url.contains("patchFullInfo=v3_78005000_77415000%3A19281%3A1508331082%3A96109337"),
            "实际拼出的补丁地址：${patch.url}",
        )
    }
}