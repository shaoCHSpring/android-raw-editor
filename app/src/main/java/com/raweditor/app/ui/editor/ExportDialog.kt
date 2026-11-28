package com.raweditor.app.ui.editor

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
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
            Column {
                Text("格式", style = MaterialTheme.typography.labelMedium)
                ExportFormat.entries.forEach { f ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !exporting) { format = f }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = format == f, onClick = { format = f }, enabled = !exporting)
                        Text(f.label, style = MaterialTheme.typography.bodyMedium)
                    }
                }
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
                    "将以全尺寸解码并应用所有调整后保存",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            Button(onClick = { onExport(format, quality.roundToInt()) }, enabled = !exporting) {
                if (exporting) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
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
