package com.raweditor.app.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment

@Composable
fun PasteDialog(count: Int, onDismiss: () -> Unit, onApply: (Boolean) -> Unit) {
    var include by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("粘贴到 $count 张照片？") },
        text = {
            Column {
                Text("将替换所选照片的光效、色彩和曲线。原始文件不变。")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(include, { include = it })
                    Text("同时替换裁剪、旋转和翻转")
                }
            }
        },
        confirmButton = { TextButton(onClick = { onApply(include) }) { Text("应用") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } })
}
