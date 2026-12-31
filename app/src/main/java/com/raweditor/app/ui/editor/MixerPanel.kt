package com.raweditor.app.ui.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.raweditor.app.model.*
import com.raweditor.app.ui.components.SliderRow
import kotlin.math.roundToInt

@Composable
fun HistoryButton(redo: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val label = if (redo) "重做" else "撤销"
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.semantics { contentDescription = label }) {
        val ink = LocalContentColor.current
        Canvas(Modifier.size(24.dp)) {
            val u = size.width / 24f
            scale(if (redo) -1f else 1f, 1f) {
                val arrow = Path().apply {
                    moveTo(9*u, 4*u); lineTo(3*u, 10*u); lineTo(9*u, 16*u)
                    moveTo(3*u, 10*u); lineTo(13*u, 10*u)
                    cubicTo(18*u, 10*u, 21*u, 13*u, 21*u, 19*u)
                }
                drawPath(arrow, ink, style = Stroke(2*u, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
    }
}

@Composable
fun MixerPanel(params: EditParameters, onParam: ((EditParameters) -> EditParameters) -> Unit) {
    var index by remember { mutableIntStateOf(0) }
    val active = HueRange.entries[index]
    val current = params.hsl[index]
    val neutral = HslBand()
    val ink = MaterialTheme.colorScheme.onSurface
    val centerHue = active.degrees.toFloat()
    fun swatch(shift: Float) = Color.hsl((centerHue + shift + 360f) % 360f, .8f, .61f)
    fun update(change: (HslBand) -> HslBand) {
        onParam { p ->
            p.copy(hsl = p.hsl.mapIndexed { i, band -> if (i == index) change(band) else band })
        }
    }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp)) {
            HueRange.entries.forEachIndexed { i, range ->
                val selected = index == i
                val changed = params.hsl[i] != neutral
                val color = Color.hsl(range.degrees.toFloat(), .8f, .61f)
                Box(Modifier.weight(1f).height(48.dp)
                    .selectable(selected, role = Role.RadioButton) { index = i }
                    .semantics { contentDescription = range.label + "色" + if (changed) "，已调整" else "" },
                    contentAlignment = Alignment.Center) {
                    Canvas(Modifier.size(30.dp)) {
                        val radius = size.minDimension * .48f
                        drawCircle(color, radius * .74f)
                        if (selected) drawCircle(ink, radius, style = Stroke(1.6.dp.toPx()))
                        if (changed) drawCircle(ink, 1.7.dp.toPx(), center + Offset(0f, radius + 4.dp.toPx()))
                    }
                }
            }
        }
        key(index) {
            SliderRow(active.label + "色 · 色相", current.hue, -1f..1f,
                ((current.hue * 30).roundToInt()).toString() + "°", inputScale = 30f,
                gradient = listOf(swatch(-30f), swatch(0f), swatch(30f))) { v -> update { it.copy(hue = v) } }
            SliderRow("饱和度", current.saturation, -1f..1f,
                gradient = listOf(Color.Gray, swatch(0f))) { v -> update { it.copy(saturation = v) } }
            SliderRow("明度", current.lightness, -1f..1f,
                gradient = listOf(Color(0xff38383c), swatch(0f), Color.White)) { v -> update { it.copy(lightness = v) } }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.End) {
            TextButton(enabled = current != neutral, onClick = { update { neutral } }) { Text("重置" + active.label + "色") }
            TextButton(enabled = params.hsl != EditParameters.neutralHsl, onClick = {
                onParam { it.copy(hsl = EditParameters.neutralHsl) }
            }) { Text("重置全部分色") }
        }
    }
}
