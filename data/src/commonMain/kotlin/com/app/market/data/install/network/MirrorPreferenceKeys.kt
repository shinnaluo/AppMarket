package com.app.market.data.install.network

import com.app.market.data.local.BooleanPreferenceKey
import com.app.market.data.local.StringPreferenceKey

/**
 * 下载线路（GitHub 镜像）的持久化键。
 *
 * 放在 commonMain 而不是跟着 androidMain 的实现走，是因为配置备份（同样在 data 层的
 * commonMain）要读写同一批键：线路开关、「自动择优」、自建线路都属于用户配置，
 * 换机导入必须能带走。
 */
internal object MirrorPreferenceKeys {
    private const val Namespace = "installer_prefs"
    val Enabled = StringPreferenceKey(Namespace, "mirror_enabled")
    val AutoSelect = BooleanPreferenceKey(Namespace, "mirror_auto_select", default = true)
    val Custom = StringPreferenceKey(Namespace, "mirror_custom")
}