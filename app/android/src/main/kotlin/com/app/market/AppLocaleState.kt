package com.app.market

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

/**
 * 应用内语言。
 *
 * 选定的语言同步写在本地 SharedPreferences 里，因为 attachBaseContext 阶段拿不到异步的偏好存储；
 * 再用它包一层 Context，让 Compose 资源解析走到对应的 values-xx。
 * 空串表示跟随系统。
 */
object AppLocaleState {
    private const val PREFS = "app_locale"
    private const val KEY = "tag"

    @Volatile
    private var cached: String? = null

    fun tag(context: Context): String = cached ?: runCatching {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "").orEmpty()
    }.getOrDefault("").also { cached = it }

    /** 记下新语言；返回 true 表示有变化，调用方需要重建界面。 */
    fun update(context: Context, value: String): Boolean {
        if (value == tag(context)) return false
        cached = value
        runCatching {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY, value)
                .apply()
        }
        return true
    }

    /** 按选定语言给 [base] 套一层资源配置；跟随系统时原样返回。 */
    fun wrap(base: Context): Context {
        val value = tag(base)
        if (value.isBlank()) return base
        val locale = runCatching { Locale.forLanguageTag(value) }.getOrNull() ?: return base
        if (locale.language.isBlank()) return base
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        return runCatching { base.createConfigurationContext(config) }.getOrDefault(base)
    }
}
