package com.raweditor.app.ui.editor

import android.content.SharedPreferences
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.raweditor.app.model.EditParameters
import com.raweditor.app.ui.components.SliderRow

@Composable
fun Optics(p:EditParameters,range:IntRange,change:((EditParameters)->EditParameters)->Unit){
    val names=listOf("红原色色相","红原色饱和度","绿原色色相","绿原色饱和度","蓝原色色相","蓝原色饱和度","去紫边","去绿边","抑制彩色摩尔纹","镜头暗角校正")
    Text(if(range.first==0)"相机校准 · RGB 原色" else "镜头与画质",Modifier.padding(16.dp))
    for(i in range) SliderRow(names[i],p.finish.optics[i],if(i<6)-1f..1f else 0f..1f){n->
        change{it.copy(finish=it.finish.copy(optics=it.finish.optics.toMutableList().apply{set(i,n)}))}
    }
}

private val keys=listOf("曝光","对比度","阴影","高光","色温","色调","自然饱和度","饱和度","清晰度","去朦胧")
@Composable
fun Favorites(prefs:SharedPreferences,config:Boolean,close:()->Unit,vm:EditorViewModel,p:EditParameters,visible:Boolean){
    var chosen by remember{mutableStateOf(prefs.getString("quick","").orEmpty().split(",").filter{it in keys})}
    var active by remember{mutableStateOf("")}
    if(config) AlertDialog(onDismissRequest=close,title={Text("常用参数 · 按选择顺序排列")},text={
        Column(Modifier.verticalScroll(rememberScrollState())){
            keys.forEach{name->
                FilterChip(name in chosen,{
                    chosen=if(name in chosen)chosen-name else chosen+name
                    prefs.edit().putString("quick",chosen.joinToString(",")).apply()
                    active=""
                },{Text(if(name in chosen)"${chosen.indexOf(name)+1}  $name" else name)})
            }
        }
    },confirmButton={TextButton(close){Text("完成")}})
    if(!visible || chosen.isEmpty())return
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal=8.dp),horizontalArrangement=Arrangement.spacedBy(6.dp)){
        chosen.forEach{v->FilterChip(active==v,{active=if(active==v)"" else v},{Text(v)})}
    }
    val i=keys.indexOf(active)
    if(i>=0){
        val value=listOf(p.exposure,p.contrast,p.shadows,p.highlights,p.temperature,p.tint,p.vibrance,p.saturation,p.clarity,p.dehaze)[i]
        SliderRow(active,value,if(i==0)-4f..4f else -1f..1f){v->vm.setParam{a->
            when(i){
                0->a.copy(exposure=v);1->a.copy(contrast=v);2->a.copy(shadows=v);3->a.copy(highlights=v)
                4->a.copy(temperature=v);5->a.copy(tint=v);6->a.copy(vibrance=v);7->a.copy(saturation=v)
                8->a.copy(clarity=v);else->a.copy(dehaze=v)
            }
        }}
    }
}
