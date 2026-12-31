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
    picking: Boolean,
    onPicker: () -> Unit,
    auto: (String)->Unit,
    onParam: ((EditParameters) -> EditParameters) -> Unit,
) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(top = 4.dp)) {
        if (!color) {
            androidx.compose.foundation.layout.Row(Modifier.padding(horizontal=16.dp)) {
                androidx.compose.material3.FilledTonalButton(onClick={auto("曝光")},modifier=Modifier.weight(1f)) { Text("自动曝光") }
                androidx.compose.material3.FilledTonalButton(onClick={auto("调色")},modifier=Modifier.padding(start=8.dp).weight(1f)) { Text("自动调色") }
            }
            SliderRow(
                "曝光", params.exposure, -4f..4f,
                String.format(Locale.US, "%+.2f EV", params.exposure), inputScale = 1f,
            ) { v -> onParam { it.copy(exposure = v) } }
            SliderRow("对比度", params.contrast, -1f..1f) { v -> onParam { it.copy(contrast = v) } }
            SliderRow("高光", params.highlights, -1f..1f) { v -> onParam { it.copy(highlights = v) } }
            SliderRow("阴影", params.shadows, -1f..1f) { v -> onParam { it.copy(shadows = v) } }
            SliderRow("白色", params.whites, -1f..1f) { v -> onParam { it.copy(whites = v) } }
            SliderRow("黑色", params.blacks, -1f..1f) { v -> onParam { it.copy(blacks = v) } }
            SliderRow("清晰度", params.clarity, -1f..1f) { v -> onParam { it.copy(clarity = v) } }
            SliderRow("去朦胧", params.dehaze, -1f..1f) { v -> onParam { it.copy(dehaze = v) } }
            val f = params.finish
            Optics(params,6..9,onParam)
            SliderRow("锐化", f.sharp, 0f..1f) { v -> onParam { it.copy(finish=it.finish.copy(sharp=v)) } }
            SliderRow("明度降噪", f.luma, 0f..1f) { v -> onParam { it.copy(finish=it.finish.copy(luma=v)) } }
            SliderRow("彩色降噪", f.chroma, 0f..1f) { v -> onParam { it.copy(finish=it.finish.copy(chroma=v)) } }
            SliderRow("暗角", f.vignette, -1f..1f) { v -> onParam { it.copy(finish=it.finish.copy(vignette=v)) } }
            SliderRow("胶片颗粒", f.grain, 0f..1f) { v -> onParam { it.copy(finish=it.finish.copy(grain=v)) } }
            SliderRow("颗粒大小", f.grainSize, 0f..1f, defaultValue=.35f) { v -> onParam { it.copy(finish=it.finish.copy(grainSize=v)) } }
        } else {
            androidx.compose.material3.FilledTonalButton(
                onClick = onPicker, modifier = Modifier.padding(horizontal = 16.dp)
            ) { Text(if (picking) "取消取色" else "白平衡吸管") }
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
            GradingPanel(params, onParam)
            Optics(params,0..5,onParam)
        }
        Text(
            "点击数值输入 · 长按名称临时关闭 · 双击复位",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
        )
    }
}
