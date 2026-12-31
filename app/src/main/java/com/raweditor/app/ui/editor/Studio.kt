package com.raweditor.app.ui.editor

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.*
import com.raweditor.app.data.*
import com.raweditor.app.processing.correctLens
import kotlinx.coroutines.*
import kotlin.math.abs

fun Modifier.panelSwipe(id:String,enabled:Boolean,switch:(Int)->Boolean)=pointerInput(id,enabled,switch) {
    if(!enabled) return@pointerInput
    awaitEachGesture {
        val down=awaitFirstDown(false,PointerEventPass.Initial)
        do {
            val p=awaitPointerEvent(PointerEventPass.Final).changes.singleOrNull() ?: break
            if(p.id!=down.id || (p.isConsumed && p.position!=p.previousPosition)) break
            val d=p.position-down.position
            if(!p.pressed) {
                if(abs(d.x)>56.dp.toPx() && abs(d.x)>abs(d.y)*1.6f) switch(if(d.x<0) 1 else -1)
                break
            }
        } while(true)
    }
}

@Composable
internal fun warmPhotos(sequence:List<LibraryPhoto>,id:String,ready:Boolean):Bitmap? {
    val ctx=LocalContext.current
    val cache=remember { android.util.LruCache<String,Bitmap>(3) }
    val current=remember(id){cache.get(id)}
    LaunchedEffect(id,ready){
        if(!ready)return@LaunchedEffect
        val index=sequence.indexOfFirst{it.id==id}
        delay(240)
        for(i in listOf(index+1,index-1)){
            val p=sequence.getOrNull(i)?:continue
            val bmp=runCatching{PhotoRenderer.thumbnail(ctx,p,PhotoEdits(ctx).read(p.id))}.getOrNull()
            if(bmp!=null)cache.put(p.id,bmp)
        }
    }
    return current
}

@Composable
fun Filmstrip(sequence:List<LibraryPhoto>,id:String,enabled:Boolean,switch:(Int)->Boolean) {
    val ctx=LocalContext.current
    val row=rememberLazyListState()
    val index=sequence.indexOfFirst { it.id==id }
    LaunchedEffect(index){row.scrollToItem(maxOf(0,index-2))}
    LazyRow(Modifier.fillMaxWidth().height(52.dp).graphicsLayer { alpha=if(enabled) 1f else 0f },
        state=row,horizontalArrangement=Arrangement.spacedBy(5.dp),contentPadding=PaddingValues(horizontal=10.dp)) {
        itemsIndexed(sequence,key={_,p->p.id}) { i,p ->
            val bmp by produceState<Bitmap?>(null,p,id,enabled) {
                if(enabled) value=withContext(Dispatchers.IO) {
                    BitmapFactory.decodeFile(PhotoRenderer.cache(ctx,p.id).path)
                        ?: p.thumbPath?.let { BitmapFactory.decodeFile(it,BitmapFactory.Options().apply { inSampleSize=2 }) }
                        ?: runCatching { PhotoRenderer.thumbnail(ctx,p,PhotoEdits(ctx).read(p.id)) }.getOrNull()
                }
            }
            Box(Modifier.size(48.dp).clickable(enabled && index>=0 && index!=i){switch(i-index)}
                .border(2.dp,if(i==index) MaterialTheme.colorScheme.primary else Color.Transparent).padding(3.dp),
                contentAlignment=Alignment.Center) {
                bmp?.let { Image(it.asImageBitmap(),p.name,Modifier.fillMaxSize(),contentScale=androidx.compose.ui.layout.ContentScale.Crop) }
                    ?: Text("${i+1}")
            }
        }
    }
}

@Composable
fun lensPreview(input:Bitmap?,amount:Float):Bitmap? {
    if(input==null || amount==0f) return input
    return key(input) {
        produceState(input,input,amount) { value=withContext(Dispatchers.Default){correctLens(input,amount)} }.value
    }
}

@Composable
fun Loupe(original:Bitmap,point:Offset,modifier:Modifier) {
    val x=(point.x*original.width).toInt().coerceIn(0,original.width-1)
    val y=(point.y*original.height).toInt().coerceIn(0,original.height-1)
    val rgb=original.getPixel(x,y)
    Column(modifier.padding(6.dp).background(Color.Black).padding(3.dp),horizontalAlignment=Alignment.CenterHorizontally) {
        Canvas(Modifier.size(94.dp)) {
            val scale=size.width/23
            drawContext.canvas.nativeCanvas.apply {
                save()
                clipRect(0f,0f,size.width,size.height)
                scale(scale,scale)
                drawBitmap(original,11f-x,11f-y,null)
                restore()
            }
            for(c in listOf(Color.Black,Color.White)) {
                val w=if(c==Color.Black) 3.dp.toPx() else 1.dp.toPx()
                drawCircle(c,scale*2,style=androidx.compose.ui.graphics.drawscope.Stroke(w))
                for(d in listOf(Offset(1f,0f),Offset(0f,1f),Offset(-1f,0f),Offset(0f,-1f)))
                    drawLine(c,center+d*scale*2f,center+d*scale*5f,w)
            }
        }
        Text("RGB  ${rgb shr 16 and 255}  ${rgb shr 8 and 255}  ${rgb and 255}",color=Color.White,fontSize=11.sp)
    }
}
