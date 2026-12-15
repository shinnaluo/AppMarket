package com.app.market.ui.util

import android.content.pm.PackageManager
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.drawable.toBitmap

@Composable
actual fun rememberApkIcon(uri: String): ImageBitmap? {
    if (uri.isBlank()) return null
    val context = LocalContext.current
    return remember(uri) {
        runCatching {
            val manager = context.packageManager
            if (uri.startsWith("content://")) {
                context.contentResolver.openFileDescriptor(Uri.parse(uri), "r")?.use { descriptor ->
                    return@runCatching iconFromPath(manager, "/proc/self/fd/${descriptor.fd}")
                }
                null
            } else {
                iconFromPath(manager, uri)
            }
        }.getOrNull()
    }
}

private fun iconFromPath(manager: PackageManager, path: String): ImageBitmap? = runCatching {
    val info = manager.getPackageArchiveInfo(path, 0) ?: return null
    val application = info.applicationInfo ?: return null
    application.sourceDir = path
    application.publicSourceDir = path
    application.loadIcon(manager).toBitmap(96, 96).asImageBitmap()
}.getOrNull()
