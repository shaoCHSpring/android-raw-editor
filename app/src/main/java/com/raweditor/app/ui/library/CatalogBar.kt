package com.raweditor.app.ui.library

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Clear
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.unit.dp
import com.raweditor.app.data.LibraryPhoto

@Composable
internal fun CatalogBar(s:LibraryUiState,vm:LibraryViewModel,queue:()->Unit){
    var bin by remember{mutableStateOf(false)}
    var manage by remember{mutableStateOf(false)}
    var menu by remember{mutableStateOf(false)}
    if(s.batch!=null) TextButton(queue){Text("导出队列   ${s.batch.done} / ${s.batch.total}")}
    Row(Modifier.fillMaxWidth().padding(horizontal=12.dp),verticalAlignment=Alignment.CenterVertically) {
        Surface(Modifier.weight(1f),shape=androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
            color=MaterialTheme.colorScheme.surfaceVariant.copy(alpha=.68f)) {
            androidx.compose.foundation.text.BasicTextField(s.query,{vm.order(it,s.sort,s.reverse)},
                Modifier.fillMaxWidth(),singleLine=true,
                cursorBrush=androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.primary),
                textStyle=MaterialTheme.typography.bodyMedium.copy(color=MaterialTheme.colorScheme.onSurface),
                decorationBox={ field ->
                    Row(Modifier.heightIn(min=46.dp).padding(start=14.dp),verticalAlignment=Alignment.CenterVertically) {
                        Icon(Icons.Default.Search,null,Modifier.size(19.dp),MaterialTheme.colorScheme.onSurfaceVariant)
                        Box(Modifier.weight(1f).padding(horizontal=8.dp)) {
                            if(s.query.isEmpty()) Text("文件名、相机或镜头",style=MaterialTheme.typography.bodySmall,maxLines=1,color=MaterialTheme.colorScheme.onSurfaceVariant)
                            field()
                        }
                        if(s.query.isNotEmpty()) IconButton({vm.order("",s.sort,s.reverse)}) { Icon(Icons.Default.Clear,"清空搜索") }
                    }
                })
        }
        Box{
            TextButton({menu=true}){Text((if(s.sort=="默认")"排序" else s.sort)+(if(s.reverse)" ↑" else " ▾"))}
            DropdownMenu(menu,{menu=false}){
                listOf("默认","最近编辑","最近导入","文件名","拍摄时间","星级","文件大小").forEach{t->
                    DropdownMenuItem({Text(t)},{vm.order(s.query,t,false);menu=false})
                }
                DropdownMenuItem({Text("反转顺序")},{vm.order(s.query,s.sort,!s.reverse);menu=false})
            }
        }
        Box {
            TextButton({manage=true}){Text(if(s.checking)"比对中" else if(s.duplicates!=null)"查重中" else "整理")}
            DropdownMenu(manage,{manage=false}) {
                DropdownMenuItem({Text(if(s.duplicates==null)"查找重复照片" else "退出查重")},{manage=false;vm.duplicates()},enabled=!s.checking)
                DropdownMenuItem({Text("回收站 · ${s.trash.size}")},{manage=false;bin=true})
            }
        }
    }
    var erase by remember {mutableStateOf<LibraryPhoto?>(null)}
    if(bin) AlertDialog(onDismissRequest={bin=false},title={Text("回收站")},text={
        Column{
            Text("保留原片与调整记录，永久删除后无法恢复。",style=MaterialTheme.typography.bodySmall)
            LazyColumn(Modifier.heightIn(max=380.dp)){
                items(s.trash,key={it.id}){p->
                    Text(p.name)
                    Row{
                        TextButton({vm.recover(setOf(p.id),false)}){Text("恢复")}
                        TextButton({erase=p},enabled=s.batch==null){Text("永久删除",color=MaterialTheme.colorScheme.error)}
                    }
                }
            }
        }
    },dismissButton={TextButton({bin=false}){Text("关闭")}},confirmButton={
        TextButton({vm.recover(s.trash.map{it.id}.toSet(),false);bin=false},enabled=s.trash.isNotEmpty()){Text("全部恢复")}
    })
    erase?.let{p->AlertDialog(onDismissRequest={erase=null},title={Text("永久删除 ${p.name}？")},confirmButton={
        TextButton({vm.recover(setOf(p.id),true);erase=null}){Text("确认永久删除")}
    },dismissButton={TextButton({erase=null}){Text("取消")}})}
}
