package com.app.market.platform

import androidx.compose.runtime.Composable
import java.io.File
import javax.swing.JFileChooser

@Composable
actual fun rememberBackupFilePicker(onPicked: (Pair<String, String>?) -> Unit): () -> Unit = {
    val chooser = JFileChooser().apply {
        dialogTitle = "选择备份文件"
        fileSelectionMode = JFileChooser.FILES_ONLY
    }
    if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) {
        val file = chooser.selectedFile
        onPicked(runCatching { file.name to file.readText() }.getOrNull())
    } else {
        onPicked(null)
    }
}
