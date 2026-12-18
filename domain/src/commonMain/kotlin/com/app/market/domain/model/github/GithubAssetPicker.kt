package com.app.market.domain.model.github

/**
 * Release 附件挑选：一个 Release 挂多个包时，按「能不能装在本机」排序再取第一个。
 *
 * 以前三处调用点都是 `firstOrNull { 名字以 .apk 结尾 }`，选谁完全取决于 GitHub 返回顺序，
 * 于是两种常见的发版方式会直接踩坑：
 * - 同时挂 `app-debug.apk` 和 `app-release.apk`：挑中调试包。debug 签名和正式版不同，
 *   轻则系统报签名冲突，重则真把调试版装上去；
 * - 按 ABI 分包（`arm64-v8a` / `armeabi-v7a` / `x86_64`）：挑到本机没有的架构，
 *   用户只看到一句 INSTALL_FAILED_NO_MATCHING_ABIS，不知道该下哪个。
 *
 * 这里只按文件名打分，不改动任何下载/校验逻辑；同分时保留原始顺序
 * （[maxByOrNull] 取第一个最大值），所以只挂一个包的仓库行为完全不变。
 */
private const val SCORE_DISTRUSTED = -1_000
private const val SCORE_ABI_UNSUPPORTED = -500
private const val SCORE_ABI_PARTIAL = 5
private const val SCORE_ABI_SUPPORTED = 25
private const val SCORE_ABI_RANK_STEP = 10
private const val SCORE_ABI_NEUTRAL = 12
private const val SCORE_RELEASE = 2

/** 名字里出现这些词的包，通常不是给普通用户装的。 */
private val DISTRUSTED_WORDS = listOf("debug", "unsigned", "snapshot", "-ci-")

/** 从附件列表里挑一个最优 APK；一个 APK 都没有返回 null。 */
fun List<GithubAsset>.bestInstallableApk(supportedAbis: List<String>): GithubAsset? =
    pickByScore(suffix = ".apk", supportedAbis = supportedAbis)

/** 优先 APK，退一步取 zip（安装链路会先解包）；都没有返回 null。 */
fun List<GithubAsset>.bestInstallableArtifact(supportedAbis: List<String>): GithubAsset? =
    bestInstallableApk(supportedAbis)
        ?: pickByScore(suffix = ".zip", supportedAbis = supportedAbis)

private fun List<GithubAsset>.pickByScore(suffix: String, supportedAbis: List<String>): GithubAsset? {
    val supported = supportedAbis.map(::normalizeAbi).distinct()
    return filter { it.name.endsWith(suffix, ignoreCase = true) }
        .maxByOrNull { score(it.name, supported) }
}

private fun score(name: String, supported: List<String>): Int {
    val lower = name.lowercase()
    var score = 0
    if (DISTRUSTED_WORDS.any { lower.contains(it) }) score += SCORE_DISTRUSTED
    if (lower.contains("release")) score += SCORE_RELEASE
    val abis = abisIn(name)
    score += when {
        // 桌面端不知道设备架构，按架构筛没有意义，一律中性
        supported.isEmpty() || abis.isEmpty() -> SCORE_ABI_NEUTRAL
        else -> {
            // 设备的首选 ABI 排在 supportedAbis 第一位（Build.SUPPORTED_ABIS 就是从高到低），
            // 让它比第二顺位高出一截：64 位机上不会因为顺序巧合装了 32 位包。
            val rank = supported.indexOfFirst { it in abis }
            when {
                rank >= 0 -> SCORE_ABI_SUPPORTED - rank * SCORE_ABI_RANK_STEP
                abis.any { it in supported } -> SCORE_ABI_PARTIAL
                else -> SCORE_ABI_UNSUPPORTED
            }
        }
    }
    return score
}

/** 系统给的是 arm64-v8a / armeabi-v7a / armeabi / x86_64 / x86 这些写法。 */
private fun normalizeAbi(raw: String): String = when (raw.lowercase().replace('_', '-')) {
    "arm64", "arm64-v8", "aarch64", "v8a" -> "arm64-v8a"
    "arm", "armv7", "v7a", "armeabi", "arm32" -> "armeabi-v7a"
    "amd64" -> "x86-64"
    else -> raw.lowercase().replace('_', '-')
}

/** 文件名里点到了哪些 ABI。分隔符先统一成 `-`，`arm64_v8a` 与 `arm64-v8a` 两种写法都能认。 */
private fun abisIn(name: String): Set<String> {
    val flat = name.lowercase().replace(Regex("[^a-z0-9]+"), "-")
    val result = mutableSetOf<String>()
    if (flat.contains("arm64") || flat.contains("aarch64") || flat.contains("v8a")) {
        result += "arm64-v8a"
    }
    if (flat.contains("armeabi") || flat.contains("armv7") || flat.contains("v7a") || flat.contains("arm32")) {
        result += "armeabi-v7a"
    }
    if (flat.contains("x86-64") || flat.contains("x64") || flat.contains("amd64")) {
        result += "x86-64"
    } else if (flat.contains("x86")) {
        result += "x86"
    }
    if (flat.contains("riscv")) result += "riscv64"
    return result
}