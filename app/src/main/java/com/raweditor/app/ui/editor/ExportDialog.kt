package com.raweditor.app.ui.editor

import com.raweditor.app.ui.components.ChoiceBar
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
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
    onExport: (ExportFormat, Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var format by remember { mutableStateOf(initialFormat) }
    var quality by remember { mutableFloatStateOf(initialQuality.toFloat()) }

    AlertDialog(
        onDismissRequest = { if (!exporting) onDismiss() },
        title = { Text("导出成片") },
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
                Text(
                    "按原始分辨率解码，应用调整和裁剪后另存。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            Button(onClick = { onExport(format, quality.roundToInt()) }, enabled = !exporting) {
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
