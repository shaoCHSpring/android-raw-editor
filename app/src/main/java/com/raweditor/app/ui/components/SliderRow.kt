package com.raweditor.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlin.math.roundToInt

enum class Rail { Light, Temperature, Tint, Chroma }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    displayValue: String = (value * 100).roundToInt().let { if (it == 0) "0" else String.format(Locale.US, "%+d", it) },
    rail: Rail = Rail.Light,
    defaultValue: Float = 0f,
    onValueChangeFinished: (() -> Unit)? = null,
    onValueChange: (Float) -> Unit,
) {
    val change = rememberUpdatedState(onValueChange)
    val colors = MaterialTheme.colorScheme
    val accent = colors.primary
    val spectrum = when (rail) {
        Rail.Temperature -> listOf(Color(0xFF599EFF), Color(0xFFAFD4F8), Color(0xFFE5E3D9), Color(0xFFF9BE61), Color(0xFFFF903E))
        Rail.Tint -> listOf(Color(0xFF43C88F), Color(0xFFABD9A4), Color(0xFFC9C8CA), Color(0xFFDA94CE), Color(0xFFE455B7))
        Rail.Chroma -> listOf(colors.outline, colors.onSurfaceVariant, accent, Color(0xFF499BEC), Color(0xFFAF75E8))
        Rail.Light -> null
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp)
            .pointerInput(defaultValue) { detectTapGestures(onDoubleTap = { change.value(defaultValue) }) },
            verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Text(displayValue, style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.SemiBold,
                color = if (value == defaultValue) colors.onSurfaceVariant else accent)
        }
        Slider(
            value = value, valueRange = range, onValueChange = onValueChange,
            onValueChangeFinished = onValueChangeFinished,
            modifier = Modifier.fillMaxWidth().height(42.dp).semantics { contentDescription = label },
            thumb = {
                Canvas(Modifier.size(22.dp)) {
                    drawCircle(Color.Black.copy(.25f), 10.dp.toPx(), center + Offset(0f, 1.dp.toPx()))
                    drawCircle(Color.White, 9.dp.toPx())
                    drawCircle(Color(0xFF384445), 8.dp.toPx(), style = Stroke(1.5.dp.toPx()))
                }
            },
            track = {
                Canvas(Modifier.fillMaxWidth().height(16.dp)) {
                    val left = Offset(0f, center.y)
                    val right = Offset(size.width, center.y)
                    val fraction = (value - range.start) / (range.endInclusive - range.start)
                    val pos = Offset(size.width * fraction, center.y)
                    if (spectrum != null) {
                        drawLine(Brush.horizontalGradient(spectrum), left, right, 4.dp.toPx(), StrokeCap.Round)
                    } else {
                        drawLine(colors.outline.copy(.58f), left, right, 3.dp.toPx(), StrokeCap.Round)
                        drawLine(accent, center, pos, 3.dp.toPx(), StrokeCap.Round)
                    }
                    val tick = Offset(0f, 5.dp.toPx())
                    drawLine(colors.onSurfaceVariant, center - tick, center + tick, 1.dp.toPx(), StrokeCap.Round)
                }
            },
        )
    }
}
