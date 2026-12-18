package com.app.market.data.remote.samsung

import com.app.market.domain.model.profile.SamsungStoreRegion
import io.ktor.http.Url
import io.ktor.http.encodeURLParameter

internal data class SamsungRegionContext(
    val selection: SamsungStoreRegion,
    val generation: Long,
    val countryUrl: String,
    val mcc: String,
    val mnc: String,
    val csc: String,
    val countryCode: String,
    val lang: String,
)

internal data class SamsungProductRef(
    val productId: String,
    val guid: String,
    val region: SamsungStoreRegion,
    val generation: Long,
    val linkProduct: Boolean = false,
    val tencentLastInterface: String = "",
) {
    fun toLink(): String = buildString {
        append("appmarket-samsung://product?")
        append("productId=").append(productId.encodeURLParameter())
        append("&guid=").append(guid.encodeURLParameter())
        append("&region=").append(region.name.lowercase())
        append("&generation=").append(generation)
        append("&linkProduct=").append(if (linkProduct) "1" else "0")
        if (tencentLastInterface.isNotBlank()) {
            append("&last=").append(tencentLastInterface.encodeURLParameter())
        }
    }

    companion object {
        fun parse(raw: String): SamsungProductRef? = runCatching {
            val url = Url(raw)
            if (url.protocol.name != "appmarket-samsung" || url.host != "product") return null
            val productId = url.parameters["productId"].orEmpty()
            val guid = url.parameters["guid"].orEmpty()
            if (productId.isBlank() && guid.isBlank()) return null
            SamsungProductRef(
                productId = productId,
                guid = guid,
                region = if (url.parameters["region"] == "global") {
                    SamsungStoreRegion.GLOBAL
                } else {
                    SamsungStoreRegion.CHINA
                },
                generation = url.parameters["generation"]?.toLongOrNull() ?: 0L,
                linkProduct = url.parameters["linkProduct"] == "1",
                tencentLastInterface = url.parameters["last"].orEmpty(),
            )
        }.getOrNull()
    }
}

internal data class SamsungProduct(
    val values: Map<String, String>,
    val ref: SamsungProductRef,
)

/**
 * 搜索结果要连「这页是否还有下一页」一起给出：分页判断必须看服务端返回的原始条数，
 * 不能用过滤（去广告/不可安装项、去重）之后的条数，否则一页被筛掉几条就会被误判成末页。
 */
internal data class SamsungSearchResult(
    val products: List<SamsungProduct>,
    val hasMore: Boolean,
)

internal data class SamsungProductDetail(
    val main: Map<String, String>,
    val overview: Map<String, String>,
    val ref: SamsungProductRef,
)

internal data class SamsungDownload(
    val values: Map<String, String>,
    val ref: SamsungProductRef,
)
