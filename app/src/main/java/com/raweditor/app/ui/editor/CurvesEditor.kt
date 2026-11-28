package com.raweditor.app.ui.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.raweditor.app.model.CurvePoint
import com.raweditor.app.processing.ToneProcessor

/**
 * 色调曲线编辑器：
 * 点按添加控制点、拖动调整、长按删除；端点只允许纵向移动。
 */
@Composable
fun CurvesEditor(
    points: List<CurvePoint>,
    onChange: (List<CurvePoint>) -> Unit,
    onReset: () -> Unit,
) {
    var draggingIndex by remember { mutableIntStateOf(-1) }

    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "点按添加 · 拖动调整 · 长按删除",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onReset) { Text("重置") }
        }
        Box(Modifier.fillMaxWidth().weight(1f).padding(bottom = 8.dp), contentAlignment = Alignment.Center) {
            val accentColor = MaterialTheme.colorScheme.primary
            Canvas(
                modifier = Modifier
                    .fillMaxHeight()
                    .aspectRatio(1f)
                    .padding(bottom = 4.dp)
                    .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp))
                    .pointerInput(points) {
                        val s = Size(size.width.toFloat(), size.height.toFloat())
                        detectTapGestures(
                            onTap = { offset ->
                                val p = toNorm(offset, s)
                                onChange((points + CurvePoint(p.x, p.y)).sortedBy { it.x })
                            },
                            onLongPress = { offset ->
                                val idx = nearestPoint(points, offset, s)
                                if (idx > 0 && idx < points.lastIndex) {
                                    onChange(points.toMutableList().also { it.removeAt(idx) })
                                }
                            },
                        )
                    }
                    .pointerInput(points) {
                        val s = Size(size.width.toFloat(), size.height.toFloat())
                        detectDragGestures(
                            onDragStart = { offset ->
                                val idx = nearestPoint(points, offset, s)
                                draggingIndex = if (idx in points.indices &&
                                    (offset - toScreen(points[idx], s)).getDistance() < 48f
                                ) idx else -1
                            },
                            onDrag = { change, _ ->
                                val i = draggingIndex
                                if (i in points.indices) {
                                    val p = toNorm(change.position, s)
                                    val updated = points.toMutableList()
                                    updated[i] = when {
                                        i == 0 -> CurvePoint(0f, p.y.coerceIn(0f, points[i + 1].y))
                                        i == points.lastIndex -> CurvePoint(1f, p.y.coerceIn(points[i - 1].y, 1f))
                                        else -> CurvePoint(
                                            p.x.coerceIn(points[i - 1].x + 0.02f, points[i + 1].x - 0.02f),
                                            p.y.coerceIn(points[i - 1].y, points[i + 1].y),
                                        )
                                    }
                                    onChange(updated)
                                }
                            },
                            onDragEnd = { draggingIndex = -1 },
                        )
                    }
            ) {
                // 网格
                val grid = Color(0xFF3A404C)
                for (i in 1..3) {
                    val x = size.width * i / 4f
                    val y = size.height * i / 4f
                    drawLine(grid, Offset(x, 0f), Offset(x, size.height), 1f)
                    drawLine(grid, Offset(0f, y), Offset(size.width, y), 1f)
                }
                // 对角线（默认曲线）
                drawLine(Color(0xFF6A7280), Offset(0f, size.height), Offset(size.width, 0f), 1.5f)
                // 曲线
                val samples = ToneProcessor.sampleCurve(points, 128)
                val path = Path()
                samples.forEachIndexed { i, v ->
                    val x = i / 127f * size.width
                    val y = (1f - v) * size.height
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(path, accentColor, style = Stroke(width = 3f))
                // 控制点
                points.forEachIndexed { i, pt ->
                    drawCircle(
                        color = if (i == draggingIndex) Color.White else accentColor,
                        radius = if (i == draggingIndex) 10f else 8f,
                        center = toScreen(pt, size),
                    )
                }
            }
        }
    }
}

private fun toNorm(offset: Offset, size: Size): Offset = Offset(
    (offset.x / size.width).coerceIn(0f, 1f),
    1f - (offset.y / size.height).coerceIn(0f, 1f),
)

private fun toScreen(p: CurvePoint, size: Size): Offset =
    Offset(p.x * size.width, (1f - p.y) * size.height)

private fun nearestPoint(points: List<CurvePoint>, offset: Offset, size: Size): Int =
    points.indices.minByOrNull { (offset - toScreen(points[it], size)).getDistance() } ?: -1
