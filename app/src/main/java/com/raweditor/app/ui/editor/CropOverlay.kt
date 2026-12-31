package com.raweditor.app.ui.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.*
import androidx.compose.ui.unit.dp
import kotlin.math.abs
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

    val latest = androidx.compose.runtime.rememberUpdatedState(crop)
    val change = androidx.compose.runtime.rememberUpdatedState(onCropChange)
    Canvas(modifier.pointerInput(aspect, crop.quarterTurns) {
        awaitEachGesture {
            val down = awaitFirstDown(false)
            val initial = latest.value
            val start = initial.rect ?: CropRect(0f,0f,1f,1f)
            val w = size.width.toFloat()
            val h = size.height.toFloat()
            val x = down.position.x/w
            val y = down.position.y/h
            val left = x < (start.left+start.right)/2
            val top = y < (start.top+start.bottom)/2
            val anchorX = if (left) start.right else start.left
            val anchorY = if (top) start.bottom else start.top
            val hit = 26.dp.toPx()
            var corner = abs(x-(if (left) start.left else start.right))*w < hit &&
                abs(y-(if (top) start.top else start.bottom))*h < hit
            var box = start
            do {
                val event = awaitPointerEvent()
                if (event.changes.size > 1) corner = false
                val pan = event.calculatePan()
                val zoom = event.calculateZoom()
                if (pan != Offset.Zero || zoom != 1f) {
                    if (corner) {
                        val sx = if (left) -1f else 1f
                        val sy = if (top) -1f else 1f
                        val mw = if (left) anchorX else 1-anchorX
                        val mh = if (top) anchorY else 1-anchorY
                        var bw = (box.width+sx*pan.x/w).coerceIn(minOf(.06f,mw),mw)
                        var bh = (box.height+sy*pan.y/h).coerceIn(minOf(.06f,mh),mh)
                        if (aspect.ratio != null) {
                            val k = if (abs(pan.x)>abs(pan.y)) bw/start.width else bh/start.height
                            val limit = minOf(mw/start.width,mh/start.height)
                            val factor = k.coerceIn(minOf(limit,.06f/maxOf(start.width,start.height)),limit)
                            bw = start.width*factor
                            bh = start.height*factor
                        }
                        val ex = (anchorX+sx*bw).coerceIn(0f,1f)
                        val ey = (anchorY+sy*bh).coerceIn(0f,1f)
                        box = CropRect(minOf(ex,anchorX),minOf(ey,anchorY),maxOf(ex,anchorX),maxOf(ey,anchorY))
                    } else {
                        val maxSide = maxOf(box.width,box.height)
                        val k = zoom.coerceIn(minOf(1f,.06f/maxSide),1f/maxSide)
                        val bw = minOf(1f,box.width*k)
                        val bh = minOf(1f,box.height*k)
                        val l = (box.left+(box.width-bw)/2+pan.x/w).coerceIn(0f,1-bw)
                        val t = (box.top+(box.height-bh)/2+pan.y/h).coerceIn(0f,1-bh)
                        box = CropRect(l,t,l+bw,t+bh)
                    }
                    change.value(initial.copy(rect=box))
                    event.changes.forEach { it.consume() }
                }
            } while (event.changes.any { it.pressed })
        }
    }) {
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
        val arm = minOf(16.dp.toPx(),(r-l)/3,(b-t)/3)
        for (x in listOf(l,r)) for (y in listOf(t,b)) {
            drawLine(Color.White,Offset(x,y),Offset(x+if(x==l) arm else -arm,y),4.dp.toPx())
            drawLine(Color.White,Offset(x,y),Offset(x,y+if(y==t) arm else -arm),4.dp.toPx())
        }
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
