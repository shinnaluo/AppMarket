package com.app.market.platform

import androidx.compose.runtime.Composable

/**
 * 备份文件的系统选择器：返回一个「点一下弹选择框」的函数。
 * 选到文件后通过 [onPicked] 回传（文件名 to 内容）；用户取消或读取失败回传 null。
 */
@Composable
expect fun rememberBackupFilePicker(onPicked: (Pair<String, String>?) -> Unit): () -> Unit
