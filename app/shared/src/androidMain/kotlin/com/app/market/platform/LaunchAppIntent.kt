package com.app.market.platform

import android.content.Context
import android.content.Intent

/** 通知点击要拉起主界面；shared 不认识 MainActivity，由 app 模块注入工厂。 */
object LaunchAppIntent {
    var factory: ((Context) -> Intent)? = null

    fun create(context: Context): Intent =
        factory?.invoke(context) ?: Intent().setPackage(context.packageName)
}
