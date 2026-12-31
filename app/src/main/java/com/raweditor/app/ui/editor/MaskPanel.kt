package com.raweditor.app.ui.editor

import android.graphics.Bitmap
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.*
import com.raweditor.app.model.*
import com.raweditor.app.processing.MaskField
import com.raweditor.app.ui.components.SliderRow
import kotlinx.coroutines.*
import java.util.Locale
import kotlin.math.*

class MaskTools {
    var index by mutableIntStateOf(0)
    var show by mutableStateOf(true)
    var erase by mutableStateOf(false)
    var radius by mutableFloatStateOf(.05f)
    fun active(p: EditParameters) = index.coerceIn(0,max(0,p.masks.lastIndex))
    fun select(i: Int) { index = i; show = true; erase = false }
}

private fun EditorViewModel.replaceMask(i: Int, change: (LocalMask) -> LocalMask) {
    setParam { p -> p.copy(masks = p.masks.mapIndexed { j, m -> if (j == i) change(m) else m }) }
}

@Composable
fun MaskPanel(p: EditParameters, tools: MaskTools, vm: EditorViewModel) {
    val i = tools.active(p)
    val m = p.masks.getOrNull(i)
    var rename by remember { mutableStateOf<String?>(null) }
    var adding by remember { mutableStateOf(false) }
    var choosing by remember { mutableStateOf(false) }
    fun add(kind: MaskKind) {
        if (p.masks.size >= LocalMask.LIMIT) return
        val mask = when (kind) {
            MaskKind.Linear -> LocalMask(kind,x=.5f,y=.1f,endX=.5f,endY=.8f,feather=1f)
            else -> LocalMask(kind)
        }
        vm.setParam { it.copy(masks = it.masks + mask) }
        tools.select(p.masks.size)
        adding = false
    }
    fun edit(change: (LocalMask) -> LocalMask) = vm.replaceMask(i,change)
    Column(Modifier.fillMaxSize()) {
        if (m == null) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(14.dp)) {
                Text("添加局部蒙版", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                MaskKind.entries.chunked(2).forEach { pair ->
                    Row(Modifier.fillMaxWidth(),horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEach { kind ->
                            FilledTonalButton(onClick = { add(kind) }, modifier = Modifier.weight(1f)) { Text(kind.label) }
                        }
                    }
                }
            }
        } else {
            rename?.let { input ->
                AlertDialog(onDismissRequest={rename=null},title={Text("蒙版名称")},text={
                    OutlinedTextField(input,{rename=it.take(20)},singleLine=true,label={Text("留空恢复默认名称")})
                },confirmButton={TextButton({edit { it.copy(name=input.trim()) };rename=null}){Text("保存")}},
                dismissButton={TextButton({rename=null}){Text("取消")}})
            }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Box {
                    FilledTonalButton(onClick = { choosing = true }) { Text("${i+1} · ${m.title.take(8)} ▾") }
                    DropdownMenu(choosing,{ choosing = false }) {
                        p.masks.forEachIndexed { j, layer ->
                            DropdownMenuItem(text = { Text("${j+1} · ${layer.title}") },
                                onClick = { tools.select(j); choosing = false })
                        }
                    }
                }
                Box {
                    TextButton(enabled = p.masks.size < LocalMask.LIMIT, onClick = { adding = true }) { Text("＋ 新建") }
                    DropdownMenu(adding,{ adding = false }) {
                        MaskKind.entries.forEach { k ->
                            DropdownMenuItem(text = { Text(k.label) }, onClick = { add(k) })
                        }
                    }
                }
                TextButton(onClick = { tools.show = !tools.show }) { Text(if (tools.show) "隐藏选区" else "显示选区") }
                TextButton(onClick={rename=m.name}) { Text("重命名") }
                TextButton(enabled=p.masks.size<LocalMask.LIMIT,onClick={
                    val copy=m.copy(name=m.title.take(16)+" 副本")
                    vm.setParam { it.copy(masks=it.masks.toMutableList().apply { add(i+1,copy) }) }
                    tools.select(i+1)
                }) { Text("复制") }
                TextButton(onClick = {
                    vm.setParam { it.copy(masks = it.masks.filterIndexed { j,_ -> j != i }.mapIndexed { j,m -> if(j==i) m.copy(combine=Combine.Independent) else m }) }
                    tools.select(max(0,i-1))
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            }
            key(i,m.kind) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if(i>0) {
                        Text("当前选区与第 $i 层组合，仅影响本层调整",Modifier.padding(horizontal=16.dp),
                            style=MaterialTheme.typography.bodySmall)
                        Box(Modifier.padding(horizontal=12.dp,vertical=6.dp)) {
                            com.raweditor.app.ui.components.ChoiceBar(Combine.entries,m.combine,{ it.label }) { mode ->
                                tools.show=true
                                edit { it.copy(combine=mode) }
                            }
                        }
                    }
                    Text(m.kind.hint,Modifier.padding(horizontal=18.dp),style=MaterialTheme.typography.bodySmall)
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal=12.dp),
                        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        FilterChip(m.invert, { edit { it.copy(invert = !it.invert) } }, label={ Text("反选") })
                        if (m.kind == MaskKind.Brush) {
                            FilterChip(!tools.erase,{tools.erase=false},label={Text("画笔")})
                            FilterChip(tools.erase,{tools.erase=true},label={Text("橡皮擦")})
                            TextButton(onClick = { edit { it.copy(strokes=emptyList()) } }) { Text("清空笔迹") }
                        }
                        if (m.kind == MaskKind.Color) {
                            Canvas(Modifier.size(20.dp)) { drawCircle(Color(m.color or 0xff000000.toInt())) }
                        }
                        TextButton(onClick = { edit { it.copy(exposure=0f,contrast=0f,saturation=0f) } }) { Text("重置调整") }
                    }
                    if (m.kind == MaskKind.Brush)
                        SliderRow("笔刷半径", tools.radius,.01f.. .2f, defaultValue=.05f) { tools.radius=it }
                    if (m.kind == MaskKind.Luma)
                        SliderRow("目标亮度",m.target,0f..1f,defaultValue=.5f) { v -> edit { it.copy(target=v) } }
                    if (m.kind == MaskKind.Luma || m.kind == MaskKind.Color)
                        SliderRow("容差",m.tolerance,.01f..1f,defaultValue=.22f) { v -> edit { it.copy(tolerance=v) } }
                    SliderRow("不透明度",m.opacity,0f..1f,defaultValue=1f) { v -> tools.show=false;edit { it.copy(opacity=v) } }
                    SliderRow("羽化",m.feather,0f..1f,defaultValue=if(m.kind==MaskKind.Linear) 1f else .55f) { v -> edit { it.copy(feather=v) } }
                    SliderRow("局部曝光",m.exposure,-3f..3f,String.format(Locale.US,"%+.2f EV",m.exposure),inputScale=1f) { v ->
                        tools.show=false; edit { it.copy(exposure=v) }
                    }
                    SliderRow("局部对比度",m.contrast,-1f..1f) { v -> tools.show=false; edit { it.copy(contrast=v) } }
                    SliderRow("局部饱和度",m.saturation,-1f..1f) { v -> tools.show=false; edit { it.copy(saturation=v) } }
                }
            }
        }
    }
}

