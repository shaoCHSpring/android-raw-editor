package com.raweditor.app.ui.library

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*

@Composable
internal fun LibraryArt(modifier: Modifier) {
    Canvas(modifier) {
        scale(size.width / 224f, pivot = Offset.Zero) {
            rotate(-11f, Offset(112f,78f)) {
                drawRoundRect(Color(0xff478b83), Offset(30f,22f), Size(151f,109f), CornerRadius(12f))
            }
            rotate(6f, Offset(112f,78f)) {
                drawRoundRect(Color(0xffdef6ec), Offset(42f,22f), Size(151f,109f), CornerRadius(12f))
                clipPath(Path().apply { addRoundRect(RoundRect(Rect(47f,27f,188f,126f),CornerRadius(8f))) }) {
                    drawRect(Brush.verticalGradient(listOf(Color(0xff60bcb8), Color(0xffffe9bc)),27f,108f))
                    drawCircle(Color(0xfffff0cb),15f,Offset(145f,59f))
                    drawPath(Path().apply {
                        moveTo(40f,96f); lineTo(90f,57f);lineTo(132f,90f);lineTo(164f,74f)
                        lineTo(200f,92f);lineTo(200f,130f);lineTo(40f,130f);close()
                    }, Color(0xff458982))
                    drawPath(Path().apply {
                        moveTo(40f,78f);lineTo(110f,104f);lineTo(195f,75f)
                        lineTo(195f,130f);lineTo(40f,130f);close()
                    }, Color(0xff164448))
                    for (x in listOf(57f,178f)) for(y in listOf(37f,116f)) {
                        val p=Offset(x,y)
                        drawLine(Color.White,p,p+Offset(if(x<100) 10f else -10f,0f),1.5f)
                        drawLine(Color.White,p,p+Offset(0f,if(y<70) 10f else -10f),1.5f)
                    }
                }
            }
        }
    }
}
