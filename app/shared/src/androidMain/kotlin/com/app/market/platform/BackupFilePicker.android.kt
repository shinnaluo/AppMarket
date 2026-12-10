package com.app.market.platform

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

@Composable
actual fun rememberBackupFilePicker(onPicked: (Pair<String, String>?) -> Unit): () -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) {
            onPicked(null)
            return@rememberLauncherForActivityResult
        }
        val text = runCatching {
            context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
        }.getOrNull()
        val name = uri.lastPathSegment?.substringAfterLast('/') ?: "backup.json"
        onPicked(text?.let { name to it })
    }
    return {
        // 有些 ROM 不给 json 单独的类型，所以放开到 text/* 和任意文件
        launcher.launch(arrayOf("application/json", "text/plain", "application/octet-stream", "*/*"))
    }
}
