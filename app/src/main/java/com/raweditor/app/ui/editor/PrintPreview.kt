package com.raweditor.app.ui.editor

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Paint
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.raweditor.app.data.*
import com.raweditor.app.model.CropState
import com.raweditor.app.processing.CropProcessor
import kotlinx.coroutines.*
import java.io.ByteArrayOutputStream

@Composable
fun PrintPreview(image:Bitmap?,original:Bitmap?,info:RawFileInfo?,crop:CropState,first:LibraryPhoto?,options:ExportOptions,selection:List<LibraryPhoto>) {
    val ctx=LocalContext.current
    val p=remember(first){first?.let { PhotoEdits(ctx).read(it.id) }}
    val columns=options.design.columns
    val batch by produceState<Triple<Bitmap,Bitmap,RawFileInfo>?>(null,first,columns){
        if(first!=null && p!=null) value=withContext(Dispatchers.IO){
            runCatching { if(columns==0) PhotoRenderer.sample(first,p) else PhotoRenderer.collage(ctx,selection,options,true).let{Triple(it.first,it.first,it.second)} }.getOrNull()
        }
    }
    val src=image ?: batch?.first ?: return
    val meta=info ?: batch?.third ?: return
    val before=original ?: batch?.second
    val geometry=if(columns>0)CropState() else p?.crop ?: crop
    val proof by produceState<Pair<Bitmap,String>?>(null,src,options,geometry) {
        delay(110)
        value=withContext(Dispatchers.Default) {
            fun reduce(b:Bitmap):Bitmap {
                val s=minOf(1f,640f/maxOf(b.width,b.height))
                val tmp=Bitmap.createScaledBitmap(b,maxOf(1,(b.width*s).toInt()),maxOf(1,(b.height*s).toInt()),true)
                return CropProcessor.applyOneShot(if(tmp===b) b.copy(Bitmap.Config.ARGB_8888,true) else tmp,geometry,0)
            }
            val a=if(options.comparison) before?.let(::reduce) else null
            val pic=FileExporter.finish(reduce(src),options.copy(longEdge=0,proof=true,recipe=if(columns>0)"组图 · ${selection.size} 张" else p?.recipe()?:options.recipe),meta,a)
            a?.recycle()
            val bytes=ByteArrayOutputStream()
            pic.compress(if(options.format==ExportFormat.Jpeg) Bitmap.CompressFormat.JPEG else Bitmap.CompressFormat.PNG,options.quality,bytes)
            val full=maxOf(meta.width,meta.height).toDouble()/minOf(640,maxOf(src.width,src.height))
            val ratio=if(options.longEdge>0) minOf(full,options.longEdge.toDouble()/maxOf(pic.width,pic.height)) else full
            val kb=bytes.size()*ratio*ratio/1024
            pic to if(kb>=1024) "%.1f MB".format(kb/1024) else "%.0f KB".format(maxOf(1.0,kb))
        }
    }
    proof?.let {
        Image(it.first.asImageBitmap(),"导出预览",Modifier.fillMaxWidth().height(104.dp))
        Text(if(options.design.target>0)"上限 ${options.design.target} KB" else if(columns>0)"组图 · ${selection.size} 张" else (if(first!=null) "首张" else "")+"预估 "+it.second,style=MaterialTheme.typography.bodySmall)
    }
}

@Composable
fun StampControls(stamp:Bitmap?,enabled:Boolean,set:(Bitmap?)->Unit) {
    val ctx=LocalContext.current
    val scope=rememberCoroutineScope()
    var sign by remember { mutableStateOf(false) }
    val load=rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if(uri!=null) scope.launch {
            val b=withContext(Dispatchers.IO) { runCatching {
                val opt=BitmapFactory.Options().apply { inJustDecodeBounds=true }
                fun decode()=ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it,null,opt) }
                decode()
                opt.inJustDecodeBounds=false
                while(maxOf(opt.outWidth,opt.outHeight)/opt.inSampleSize>1024) opt.inSampleSize*=2
                decode()
            }.getOrNull() }
            if(b!=null) set(b) else android.widget.Toast.makeText(ctx,"无法读取图片",0).show()
        }
    }
    Row {
        TextButton({load.launch("image/*")},enabled=enabled){Text("图片 Logo")}
        TextButton({sign=true},enabled=enabled){Text("手写签名")}
        if(stamp!=null) TextButton({set(null)},enabled=enabled){Text("移除")}
    }
    if(!sign) return
    val lines=remember { mutableStateListOf<Pair<Offset,Offset>>() }
    AlertDialog(onDismissRequest={sign=false},title={Text("手写签名")},text={
        Canvas(Modifier.fillMaxWidth().aspectRatio(2.5f).background(Color.DarkGray).pointerInput(Unit) {
            detectDragGestures { c,_ ->
                c.consume()
                lines.add(c.previousPosition/size.width.toFloat() to c.position/size.width.toFloat())
            }
        }) { lines.forEach { drawLine(Color.White,it.first*size.width,it.second*size.width,size.width*.008f,StrokeCap.Round) } }
    },dismissButton={TextButton({lines.clear()}){Text("清空")}},confirmButton={
        Button({
            val b=Bitmap.createBitmap(1000,400,Bitmap.Config.ARGB_8888)
            val pen=Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color=android.graphics.Color.WHITE
                strokeWidth=8f
                strokeCap=Paint.Cap.ROUND
                setShadowLayer(6f,0f,2f,android.graphics.Color.BLACK)
            }
            val canvas=android.graphics.Canvas(b)
            lines.forEach { (a,z)->canvas.drawLine(a.x*1000,a.y*1000,z.x*1000,z.y*1000,pen) }
            set(b)
            sign=false
        },enabled=lines.isNotEmpty()){Text("使用签名")}
    })
}
