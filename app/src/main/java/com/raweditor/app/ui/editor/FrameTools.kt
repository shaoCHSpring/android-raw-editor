package com.raweditor.app.ui.editor

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.raweditor.app.data.*
import com.raweditor.app.ui.components.ChoiceBar
import org.json.JSONObject

@Composable
internal fun FrameTools(options:ExportOptions,count:Int,apply:(ExportOptions)->Unit){
    val ctx=LocalContext.current
    val store=remember{ctx.getSharedPreferences("print_profiles",0)}
    var names by remember{mutableStateOf(store.all.keys.sorted())}
    var title by remember{mutableStateOf("")}
    var open by remember{mutableStateOf(false)}
    var profile by remember{mutableStateOf(false)}
    val d=options.design
    fun update(next:Design)=apply(options.copy(design=next))
    Text("输出画布",Modifier.padding(vertical=8.dp))
    ChoiceBar(listOf(0,1,2),d.social,{listOf("原比例","朋友圈","小红书")[it]}){update(d.copy(social=it))}
    if(d.social!=0)Text(if(d.social==1)"1080 × 1080 · 等比留边" else "1080 × 1440 · 等比留边",style=MaterialTheme.typography.bodySmall)
    if(count in 2..12){
        Text("多图排版",Modifier.padding(vertical=8.dp))
        ChoiceBar((0..minOf(3,count)).toList(),d.columns,{listOf("逐张","长图","双列","三列")[it]}){
            apply(options.copy(design=d.copy(columns=it),comparison=false))
        }
        if(d.columns>0)Text("按照片库顺序合成一张，采用方形居中裁切。组图不写入单张拍摄信息。",style=MaterialTheme.typography.bodySmall)
    }
    if(options.frame!=FrameStyle.None){
        TextButton({open=!open}){Text(if(open)"收起边框设计" else "自定义边框与署名 ▾")}
        if(open){
            Text("宽度  ${(d.border*100).toInt()}%")
            Slider(d.border,{update(d.copy(border=it))},valueRange=.01f.. .15f)
            Text("圆角  ${(d.radius*100).toInt()}%")
            Slider(d.radius,{update(d.copy(radius=it))},valueRange=0f.. .18f)
            Text("阴影  ${(d.depth*100).toInt()}%")
            Slider(d.depth,{update(d.copy(depth=it))})
            OutlinedTextField(d.background,{s->update(d.copy(background=s.filter{it.digitToIntOrNull(16)!=null}.take(6)))},
                label={Text("背景色 · 六位 HEX，留空自动")},singleLine=true,isError=d.background.length !in listOf(0,6))
            Row(Modifier.horizontalScroll(rememberScrollState())){
                listOf("","FFFFFF","111315","F7EEDF","183D39").forEach{hex->
                    TextButton({update(d.copy(background=hex))}){Text(hex.ifBlank{"自动"})}
                }
            }
            Text("字体")
            ChoiceBar(listOf(0,1,2),d.font,{listOf("默认","衬线","等宽")[it]}){update(d.copy(font=it))}
            Text("拍摄参数排列")
            ChoiceBar(listOf(0,1,2),d.alignment,{listOf("左右","参数上","机身上")[it]}){update(d.copy(alignment=it))}
            OutlinedTextField(d.author,{update(d.copy(author=it.take(40)))},label={Text("摄影师署名")},singleLine=true)
        }
    }
    TextButton({profile=!profile}){Text("边框与导出模板 · ${names.size}")}
    if(profile){
        Text("保存画布、边框、署名、文字水印、尺寸、格式与质量。图片签名和分享开关不保存。",style=MaterialTheme.typography.bodySmall)
        OutlinedTextField(title,{title=it.take(24)},label={Text("模板名称")},singleLine=true)
        Button({
            val j=JSONObject().put("style",options.frame.name).put("format",options.format.name).put("q",options.quality)
                .put("edge",options.longEdge).put("mark",options.watermark).put("width",d.border).put("round",d.radius)
                .put("depth",d.depth).put("bg",d.background).put("font",d.font).put("align",d.alignment)
                .put("author",d.author).put("social",d.social).put("kb",d.target).put("exif",options.exif)
            store.edit().putString(title.trim(),j.toString()).apply()
            names=store.all.keys.sorted();title=""
        },enabled=title.isNotBlank()&&title.trim() !in names){Text("保存为新模板")}
        names.forEach{key->
            Row{
                TextButton({
                    val j=JSONObject(store.getString(key,"{}")!!)
                    val style=Design(j.getDouble("width").toFloat(),j.getDouble("round").toFloat(),j.getDouble("depth").toFloat(),
                        j.getString("bg"),j.getInt("font"),j.getInt("align"),j.getString("author"),j.getInt("social"),j.getInt("kb"))
                    apply(options.copy(frame=FrameStyle.valueOf(j.getString("style")),format=ExportFormat.valueOf(j.getString("format")),
                        quality=j.getInt("q"),longEdge=j.getInt("edge"),watermark=j.getString("mark"),exif=j.getBoolean("exif"),design=style))
                },Modifier.weight(1f)){Text(key)}
                TextButton({store.edit().remove(key).apply();names=names-key}){Text("删除")}
            }
        }
    }
}
