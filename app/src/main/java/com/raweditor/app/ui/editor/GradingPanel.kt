package com.raweditor.app.ui.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.raweditor.app.model.*
import com.raweditor.app.ui.components.*
import kotlin.math.*

@Composable
fun GradingPanel(p: EditParameters, change: ((EditParameters) -> EditParameters) -> Unit) {
    var zone by remember { mutableIntStateOf(1) }
    val names = listOf("阴影","中间调","高光")
    val wheel = p.finish.wheels[zone]
    fun update(fn: (Wheel) -> Wheel) {
        change { old ->
            val list = old.finish.wheels.mapIndexed { i, w -> if (i == zone) fn(w) else w }
            old.copy(finish = old.finish.copy(wheels = list))
        }
    }
    Row(Modifier.padding(horizontal=18.dp).fillMaxWidth(), verticalAlignment=Alignment.CenterVertically) {
        Text("三向色轮", Modifier.weight(1f),style=MaterialTheme.typography.titleMedium)
        TextButton(onClick={ update { Wheel() } }, enabled=wheel!=Wheel()) { Text("重置"+names[zone]) }
    }
    Box(Modifier.padding(horizontal=16.dp)) { ChoiceBar(names,names[zone],{ it }) { zone=names.indexOf(it) } }
    Box(Modifier.fillMaxWidth().padding(12.dp),contentAlignment=Alignment.Center) {
        Canvas(Modifier.size(156.dp).pointerInput(zone) {
            awaitEachGesture {
                val first = awaitFirstDown()
                val radius = min(size.width,size.height)/2f
                fun select(at: Offset) {
                    val d = at-Offset(radius,radius)
                    val h = (atan2(d.y,d.x)/(2*PI).toFloat()+1f)%1f
                    update { it.copy(hue=h,amount=(d.getDistance()/radius).coerceIn(0f,1f)) }
                }
                first.consume()
                select(first.position)
                while (true) {
                    val c = awaitPointerEvent().changes.first()
                    if (!c.pressed) break
                    c.consume()
                    select(c.position)
                }
            }
        }) {
            val radius = size.minDimension/2f
            drawCircle(Brush.sweepGradient((0..12).map { Color.hsv((it*30f)%360f,.84f,.96f) }))
            drawCircle(Brush.radialGradient(listOf(Color(0xffaaaaaa),Color.Transparent),radius=radius))
            val a = wheel.hue*2*PI
            val cursor = center + Offset(cos(a).toFloat(),sin(a).toFloat())*(wheel.amount*radius)
            drawCircle(Color.Black,8.dp.toPx(),cursor,style=Stroke(4.dp.toPx()))
            drawCircle(Color.White,8.dp.toPx(),cursor,style=Stroke(2.dp.toPx()))
        }
    }
    key(zone) {
        SliderRow("色相",wheel.hue,0f..1f,"${(wheel.hue*360).roundToInt()}°",inputScale=360f,
            gradient=(0..6).map { Color.hsv(it*60f,.8f,.95f) }) { v -> update { it.copy(hue=v) } }
        SliderRow("强度",wheel.amount,0f..1f) { v -> update { it.copy(amount=v) } }
        SliderRow("明度",wheel.light,-1f..1f) { v -> update { it.copy(light=v) } }
    }
}
