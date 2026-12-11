package com.app.market.data.platform

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp

/** Android uses the platform TLS stack required by vendor risk control. */
fun createAndroidHttpClient(): HttpClient = HttpClient(OkHttp) {
    installSharedHttp()
    // OkHttp 默认每域名只 5 个并发，GitHub 检测开到 12 路也会被卡成长队；
    // 放开到 32，并发上限交给各调用点自己的信号量控制。
    engine {
        config {
            // 用 Builder 上的 dispatcher(...) 方法，避免和外层引擎配置的 dispatcher 属性重名
            dispatcher(
                okhttp3.Dispatcher().apply {
                    maxRequests = 64
                    maxRequestsPerHost = 32
                },
            )
            // 息屏/切后台的一次 DNS 抖动不该把整轮检测打成红色：解析失败退避重试，成功结果短时缓存
            dns(ResilientDns)
        }
    }
}
