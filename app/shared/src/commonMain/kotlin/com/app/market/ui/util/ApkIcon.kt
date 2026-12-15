package com.app.market.ui.util

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ImageBitmap

/** 直接从落盘的安装包里读启动图标；不是 APK、读不到或损坏时返回 null。 */
@Composable
expect fun rememberApkIcon(uri: String): ImageBitmap?
