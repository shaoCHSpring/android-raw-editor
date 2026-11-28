package com.raweditor.app.ui.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import com.raweditor.app.model.CropAspect
import com.raweditor.app.model.CropRect
import com.raweditor.app.model.CropState

/**
 * 裁剪交互层：拖动移动裁剪框、双指缩放、三分线构图参考。
 * 显示在图片之上，裁剪框外的区域变暗。
 */
@Composable
fun CropOverlay(
    crop: CropState,
    aspect: CropAspect,
    onCropChange: (CropState) -> Unit,
    modifier: Modifier = Modifier,
) {
    val rect = crop.rect ?: CropRect(0f, 0f, 1f, 1f)

    Canvas(
        modifier.pointerInput(crop, aspect) {
            detectTransformGestures { _, pan, zoom, _ ->
                var left = rect.left + pan.x / size.width
                var top = rect.top + pan.y / size.height
                var w = rect.width
                var h = rect.height
                if (zoom != 1f) {
                    w = (w * zoom).coerceIn(0.08f, 1f)
                    h = (h * zoom).coerceIn(0.08f, 1f)
                    val r = aspect.ratio
                    if (r != null) {
                        if (w / h > r) w = h * r else h = w / r
                    }
                }
                left = left.coerceIn(0f, 1f - w)
                top = top.coerceIn(0f, 1f - h)
                onCropChange(crop.copy(rect = CropRect(left, top, left + w, top + h)))
            }
        }
    ) {
        val l = rect.left * size.width
        val t = rect.top * size.height
        val r = rect.right * size.width
        val b = rect.bottom * size.height
        val mask = Color(0xB3000000)
        // 四边暗化
        drawRect(mask, topLeft = Offset.Zero, size = Size(size.width, t))
        drawRect(mask, topLeft = Offset(0f, b), size = Size(size.width, size.height - b))
        drawRect(mask, topLeft = Offset(0f, t), size = Size(l, b - t))
        drawRect(mask, topLeft = Offset(r, t), size = Size(size.width - r, b - t))
        // 边框
        drawRect(Color.White, topLeft = Offset(l, t), size = Size(r - l, b - t), style = Stroke(2f))
        // 三分线
        val grid = Color(0x88FFFFFF)
        for (i in 1..2) {
            val x = l + (r - l) * i / 3f
            val y = t + (b - t) * i / 3f
            drawLine(grid, Offset(x, t), Offset(x, b), 1f)
            drawLine(grid, Offset(l, y), Offset(r, y), 1f)
        }
    }
}
