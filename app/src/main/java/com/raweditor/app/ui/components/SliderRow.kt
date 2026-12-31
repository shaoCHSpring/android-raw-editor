package com.raweditor.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.runtime.*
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlin.math.roundToInt

val LocalHold = staticCompositionLocalOf<((Boolean)->Unit)?> { null }

class AdjustFocus {
    var active by mutableStateOf<String?>(null)
    var fine by mutableStateOf(false)
}
val LocalFocus=staticCompositionLocalOf<AdjustFocus?> { null }

enum class Rail { Light, Temperature, Tint, Chroma }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    displayValue: String = (value * 100).roundToInt().let { if (it == 0) "0" else String.format(Locale.US, "%+d", it) },
    rail: Rail = Rail.Light,
    gradient: List<Color>? = null,
    inputScale: Float = 100f,
    defaultValue: Float = 0f,
    onValueChangeFinished: (() -> Unit)? = null,
    onValueChange: (Float) -> Unit,
) {
    val focus=LocalFocus.current
    val hold=LocalHold.current
    var anchor by remember { mutableStateOf<Float?>(null) }
    val change = rememberUpdatedState(onValueChange)
    var editing by remember { mutableStateOf(false) }
    if (editing) NumberDialog(label, value, range, inputScale, rail == Rail.Temperature,
        { editing = false }) {
        change.value(it)
        editing = false
    }
    val colors = MaterialTheme.colorScheme
    val accent = colors.primary
    val spectrum = gradient ?: when (rail) {
        Rail.Temperature -> listOf(Color(0xFF599EFF), Color(0xFFAFD4F8), Color(0xFFE5E3D9), Color(0xFFF9BE61), Color(0xFFFF903E))
        Rail.Tint -> listOf(Color(0xFF43C88F), Color(0xFFABD9A4), Color(0xFFC9C8CA), Color(0xFFDA94CE), Color(0xFFE455B7))
        Rail.Chroma -> listOf(colors.outline, colors.onSurfaceVariant, accent, Color(0xFF499BEC), Color(0xFFAF75E8))
        Rail.Light -> null
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp).then(Modifier.graphicsLayer { alpha=if(focus?.active==null || focus.active==label) 1f else 0f })) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp)
            .pointerInput(defaultValue,hold) {
                var comparing=false
                try {
                    detectTapGestures(onDoubleTap={change.value(defaultValue)},
                        onLongPress={
                            if(hold!=null && label!="笔刷半径") {
                                comparing=true
                                hold(true)
                                change.value(defaultValue)
                            }
                        },
                        onPress={
                            try { tryAwaitRelease() } finally {
                                if(comparing) hold?.invoke(false)
                                comparing=false
                            }
                        })
                } finally { if(comparing) hold?.invoke(false) }
            },
            verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
                color=if(value==defaultValue) colors.onSurface else accent,
                fontWeight=if(value==defaultValue) FontWeight.Normal else FontWeight.Bold)
            Text(displayValue, modifier = Modifier.clip(RoundedCornerShape(8.dp))
                .background(if(value==defaultValue) colors.surfaceVariant else accent.copy(alpha=.13f))
                .clickable { editing = true }.padding(horizontal = 10.dp, vertical=3.dp), style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.SemiBold,
                color = if (value == defaultValue) colors.onSurfaceVariant else accent)
        }
        Slider(
            value = value, valueRange = range, onValueChange = { raw ->
                val base=anchor ?: value.also { anchor=it }
                change.value(if(focus?.fine==true) base+(raw-base)*.2f else raw)
            },
            onValueChangeFinished = { anchor=null;onValueChangeFinished?.invoke() },
            modifier = Modifier.fillMaxWidth().height(42.dp).pointerInput(label,focus) {
                awaitEachGesture {
                    awaitFirstDown(false,androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                    try {
                        do {
                            val e=awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Final)
                            if(anchor!=null) focus?.active=label
                        } while(e.changes.any { it.pressed })
                    } finally {
                        if(focus?.active==label) focus.active=null
                        anchor=null
                    }
                }
            }.semantics { contentDescription = label },
            thumb = {
                Canvas(Modifier.size(22.dp)) {
                    drawCircle(Color.Black.copy(.25f), 10.dp.toPx(), center + Offset(0f, 1.dp.toPx()))
                    drawCircle(Color.White, 9.dp.toPx())
                    drawCircle(if(value==defaultValue) colors.outline else accent, 6.5.dp.toPx())
                }
            },
            track = {
                Canvas(Modifier.fillMaxWidth().height(16.dp)) {
                    val left = Offset(0f, center.y)
                    val right = Offset(size.width, center.y)
                    val fraction = (value - range.start) / (range.endInclusive - range.start)
                    val pos = Offset(size.width * fraction.coerceIn(0f,1f), center.y)
                    val origin = Offset(size.width * ((defaultValue-range.start)/(range.endInclusive-range.start)).coerceIn(0f,1f), center.y)
                    if (spectrum != null) {
                        drawLine(Brush.horizontalGradient(spectrum), left, right, 4.dp.toPx(), StrokeCap.Round)
                    } else {
                        drawLine(colors.outline.copy(.46f), left, right, 2.dp.toPx(), StrokeCap.Round)
                        drawLine(accent, origin, pos, 3.dp.toPx(), StrokeCap.Round)
                    }
                    val tick = Offset(0f, 5.dp.toPx())
                    drawLine(colors.onSurfaceVariant, origin - tick, origin + tick, 1.dp.toPx(), StrokeCap.Round)
                }
            },
        )
    }
}
