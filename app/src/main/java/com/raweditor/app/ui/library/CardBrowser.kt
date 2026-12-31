package com.raweditor.app.ui.library

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.pager.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*

import com.raweditor.app.data.*
import com.raweditor.app.processing.Histogram
import com.raweditor.app.ui.editor.HistogramView

@Composable
internal fun CardBrowser(tree:Uri,library:List<LibraryPhoto>,close:()->Unit,importSelected:(List<Uri>)->Unit) {
    val ctx=LocalContext.current
    var retry by remember { mutableIntStateOf(0) }
    val source=remember(tree,retry){CardSource(ctx.contentResolver)}
    val files=remember(source){mutableStateListOf<CardFile>()}
    val reviews=remember(source){mutableStateMapOf<Uri,Review>()}
    val known=remember(source){mutableStateMapOf<Uri,Boolean>()}
    var busy by remember(source){mutableStateOf(true)}
    var failed by remember(source){mutableIntStateOf(0)}
    var page by remember(source){mutableIntStateOf(-1)}
    var subset by remember(source){mutableStateOf(emptyList<CardFile>())}
    var filter by remember{mutableStateOf("全部")}
    var stack by remember{mutableStateOf(true)}
    val grid=rememberLazyGridState()
    fun back(){if(page<0) close() else page=-1}
    BackHandler { back() }
    fun get(f:CardFile)=reviews[f.uri] ?: Review()
    fun mark(f:CardFile,r:Review){
        val v=if(known[f.uri]==true || r.flag<0) r.copy(picked=false) else r
        reviews[f.uri]=v
        v.write(ctx,f.uri)
    }
    fun toggle(f:CardFile){
        val r=get(f)
        mark(f,r.copy(picked=!r.picked,flag=if(r.flag<0)0 else r.flag))
    }
    LaunchedEffect(source) {
        val sizes=library.groupBy { it.sizeBytes }
        failed=source.scan(tree){batch->
            val ready=batch.associate { f->
                val identity=ctx.getSharedPreferences("review_identity",0)
                val key=f.uri.toString()
                val stamp="${f.size}-${f.modified}"
                if(identity.getString(key,null)!=stamp){
                    if(identity.contains(key))Review().write(ctx,f.uri)
                    identity.edit().putString(key,stamp).apply()
                }
                f.uri to Review.read(ctx,f.uri)
            }
            withContext(Dispatchers.Main){reviews.putAll(ready);files.addAll(batch)}
        }
        busy=false
        for(f in files.toList()){
            val matches=sizes[f.size] ?: continue
            val duplicate=withContext(Dispatchers.IO){
                val sum=runCatching { ctx.contentResolver.openInputStream(f.uri)?.let { digest(it) } }.getOrNull()
                sum!=null && matches.any { it.digest(ctx)==sum }
            }
            known[f.uri]=duplicate
            if(duplicate && get(f).picked) mark(f,get(f))
        }
    }
    val list=files.filter { f->
        val r=get(f)
        when(filter){
            "全部"->true
            "收藏"->r.heart
            "保留"->r.flag==1
            "淘汰"->r.flag<0
            "已选"->r.picked
            "已导入"->known[f.uri]==true
            else->r.stars.toString()+"星"==filter
        }
    }
    val selected=files.filter { get(it).picked && known[it.uri]!=true }
    val free=remember(source){ctx.filesDir.usableSpace}
    val bytes=selected.sumOf { it.size }
    val groups=remember(list,stack){
        val result=mutableListOf<MutableList<CardFile>>()
        val suffix=Regex("""^(.*?)(\d+)\.[^.]+$""")
        for(f in list){
            val last=result.lastOrNull()?.lastOrNull()
            val a=last?.let { suffix.matchEntire(it.name)?.groupValues }
            val b=suffix.matchEntire(f.name)?.groupValues
            if(stack && b?.get(2)?.toLongOrNull()!=null && last!=null && last.parent==f.parent && f.modified>0 && kotlin.math.abs(last.modified-f.modified)<=2000L &&
                a!=null && b!=null && a[1]==b[1] && a[2].toLongOrNull()?.plus(1)==b[2].toLongOrNull())
                result.last().add(f)
            else result.add(mutableListOf(f))
        }
        result
    }
    fun size(n:Long)=android.text.format.Formatter.formatFileSize(ctx,n)
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.safeDrawingPadding()) {
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                TextButton({back()}){Text(if(page>=0) "网格" else "返回")}
                Text("读卡器选片",Modifier.weight(1f),style=MaterialTheme.typography.titleMedium)
                if(page<0){
                    TextButton({stack=!stack}){Text(if(stack)"展开连拍" else "堆叠连拍")}
                    TextButton({retry++},enabled=!busy){Text("刷新")}
                }
            }
            if(page<0){
                Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)){
                    for(t in listOf("全部","收藏","保留","淘汰","1星","2星","3星","4星","5星","已选","已导入"))
                        FilterChip(filter==t,{filter=t},{Text(t)})
                }
                Text(when{
                    busy->"扫描中 · ${files.size} 张"
                    failed>0->"部分目录无法读取，请检查读卡器后刷新"
                    files.isEmpty()->"未找到 RAW，请选择 DCIM 或相机目录"
                    else->"${list.size} 张 · 点击大图评分，勾选自动记住"
                },Modifier.padding(horizontal=14.dp),style=MaterialTheme.typography.bodySmall)
                if(busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                LazyVerticalGrid(GridCells.Adaptive(112.dp),Modifier.weight(1f),state=grid,contentPadding=PaddingValues(6.dp)) {
                    itemsIndexed(groups,key={_,g->g.first().uri.toString()}) { _,g ->
                        val f=g.first()
                        val r=get(f)
                        Column(Modifier.padding(3.dp).clickable {subset=list;page=list.indexOf(f)}) {
                            Box(Modifier.fillMaxWidth().aspectRatio(1f).background(Color.Black)
                                .border(2.dp,if(r.picked) MaterialTheme.colorScheme.primary else Color.Transparent)) {
                                CardPreview(source,f,false)
                                if(known[f.uri]!=true) Checkbox(r.picked,{toggle(f)},Modifier.align(Alignment.TopEnd).background(Color(0x77000000)),
                                    colors=CheckboxDefaults.colors(uncheckedColor=Color.White))
                                if(g.size>1) Text("连拍 ×${g.size}",Modifier.background(Color.Black),color=Color.White)
                                val tag=buildString{
                                    if(known[f.uri]==true) append("已导入 ")
                                    if(r.flag!=0) append(if(r.flag>0)"保留 " else "淘汰 ")
                                    if(r.heart) append("♥ ")
                                    if(r.stars>0) append("★${r.stars}")
                                }
                                if(tag.isNotEmpty()) Text(tag,Modifier.align(Alignment.BottomStart).background(Color.Black),color=Color.White,style=MaterialTheme.typography.labelSmall)
                            }
                            Text(f.name,maxLines=1,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.labelSmall)
                        }
                    }
                }
                Row(Modifier.horizontalScroll(rememberScrollState())){
                    TextButton({val allowed=list.toHashSet();files.forEach{mark(it,get(it).copy(picked=it in allowed && get(it).flag>=0))}},enabled=list.isNotEmpty()&&!busy){
                        Text("仅选当前筛选（跳过淘汰）")
                    }
                    TextButton({selected.forEach{toggle(it)}}){Text("清空勾选")}
                }
            }else{
                val pager=rememberPagerState(initialPage=page){subset.size}
                val current=subset[pager.currentPage]
                val r=get(current)
                HorizontalPager(pager,Modifier.weight(1f).background(Color.Black)) { i ->
                    val file=subset[i]
                    CardPreview(source,file,true){flag->
                        val old=get(file)
                        mark(file,old.copy(flag=flag,picked=flag>0))
                    }
                }
                Text("${pager.currentPage+1}/${subset.size} · ${current.name}  "+when(r.flag){1->"保留";-1->"淘汰";else->"上滑保留，下滑淘汰"},
                    Modifier.padding(horizontal=12.dp),maxLines=1,style=MaterialTheme.typography.bodySmall)
                Row(verticalAlignment=Alignment.CenterVertically,modifier=Modifier.horizontalScroll(rememberScrollState())){
                    for(i in 1..5) Text(if(i<=r.stars)"★" else "☆",Modifier.clickable {mark(current,r.copy(stars=if(i==r.stars)0 else i))}.padding(8.dp),style=MaterialTheme.typography.titleLarge)
                    TextButton({mark(current,r.copy(heart=!r.heart))}){Text(if(r.heart)"♥ 已收藏" else "♡ 收藏")}
                    TextButton({toggle(current)},enabled=known[current.uri]!=true){Text(if(known[current.uri]==true)"已导入" else if(r.picked)"已选 ✓" else "选中")}
                }
            }
            Row(Modifier.fillMaxWidth().padding(8.dp),verticalAlignment=Alignment.CenterVertically) {
                Text("预计 "+size(bytes)+(if(selected.any{it.size<=0})" + 未知" else "")+"\n可用 "+size(free),Modifier.weight(1f),style=MaterialTheme.typography.labelMedium)
                Button({importSelected(selected.map{it.uri})},enabled=selected.isNotEmpty() && bytes*1.2<=free){
                    Text(if(bytes*1.2>free)"空间不足" else "导入所选 (${selected.size})")
                }
            }
        }
    }
}
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CardPreview(source:CardSource,file:CardFile,large:Boolean,swipe:(Int)->Unit={}) {
    var image by remember(source,file){mutableStateOf<Bitmap?>(null)}
    var done by remember(source,file){mutableStateOf(false)}
    LaunchedEffect(source,file) { image=source.read(file,large); done=true }
    val action by rememberUpdatedState(swipe)
    var zoom by remember(file){mutableFloatStateOf(1f)}
    var pan by remember(file){mutableStateOf(Offset.Zero)}
    val transform=rememberTransformableState { factor,delta,_ ->
        zoom=(zoom*factor).coerceIn(1f,5f)
        pan=if(zoom==1f) Offset.Zero else pan+delta
    }
    Box(Modifier.fillMaxSize().then(if(!large) Modifier else Modifier
        .pointerInput(file){
            awaitEachGesture {
                val first=awaitFirstDown(false,androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                var valid=zoom==1f
                do {
                    val event=awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                    if(event.changes.size!=1) valid=false
                    val p=event.changes.first()
                    if(!p.pressed && valid) {
                        val delta=p.position-first.position
                        if(kotlin.math.abs(delta.y)>maxOf(54.dp.toPx(),1.6f*kotlin.math.abs(delta.x))) action(if(delta.y<0) 1 else -1)
                    }
                }while(event.changes.any{it.pressed})
            }
        }
        .pointerInput(file){detectTapGestures(onDoubleTap={zoom=if(zoom>1f) 1f else 2f;pan=Offset.Zero})}
        .transformable(state=transform,canPan={zoom>1f})),contentAlignment=Alignment.Center) {
        val b=image
        if(b!=null) Image(b.asImageBitmap(),file.name,Modifier.fillMaxSize().graphicsLayer {
            scaleX=zoom;scaleY=zoom
            val x=size.width*(zoom-1)/2;val y=size.height*(zoom-1)/2
            translationX=pan.x.coerceIn(-x,x);translationY=pan.y.coerceIn(-y,y)
        },contentScale=if(large) ContentScale.Fit else ContentScale.Crop)
        else if(done) Text(if(large)source.problem(file)?:"暂无预览，可尝试导入原片" else "暂无预览",color=Color.LightGray)
        else CircularProgressIndicator(Modifier.size(22.dp))
        if(large && b!=null && zoom==1f) {
            val hist by produceState<Histogram.Result?>(null,b) {
                value=withContext(Dispatchers.Default) {
                    val h=Histogram.Result(IntArray(256),IntArray(256),IntArray(256))
                    val step=maxOf(1,maxOf(b.width,b.height)/300)
                    for(y in 0 until b.height step step) for(x in 0 until b.width step step){
                        val rgb=b.getPixel(x,y)
                        h.r[rgb shr 16 and 255]++;h.g[rgb shr 8 and 255]++;h.b[rgb and 255]++
                    }
                    h
                }
            }
            HistogramView(hist,Modifier.align(Alignment.TopEnd).size(112.dp,56.dp))
            source.info(file)?.let { info ->
                val caption=buildList {
                    if(info.iso>0)add("ISO ${info.iso}")
                    if(info.shutterMicros>0)add(if(info.shutterMicros<1000000)"1/${(1000000f/info.shutterMicros).toInt()}s" else info.shutterText)
                    else if(info.shutterMs>0)add(info.shutterText)
                    if(info.aperture100>0)add("f/${info.aperture100/100f}")
                    if(info.focalLenMm10>0)add(info.focalText)
                }.joinToString("   ")
                val details=listOf(info.equipmentLabel,caption).filter{it.isNotBlank()}.joinToString("\n")
                if(details.isNotEmpty()) Text(details,Modifier.align(Alignment.BottomStart).background(Color(0x99000000)).padding(6.dp),color=Color.White,style=MaterialTheme.typography.labelMedium)
            }
        }
    }
}
