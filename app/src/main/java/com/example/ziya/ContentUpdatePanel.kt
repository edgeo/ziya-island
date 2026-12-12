package com.example.ziya

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp

/** Parent settings for content updates and manual app downloads. */
@Composable
internal fun ContentUpdatePanel(
    version: Long,
    updatedAt: String?,
    checkedAt: String?,
    status: String,
    checking: Boolean,
    pendingVersion: Long?,
    onCheck: () -> Unit,
    onDismiss: () -> Unit,
    onOpenParentPages: (() -> Unit)? = null,
) {
    val uriHandler = LocalUriHandler.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("家长设置") },
        text = {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(if (version == 0L) "本机内容版本：内置内容（0）" else "本机内容版本：$version")
                Text("本机内容更新时间：${updatedAt ?: "随应用提供"}")
                Text("最近检查：${checkedAt ?: "尚未检查"}")
                pendingVersion?.let { Text("已下载版本：$it，离开当前课程后启用。") }
                Text(status)
                if (checking) LinearProgressIndicator(Modifier.fillMaxWidth())
                Text("仅更新汉字和故事内容，不更新应用程序。没有网络时也能使用已有内容，学习进度会保留。")
                Text("应用版本：${BuildConfig.VERSION_NAME}")
                TextButton(onClick = {
                    uriHandler.openUri("https://github.com/edgeo/ziya-island/releases/latest/download/ziya-island.apk")
                }) {
                    Text("下载应用更新")
                }
                Text("从 GitHub 下载完成后，请确认安装更新，学习进度会保留。")
            }
        },
        confirmButton = {
            TextButton(enabled = !checking, onClick = onCheck) {
                Text(if (checking) "正在检查…" else "检查内容更新")
            }
        },
        dismissButton = {
            Row {
                if (onOpenParentPages != null) {
                    TextButton(onClick = onOpenParentPages) { Text("家长页面") }
                }
                TextButton(onClick = onDismiss) { Text("关闭") }
            }
        }
    )
}
