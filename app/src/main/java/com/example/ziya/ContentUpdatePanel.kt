package com.example.ziya

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Content-only updates: no model credentials, APK download, or executable code. */
@Composable
internal fun ContentUpdatePanel(
    version: Long,
    updatedAt: String?,
    checkedAt: String?,
    status: String,
    checking: Boolean,
    pendingVersion: Long?,
    onCheck: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("设置 · 内容更新") },
        text = {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(if (version == 0L) "本机内容版本：内置内容（0）" else "本机内容版本：$version")
                Text("本机内容更新时间：${updatedAt ?: "随应用提供"}")
                Text("最近检查：${checkedAt ?: "尚未检查"}")
                pendingVersion?.let { Text("已下载版本：$it，回到探索页后启用。") }
                Text(status)
                if (checking) LinearProgressIndicator(Modifier.fillMaxWidth())
                Text("仅更新汉字和故事内容，不更新应用程序。没有网络时也能使用已有内容，学习进度会保留。")
            }
        },
        confirmButton = {
            TextButton(enabled = !checking, onClick = onCheck) {
                Text(if (checking) "正在检查…" else "检查更新")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("关闭") } }
    )
}
