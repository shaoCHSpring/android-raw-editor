package com.raweditor.app.ui.editor

import com.raweditor.app.ui.components.ChoiceBar
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Checkbox
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.input.KeyboardType
import com.raweditor.app.data.ExportOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.raweditor.app.data.ExportFormat
import kotlin.math.roundToInt

@Composable
fun ExportDialog(
    exporting: Boolean,
    initialFormat: ExportFormat = ExportFormat.Jpeg,
    initialQuality: Int = 95,
    count: Int = 1,
    onExport: (ExportOptions) -> Unit,
    onDismiss: () -> Unit,
) {
    var format by remember { mutableStateOf(initialFormat) }
    var quality by remember { mutableFloatStateOf(initialQuality.toFloat()) }

    var name by remember { mutableStateOf("") }
    var size by remember { mutableStateOf("") }
    var mark by remember { mutableStateOf("") }
    var exif by remember { mutableStateOf(true) }
    val valid = size.isBlank() || (size.toIntOrNull() ?: 0) in 64..65535
    AlertDialog(
        onDismissRequest = { if (!exporting) onDismiss() },
        title = { Text(if (count > 1) "导出 $count 张照片" else "导出成片") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                ChoiceBar(ExportFormat.entries, format, { it.name.uppercase() }, enabled = !exporting) { format = it }
                Text(format.label, Modifier.padding(vertical = 12.dp),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (format == ExportFormat.Jpeg) {
                    Text("质量：${quality.roundToInt()}%", style = MaterialTheme.typography.labelMedium)
                    Slider(
                        value = quality,
                        onValueChange = { quality = it },
                        valueRange = 60f..100f,
                        enabled = !exporting,
                    )
                }
                OutlinedTextField(size, { size = it.filter(Char::isDigit).take(5) },
                    label = { Text("长边像素 · 留空为原尺寸") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    isError = !valid, enabled = !exporting, modifier = Modifier.fillMaxWidth())
                Text(if (valid) "保留比例，不放大原图" else "请输入 64 至 65535",
                    color = if (valid) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 6.dp))
                OutlinedTextField(name, { name = it.take(56) }, enabled = !exporting,
                    label = { Text(if (count > 1) "文件名前缀 · 自动编号" else "文件名 · 不含扩展名") },
                    placeholder = { Text("原文件名_edited") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(mark, { mark = it.take(64) }, enabled = !exporting,
                    label = { Text("右下角文字水印 · 可选") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(exif, { exif = it }, enabled = !exporting)
                    Text("保留 EXIF 拍摄信息")
                }
                Text("仅写入可读取的相机、镜头、时间和曝光参数，不含定位及序列号。",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            Button(onClick = {
                onExport(ExportOptions(format, quality.roundToInt(), size.toIntOrNull() ?: 0, name, mark, exif))
            }, enabled = !exporting && valid) {
                if (exporting) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    Text("正在导出", Modifier.padding(start = 8.dp))
                } else {
                    Text("导出")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !exporting) { Text("取消") }
        },
    )
}
