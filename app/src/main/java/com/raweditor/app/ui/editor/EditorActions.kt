package com.raweditor.app.ui.editor

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.raweditor.app.model.*
import com.raweditor.app.ui.components.SliderRow
import java.util.Locale

@Composable
fun GeometryControls(c:CropState,vm:EditorViewModel) {
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly) {
        TextButton({vm.auto("水平")}) { Text("自动水平") }
        TextButton({vm.setParam { it.copy(crop=it.crop.copy(angle=0f,horizontal=0f,vertical=0f,distortion=0f)) }}) { Text("重置校正") }
    }
    SliderRow("旋转拉直",c.angle,-45f..45f,String.format(Locale.US,"%+.2f°",c.angle),inputScale=1f) { n ->
        vm.setParam { it.copy(crop=it.crop.copy(angle=n)) }
    }
    SliderRow("镜头畸变",c.distortion,-1f..1f) { n -> vm.setParam { it.copy(crop=it.crop.copy(distortion=n)) } }
    SliderRow("水平透视",c.horizontal,-1f..1f) { n -> vm.setParam { it.copy(crop=it.crop.copy(horizontal=n)) } }
    SliderRow("垂直透视",c.vertical,-1f..1f) { n -> vm.setParam { it.copy(crop=it.crop.copy(vertical=n)) } }
}

private fun description(a:EditParameters,b:EditParameters):String {
    if(b==EditParameters()) return "重置调整"
    val changes=buildList {
        if(a.exposure!=b.exposure) add("曝光")
        if(a.contrast!=b.contrast) add("对比度")
        if(a.shadows!=b.shadows || a.highlights!=b.highlights || a.whites!=b.whites || a.blacks!=b.blacks) add("明暗")
        if(a.temperature!=b.temperature || a.tint!=b.tint) add("白平衡")
        if(a.saturation!=b.saturation || a.vibrance!=b.vibrance) add("饱和度")
        if(a.hsl!=b.hsl) add("HSL")
        if(a.curvePoints!=b.curvePoints) add("曲线")
        if(a.crop!=b.crop) add("裁剪与校正")
        if(a.masks!=b.masks) add("蒙版")
        if(a.finish.wheels!=b.finish.wheels) add("色轮")
        if(a.finish!=b.finish && a.finish.wheels==b.finish.wheels) add("细节与胶片")
        if(a.clarity!=b.clarity || a.dehaze!=b.dehaze) add("清晰度与去朦胧")
    }
    return changes.joinToString(" · ").ifEmpty { "调整" }
}

@Composable
fun HistoryList(vm:EditorViewModel,close:()->Unit) {
    val steps=remember { vm.steps() }
    val selected=vm.position()
    AlertDialog(onDismissRequest=close,title={Text("编辑历史")},text={
        LazyColumn(Modifier.heightIn(max=410.dp)) {
            items(steps.indices.reversed().toList()) { i ->
                TextButton(onClick={vm.jumpTo(i);close()},modifier=Modifier.fillMaxWidth()) {
                    Text(if(i==0) "最早保留状态" else "$i  "+description(steps[i-1],steps[i]),Modifier.weight(1f))
                    if(i==selected) Text("当前")
                }
            }
        }
    },confirmButton={TextButton(close){Text("完成")}})
}

@Composable
fun ToolOrder(order:List<EditorTab>,save:(List<EditorTab>)->Unit,close:()->Unit) {
    var next by remember { mutableStateOf(order) }
    AlertDialog(onDismissRequest=close,title={Text("工具顺序")},text={
        LazyColumn {
            itemsIndexed(next,key={_,t->t.name}) { i,t ->
                fun move(j:Int) { next=next.toMutableList().apply { add(j,removeAt(i)) } }
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Text(t.label,Modifier.weight(1f))
                    TextButton({move(i-1)},enabled=i>0){Text("上移")}
                    TextButton({move(i+1)},enabled=i<next.lastIndex){Text("下移")}
                }
            }
        }
    },confirmButton={TextButton({save(next);close()}){Text("保存")}},
    dismissButton={TextButton({next=EditorTab.entries.toList()}){Text("恢复默认")}})
}
