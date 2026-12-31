package com.raweditor.app.ui.editor

import com.raweditor.app.ui.components.ChoiceBar
import android.graphics.Bitmap
import com.raweditor.app.data.*
import com.raweditor.app.model.CropState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Surface
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Checkbox
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.input.KeyboardType
import com.raweditor.app.data.ExportOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.raweditor.app.data.ExportFormat
import kotlin.math.roundToInt

@Composable
fun ExportDialog(
    exporting: Boolean,
    initialFormat: ExportFormat = ExportFormat.Jpeg,
    initialQuality: Int = 95,
    count: Int = 1,
    image:Bitmap?=null,original:Bitmap?=null,info:RawFileInfo?=null,crop:CropState=CropState(),first:LibraryPhoto?=null,selection:List<LibraryPhoto> = emptyList(),recipe:String="",
    onExport: (ExportOptions) -> Unit,
    onDismiss: () -> Unit,
) {
    var format by remember { mutableStateOf(initialFormat) }
    var quality by remember { mutableFloatStateOf(initialQuality.toFloat()) }

    var name by remember { mutableStateOf("") }
    var size by remember { mutableStateOf("") }
    var mark by remember { mutableStateOf("") }
    var frame by remember { mutableStateOf(com.raweditor.app.data.FrameStyle.None) }
    var share by remember { mutableStateOf(false) }
    val context=androidx.compose.ui.platform.LocalContext.current
    var queued by remember { mutableStateOf<ExportOptions?>(null) }
    val permission=androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { queued?.let(onExport);queued=null }
    var exif by remember { mutableStateOf(true) }
    var stamp by remember { mutableStateOf<Bitmap?>(null) }
    var split by remember { mutableStateOf(false) }
    var design by remember{mutableStateOf(Design())}
    var kb by remember{mutableStateOf("")}
    val options=ExportOptions(format,quality.roundToInt(),size.toIntOrNull() ?: 0,name,mark,exif,
        frame=frame,share=share,stamp=stamp,comparison=split,recipe=recipe,design=design.copy(target=if(format==ExportFormat.Jpeg)kb.toIntOrNull()?:0 else 0))
    val validSize = size.isBlank() || (size.toIntOrNull() ?: 0) in 64..65535
    val valid = validSize && (format!=ExportFormat.Jpeg || kb.isBlank() || (kb.toIntOrNull()?:0) in 16..999999)
    var section by remember { mutableStateOf(0) }
    Dialog(onDismissRequest = { if (!exporting) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.surface) {
            Column(Modifier.safeDrawingPadding().imePadding().padding(horizontal=16.dp)) {
                Row(Modifier.fillMaxWidth().padding(vertical=6.dp),verticalAlignment=Alignment.CenterVertically,
                    horizontalArrangement=Arrangement.SpaceBetween) {
                    TextButton(onClick = onDismiss, enabled = !exporting) { Text("取消") }
                    Text(if(count>1) "导出 $count 张照片" else "导出成片",style=MaterialTheme.typography.titleMedium)
                    Button(onClick = {
                        val prefs=context.getSharedPreferences("export_ui",0)
                        if(android.os.Build.VERSION.SDK_INT>=33 && !prefs.getBoolean("asked",false) &&
                            context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED) {
                            prefs.edit().putBoolean("asked",true).apply()
                            queued=options
                            permission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                        } else onExport(options)
                    }, enabled = !exporting && valid) {
                        if (exporting) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                            Text("正在导出", Modifier.padding(start = 8.dp))
                        } else {
                            Text("导出")
                        }
                    }
                }
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                    val pinPreview = maxHeight >= 440.dp
                    Column {
                        if(pinPreview) PrintPreview(image,original,info,crop,first,options,selection)
                        ChoiceBar(listOf(0,1,2),section,{ listOf("输出","边框","水印")[it] },enabled=!exporting){section=it}
                        androidx.compose.runtime.key(section) {
                            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical=12.dp)) {
                                if(!pinPreview) PrintPreview(image,original,info,crop,first,options,selection)
                                when(section) {
                                    0 -> {
                                        ChoiceBar(ExportFormat.entries, format, { it.name.uppercase() }, enabled = !exporting) { format = it }
                                        Text(format.label, Modifier.padding(vertical = 12.dp),
                                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        if (format == ExportFormat.Jpeg) {
                                            Text("质量：${quality.roundToInt()}%", style = MaterialTheme.typography.labelMedium)
                                            Slider(
                                                value = quality,
                                                onValueChange = { quality = it },
                                                valueRange = 60f..100f,
                                                enabled = !exporting,
                                            )
                                        }
                                        if(format==ExportFormat.Jpeg) {
                                            OutlinedTextField(kb,{kb=it.filter(Char::isDigit).take(6)},label={Text("文件上限 KB · 留空不限")},
                                                modifier=Modifier.fillMaxWidth(),isError=kb.isNotEmpty() && (kb.toIntOrNull()?:0)<16,keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number),singleLine=true)
                                            if(kb.isNotEmpty()) Text("最小 16 KB，优先降质量，必要时缩小尺寸。",style=MaterialTheme.typography.bodySmall)
                                        }
                                        OutlinedTextField(size, { size = it.filter(Char::isDigit).take(5) },
                                            label = { Text("长边像素 · 留空为原尺寸") }, singleLine = true,
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                            isError = !validSize, enabled = !exporting, modifier = Modifier.fillMaxWidth())
                                        Text(if (validSize) "保留比例，不放大原图" else "请输入 64 至 65535",
                                            color = if (validSize) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                                            style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 6.dp))
                                        OutlinedTextField(name, { name = it.take(56) }, enabled = !exporting,
                                            label = { Text(if (count > 1) "文件名前缀 · 自动编号" else "文件名 · 不含扩展名") },
                                            placeholder = { Text("原文件名_edited") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Checkbox(exif, { exif = it }, enabled = !exporting)
                                            Text("保留 EXIF 拍摄信息")
                                        }
                                        Row(verticalAlignment=Alignment.CenterVertically) {
                                            Checkbox(share,{share=it},enabled=!exporting)
                                            Text("导出后分享")
                                        }
                                        Text("导出时可切换到其他应用。允许通知后可查看进度。EXIF 不包含定位和序列号。",
                                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    1 -> {
                                        Text("摄影参数边框",Modifier.padding(vertical=8.dp),style=MaterialTheme.typography.labelLarge)
                                        FrameStyle.entries.chunked(3).forEach { styles ->
                                            ChoiceBar(styles,frame,{ it.label },enabled=!exporting) { frame=it }
                                        }
                                        FrameTools(options,count){o->
                                            design=o.design;frame=o.frame;split=o.comparison
                                            format=o.format;quality=o.quality.toFloat();mark=o.watermark;exif=o.exif
                                            size=o.longEdge.takeIf{it>0}?.toString().orEmpty()
                                            kb=o.design.target.takeIf{it>0}?.toString().orEmpty()
                                        }
                                        if(design.columns==0) Row(verticalAlignment=Alignment.CenterVertically) {
                                            Checkbox(split,{ split=it },enabled=!exporting)
                                            Text("生成左右对比图")
                                        }
                                        if (frame != com.raweditor.app.data.FrameStyle.None) Text(
                                            "长边包含边框。可读取的机身、镜头和拍摄参数将直接显示在画面中，与 EXIF 开关独立。",
                                            style=MaterialTheme.typography.bodySmall,modifier=Modifier.padding(vertical=6.dp))
                                    }
                                    else -> {
                                        OutlinedTextField(mark, { mark = it.take(64) }, enabled = !exporting,
                                            label = { Text("右下角文字水印 · 可选") }, singleLine = true,
                                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                                        StampControls(stamp,!exporting){ stamp=it }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
