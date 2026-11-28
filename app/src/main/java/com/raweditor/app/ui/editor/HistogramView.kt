package com.raweditor.app.ui.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import com.raweditor.app.processing.Histogram

/** RGB 三通道直方图 */
@Composable
fun HistogramView(histogram: Histogram.Result?, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.background(Color(0x99000000))) {
        val h = histogram ?: return@Canvas
        val max = h.maxCount
        val w = size.width
        val hh = size.height
        for (ch in 0..2) {
            val arr = when (ch) {
                0 -> h.r
                1 -> h.g
                else -> h.b
            }
            val color = when (ch) {
                0 -> Color(0xFFFF6B6B)
                1 -> Color(0xFF6BFF8A)
                else -> Color(0xFF6B9BFF)
            }
            val path = Path()
            for (i in 0 until 256) {
                val x = i / 255f * w
                val y = hh - (arr[i].toFloat() / max) * hh
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(path, color = color.copy(alpha = 0.55f), style = Stroke(width = 1.5f))
        }
    }
}
