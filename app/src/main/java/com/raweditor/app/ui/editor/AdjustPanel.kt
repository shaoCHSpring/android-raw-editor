package com.raweditor.app.ui.editor

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.raweditor.app.model.EditParameters
import com.raweditor.app.ui.components.SliderRow
import com.raweditor.app.ui.components.Rail
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** 基础调整面板：曝光/色彩 */
@Composable
fun AdjustPanel(
    params: EditParameters,
    color: Boolean,
    onParam: ((EditParameters) -> EditParameters) -> Unit,
) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(top = 12.dp)) {
        if (!color) {
            SliderRow(
                "曝光", params.exposure, -4f..4f,
                String.format(Locale.US, "%+.2f EV", params.exposure),
            ) { v -> onParam { it.copy(exposure = v) } }
            SliderRow("对比度", params.contrast, -1f..1f) { v -> onParam { it.copy(contrast = v) } }
            SliderRow("高光", params.highlights, -1f..1f) { v -> onParam { it.copy(highlights = v) } }
            SliderRow("阴影", params.shadows, -1f..1f) { v -> onParam { it.copy(shadows = v) } }
            SliderRow("白色", params.whites, -1f..1f) { v -> onParam { it.copy(whites = v) } }
            SliderRow("黑色", params.blacks, -1f..1f) { v -> onParam { it.copy(blacks = v) } }
        } else {
            SliderRow(
                "色温", params.temperature, -1f..1f,
                if (params.temperature == 0f) "原片" else "≈ ${params.temperatureKelvin().roundToInt()} K",
                rail = Rail.Temperature,
                onValueChangeFinished = {
                    // 松手时靠近 0 就自动归零，保证"拉回去能恢复原片白平衡"
                    if (abs(params.temperature) < 0.04f) onParam { it.copy(temperature = 0f) }
                },
            ) { v -> onParam { it.copy(temperature = v) } }
            SliderRow(
                "色调", params.tint, -1f..1f, rail = Rail.Tint,
                onValueChangeFinished = {
                    if (abs(params.tint) < 0.04f) onParam { it.copy(tint = 0f) }
                },
            ) { v -> onParam { it.copy(tint = v) } }
            SliderRow("自然饱和度", params.vibrance, -1f..1f, rail = Rail.Chroma) { v -> onParam { it.copy(vibrance = v) } }
            SliderRow("饱和度", params.saturation, -1f..1f, rail = Rail.Chroma) { v -> onParam { it.copy(saturation = v) } }
        }
        Text(
            "双击参数名复位",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
        )
    }
}