@Composable
fun MaskOverlay(vm: EditorViewModel, tools: MaskTools, p: EditParameters, preview: Bitmap, modifier: Modifier, geometry:com.raweditor.app.processing.Geometry?) {
    val i = tools.active(p)
    val mask = p.masks.getOrNull(i) ?: return
    val draft = remember(i,mask.kind) { mutableStateListOf<StrokePoint>() }
    val tint by produceState<ImageBitmap?>(null,p.masks,i,tools.show,preview,p.crop.distortion) {
        value = null
        if (!tools.show) return@produceState
        value = withContext(Dispatchers.Default) {
            val scale = 420f/max(preview.width,preview.height)
            val w = max(1,(preview.width*scale).roundToInt())
            val h = max(1,(preview.height*scale).roundToInt())
            val layers=p.masks.take(i+1)
            val sampleNeeded=layers.any { it.kind==MaskKind.Color || it.kind==MaskKind.Luma }
            val field = com.raweditor.app.processing.CombinedField.fields(layers,w,h,512).last()
            val pixels = IntArray(w*h)
            for (y in 0 until h) {
                ensureActive()
                for (x in 0 until w) {
                    val u = (x+.5f)/w; val v = (y+.5f)/h
                    val c = if(sampleNeeded) vm.maskSample(u,v) ?: 0 else 0
                    val a = field.weight(u,v,(c shr 16)/255f,(c shr 8 and 255)/255f,(c and 255)/255f)
                    pixels[y*w+x] = ((a*122).roundToInt() shl 24) or 0xff315d
                }
            }
            com.raweditor.app.processing.correctLens(Bitmap.createBitmap(pixels,w,h,Bitmap.Config.ARGB_8888),p.crop.distortion).asImageBitmap()
        }
    }
    val radial=remember(p.crop.distortion,preview.width,preview.height) { com.raweditor.app.processing.Radial(p.crop.distortion,preview.width,preview.height) }
    Canvas(modifier.pointerInput(i,mask.kind,geometry,radial) {
        awaitEachGesture {
            val down = awaitFirstDown()
            down.consume()
            fun point(at: Offset) = StrokePoint((at.x/size.width).coerceIn(0f,1f),(at.y/size.height).coerceIn(0f,1f))
            val start = point(down.position)
            draft.clear(); draft.add(start)
            var cancelled = false
            try {
                do {
                    val event = awaitPointerEvent()
                    if (event.changes.size > 1) cancelled = true
                    val c = event.changes.first()
                    if (!cancelled) {
                        val q = point(c.position)
                        val last = draft.last()
                        if (abs(q.x-last.x)+abs(q.y-last.y) > .002f) draft.add(q)
                        c.consume()
                    }
                } while (event.changes.any { it.pressed })
                if (!cancelled) {
                    val points = draft.map { val q=geometry?.source(it.x,it.y) ?: it; radial.source(q.x.coerceIn(0f,1f),q.y.coerceIn(0f,1f)) }
                    val end = points.last()
                    tools.show = true
                    vm.replaceMask(i) { m ->
                        when (m.kind) {
                            MaskKind.Brush -> m.copy(strokes=m.strokes+BrushStroke(tools.radius,tools.erase,points))
                            MaskKind.Linear,MaskKind.Radial -> if (points.first()==end) m else
                                m.copy(x=points.first().x,y=points.first().y,endX=end.x,endY=end.y)
                            else -> {
                                val c = vm.maskSample(end.x,end.y) ?: m.color
                                val l = (.2126f*(c shr 16)+.7152f*(c shr 8 and 255)+.0722f*(c and 255))/255f
                                m.copy(x=end.x,y=end.y,color=c,target=l.coerceIn(0f,1f))
                            }
                        }
                    }
                }
            } finally { draft.clear() }
        }
    }) {
        if (tools.show) tint?.let { drawImage(it,dstSize=IntSize(size.width.roundToInt(),size.height.roundToInt())) }
        fun pos(p: StrokePoint) = Offset(p.x*size.width,p.y*size.height)
        if (draft.isNotEmpty()) {
            val a=pos(draft.first()); val b=pos(draft.last())
            when (mask.kind) {
                MaskKind.Brush -> {
                    val r = tools.radius*size.minDimension
                    val color = if (tools.erase) Color.White else Color(0x99ff315d)
                    val path = Path().apply { moveTo(a.x,a.y); draft.forEach { val q=pos(it); lineTo(q.x,q.y) } }
                    drawPath(path,color,style=Stroke(2*r,cap=StrokeCap.Round,join=StrokeJoin.Round))
                    drawCircle(Color.White,r,b,style=Stroke(2f))
                }
                MaskKind.Linear -> drawLine(Color.White,a,b,2.dp.toPx())
                MaskKind.Radial -> {
                    val rx=abs(b.x-a.x); val ry=abs(b.y-a.y)
                    drawOval(Color.White,a-Offset(rx,ry),androidx.compose.ui.geometry.Size(2*rx,2*ry),style=Stroke(2f))
                }
                else -> drawCircle(Color.White,9.dp.toPx(),b,style=Stroke(3f))
            }
        }
    }
}
