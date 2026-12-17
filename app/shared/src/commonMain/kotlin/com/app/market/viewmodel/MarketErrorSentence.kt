package com.app.market.viewmodel

/**
 * 数据层自拼的中文业务句，在英文界面下的替身。
 *
 * 各商店实现（荣耀 / 华为 / OPPO / vivo / Samsung / TapTap / 豌豆荚）里 90 多处
 * `MarketException("...")` 都是中文直写，中文界面刚好，切英文后原句漏出来比「出错了」更糟，
 * 所以 [friendlyErrorMessage] 干脆整句换成兜底——代价是英文用户永远看不到失败原因。
 *
 * 这里按「站点 + 失败类型」把常见几类还原成一句英文：商店名、HTTP 状态码、是没收录还是没给下载，
 * 都比一句通用的 "Something went wrong" 有用。认不出来的仍返回 null，交给兜底。
 */
internal fun marketErrorSentence(raw: String): String? {
    if ("令牌" in raw) return "Add your GitHub token in Settings first"
    if ("用户名" in raw) return "Fill in your GitHub username first"

    val store = storeLabel(raw) ?: "The store"
    httpStatus(raw)?.let { return "$store returned HTTP $it" }

    if ("未收录" in raw || "未返回该应用" in raw || "未返回应用" in raw) {
        return "$store doesn't list this app"
    }
    val lacksFile = "未提供" in raw || "未返回" in raw || "拿不到" in raw
    val fileWord = "下载" in raw || "APK" in raw || "apk" in raw || "安装包" in raw
    if (lacksFile && fileWord) return "$store didn't provide a download link"

    if ("解析" in raw || "格式" in raw || "无效" in raw || "不一致" in raw || "非预期" in raw) {
        return "$store returned an unexpected response"
    }
    return null
}

/** 商店名（英文界面用的品牌写法）。句子里的中文自述决定了是哪一家。 */
private fun storeLabel(raw: String): String? = when {
    "荣耀" in raw -> "HONOR Store"
    "华为" in raw -> "Huawei AppGallery"
    "OPPO" in raw || "oppo" in raw -> "OPPO Store"
    "vivo" in raw || "Vivo" in raw -> "vivo Store"
    "Samsung" in raw || "三星" in raw -> "Galaxy Store"
    "TapTap" in raw -> "TapTap"
    "豌豆荚" in raw -> "Wandoujia"
    "GitHub" in raw -> "GitHub"
    else -> null
}

/** 句子里的 HTTP 状态码，如「荣耀服务器返回异常状态 HTTP 500」。 */
private fun httpStatus(raw: String): Int? {
    val match = HTTP_IN_TEXT.find(raw) ?: return null
    return match.groupValues[1].toIntOrNull()?.takeIf { it in 100..599 }
}

private val HTTP_IN_TEXT = Regex("HTTP (\\d{3})")