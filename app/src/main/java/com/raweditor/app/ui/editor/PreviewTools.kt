package com.raweditor.app.ui.editor

import android.graphics.Bitmap
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/** 用两次颜色矩阵绘制亮度阈值，避免为每个预览帧额外分配位图。 */
@Composable
fun ClippingOverlay(preview: Bitmap, layer: Modifier) {
    val filters = remember {
        listOf(true,false).map { high ->
            val k = if (high) 1f else -1f
            val ink = if (high) floatArrayOf(255f,48f,67f) else floatArrayOf(28f,114f,255f)
            ColorFilter.colorMatrix(ColorMatrix(floatArrayOf(
                0f,0f,0f,0f,ink[0],
                0f,0f,0f,0f,ink[1],
                0f,0f,0f,0f,ink[2],
                54f*k,183f*k,19f*k,0f,if (high) -253f*256 else 2f*256
            )))
        }
    }
    filters.forEach { filter ->
        Image(preview.asImageBitmap(),null,layer,contentScale=ContentScale.FillBounds,colorFilter=filter,alpha=.8f)
    }
}

@Composable
fun BeforeAfter(original: Bitmap, layer: Modifier) {
    var fraction by remember { mutableFloatStateOf(.5f) }
    Box(Modifier.fillMaxSize().drawWithContent {
        clipRect(right=size.width*fraction) { this@drawWithContent.drawContent() }
    }) {
        Image(original.asImageBitmap(),null,layer,contentScale=ContentScale.FillBounds)
    }
    Canvas(Modifier.fillMaxSize().semantics {
        contentDescription = "左侧原图，右侧调整后，拖动分界线对比"
        progressBarRangeInfo = ProgressBarRangeInfo(fraction,0f..1f)
        setProgress { fraction = it.coerceIn(.04f,.96f); true }
    }.pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(false)
            if (abs(down.position.x-size.width*fraction) < 32.dp.toPx()) {
                down.consume()
                do {
                    val event = awaitPointerEvent()
                    val finger = event.changes.firstOrNull { it.id==down.id } ?: break
                    fraction = (finger.position.x/size.width).coerceIn(.04f,.96f)
                    finger.consume()
                } while (finger.pressed)
            }
        }
    }) {
        val x = size.width*fraction
        val mid = Offset(x,center.y)
        drawLine(Color.Black.copy(.32f),Offset(x,0f),Offset(x,size.height),3.dp.toPx())
        drawLine(Color.White,Offset(x,0f),Offset(x,size.height),1.4.dp.toPx())
        drawCircle(Color.White,17.dp.toPx(),mid)
        val u = 1.dp.toPx()
        for (d in listOf(-1f,1f)) for (s in listOf(-1f,1f)) {
            drawLine(Color(0xff183935),mid+Offset(d*9*u,0f),mid+Offset(d*4*u,s*5*u),2*u,StrokeCap.Round)
        }
    }
    Row(Modifier.fillMaxWidth().padding(8.dp),horizontalArrangement=Arrangement.SpaceBetween) {
        listOf("原图","调整后").forEach {
            Text(it,Modifier.background(Color.Black.copy(.64f),RoundedCornerShape(8.dp))
                .padding(horizontal=9.dp,vertical=4.dp),color=Color.White,style=MaterialTheme.typography.labelMedium)
        }
    }
}
