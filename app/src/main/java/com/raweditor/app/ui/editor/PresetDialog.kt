package com.raweditor.app.ui.editor

import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import kotlinx.coroutines.*
import org.json.JSONObject
import java.io.File
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.raweditor.app.data.EditCodec
import com.raweditor.app.model.CropState
import com.raweditor.app.model.EditParameters

@Composable
fun PresetDialog(current: EditParameters, close: () -> Unit, applyPreset: (EditParameters) -> Unit) {
    val context = LocalContext.current
    val store = remember { context.getSharedPreferences("color_presets", Context.MODE_PRIVATE) }
    var names by remember { mutableStateOf(store.all.keys.sorted()) }
    var input by remember { mutableStateOf("") }
    var deleting by remember { mutableStateOf<String?>(null) }
    val name = input.trim()
    val scope=rememberCoroutineScope()
    var pending by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    fun task(block:suspend ()->Unit) {
        scope.launch {
            try { block() } catch(e:Exception) {
                if(e is CancellationException) throw e
                android.widget.Toast.makeText(context,"操作失败，请检查文件和权限",0).show()
            }
        }
    }
    fun json(key:String):String {
        val p=EditCodec.decode(store.getString(key,null)).copy(crop=CropState(),masks=emptyList())
        return JSONObject().put("type","CanonRawEditor/1").put("name",key)
            .put("edit",EditCodec.encode(p)).toString()
    }
    val save=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if(uri!=null) task {
            val data=pending
            withContext(Dispatchers.IO) {
                require(data.isNotEmpty())
                requireNotNull(context.contentResolver.openOutputStream(uri,"wt")).use { it.write(data.toByteArray()) }
            }
            pending=""
        }
    }
    val load=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if(uri!=null) task {
            val (title,edit)=withContext(Dispatchers.IO) {
                val bytes=ByteArray(65537)
                var n=0
                requireNotNull(context.contentResolver.openInputStream(uri)).use { stream ->
                    while(n<bytes.size) {
                        val read=stream.read(bytes,n,bytes.size-n)
                        if(read<0) break
                        require(read>0)
                        n+=read
                    }
                }
                require(n<bytes.size)
                val obj=JSONObject(String(bytes,0,n,Charsets.UTF_8))
                require(obj.getString("type")=="CanonRawEditor/1")
                val key=obj.getString("name").filterNot(Char::isISOControl).trim().take(24)
                val code=obj.getString("edit")
                require(key.isNotEmpty() && EditCodec.encode(EditCodec.decode(code).copy(crop=CropState(),masks=emptyList()))==code)
                key to code
            }
            var dest=title
            var i=2
            while(store.contains(dest)) dest=title.take(18)+" "+i++
            store.edit().putString(dest,edit).apply()
            names=store.all.keys.sorted()
            android.widget.Toast.makeText(context,"已导入 $dest",0).show()
        }
    }
    AlertDialog(
        onDismissRequest = close,
        title = { Text("调色预设") },
        text = {
            Column {
                Text("保存光效、色彩和曲线，套用时保留当前构图和蒙版。", style = MaterialTheme.typography.bodySmall)
                TextButton({load.launch(arrayOf("*/*"))}){Text("导入预设文件")}
                OutlinedTextField(input, { if (it.length <= 24) input = it },
                    label = { Text("新预设名称") }, singleLine = true,
                    isError = name in names, modifier = Modifier.fillMaxWidth())
                if (name in names) Text("名称已存在", color = MaterialTheme.colorScheme.error)
                LazyColumn(Modifier.heightIn(max = 256.dp)) {
                    items(names, key = { it }) { key ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(key, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                            if (deleting == key) {
                                TextButton(onClick = { deleting = null }) { Text("取消") }
                                TextButton(onClick = {
                                    store.edit().remove(key).apply()
                                    names = names - key
                                    deleting = null
                                }) { Text("确认删除", color = MaterialTheme.colorScheme.error) }
                            } else {
                                TextButton(onClick = {
                                    applyPreset(EditCodec.decode(store.getString(key, null)))
                                    close()
                                }) { Text("套用") }
                                Box {
                                    var open by remember { mutableStateOf(false) }
                                    TextButton({open=true}){Text("更多")}
                                    DropdownMenu(open,{open=false}) {
                                        DropdownMenuItem({Text("导出文件")},{
                                            open=false
                                            pending=json(key)
                                            save.launch(key.replace('/','_')+".json")
                                        })
                                        DropdownMenuItem({Text("分享预设")},{
                                            open=false
                                            task {
                                                val file=withContext(Dispatchers.IO) {
                                                    val dir=File(context.cacheDir,"presets").apply { mkdirs() }
                                                    File.createTempFile("RAW-", ".json",dir).apply { writeText(json(key)) }
                                                }
                                                val uri=androidx.core.content.FileProvider.getUriForFile(context,context.packageName+".exports",file)
                                                val intent=Intent(Intent.ACTION_SEND).setType("application/json")
                                                    .putExtra(Intent.EXTRA_STREAM,uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                context.startActivity(Intent.createChooser(intent,"分享预设"))
                                            }
                                        })
                                        DropdownMenuItem({Text("删除")},{open=false;deleting=key})
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(enabled = name.isNotEmpty() && name !in names, onClick = {
                store.edit().putString(name, EditCodec.encode(current.copy(crop = CropState(), masks = emptyList()))).apply()
                names = store.all.keys.sorted()
                input = ""
            }) { Text("保存当前调整") }
        },
        dismissButton = { TextButton(onClick = close) { Text("完成") } }
    )
}
