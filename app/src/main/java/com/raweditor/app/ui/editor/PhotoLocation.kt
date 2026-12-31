package com.raweditor.app.ui.editor

import android.content.Intent
import android.net.Uri
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.*

/** 部分 Android 版本无法识别 CR3，尝试读取 Canon CMT4 中的 TIFF GPS 目录。 */
private fun canonGps(path:String):Pair<Double,Double>? = runCatching {
    RandomAccessFile(path,"r").use { file ->
        val chunk=ByteArray(65536)
        var start=0L
        while(start<minOf(file.length(),16L*1024*1024)) {
            file.seek(start)
            val n=file.read(chunk)
            if(n<12) break
            for(i in 0..n-8) {
                if(chunk[i]!=67.toByte() || chunk[i+1]!=77.toByte() || chunk[i+2]!=84.toByte() || chunk[i+3]!=52.toByte()) continue
                file.seek(start+i+4)
                val buf=ByteArray(minOf(65536L,file.length()-file.filePointer).toInt())
                file.readFully(buf)
                val b=ByteBuffer.wrap(buf).order(if(buf[0]==73.toByte()) ByteOrder.LITTLE_ENDIAN else ByteOrder.BIG_ENDIAN)
                if(b.getShort(2).toInt()!=42) continue
                val base=b.getInt(4)
                val tags=(0 until b.getShort(base).toInt().coerceIn(0,64)).associate {
                    val pos=base+2+12*it
                    b.getShort(pos).toInt() to pos
                }
                fun degrees(id:Int,positive:Char,negative:Char):Double {
                    val ref=buf[tags.getValue(id)+8].toInt().toChar()
                    require(ref==positive || ref==negative)
                    val tag=tags.getValue(id+1)
                    require(b.getShort(tag+2).toInt()==5 && b.getInt(tag+4)==3)
                    val pos=b.getInt(tag+8)
                    fun value(k:Int)=Integer.toUnsignedLong(b.getInt(pos+k)).toDouble()/Integer.toUnsignedLong(b.getInt(pos+k+4))
                    return (value(0)+value(8)/60+value(16)/3600)*(if(ref==positive) 1 else -1)
                }
                return degrees(1,'N','S') to degrees(3,'E','W')
            }
            start+=n-8
        }
        null
    }
}.getOrNull()

@Composable
fun PhotoLocation(path:String,close:()->Unit) {
    val context=LocalContext.current
    var loading by remember { mutableStateOf(true) }
    var coordinates by remember { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(path) {
        coordinates=withContext(Dispatchers.IO) {
            fun valid(point:Pair<Double,Double>) = point.first in -90.0..90.0 &&
                point.second in -180.0..180.0 && (point.first!=0.0 || point.second!=0.0)
            val point=runCatching {
                val a=FloatArray(2)
                if(android.media.ExifInterface(path).getLatLong(a)) a[0].toDouble() to a[1].toDouble() else null
            }.getOrNull()?.takeIf(::valid) ?: canonGps(path)
            point?.takeIf(::valid)?.let {
                String.format(java.util.Locale.US,"%.6f,%.6f",it.first,it.second)
            }
        }
        loading=false
    }
    AlertDialog(onDismissRequest=close,title={Text("拍摄地点")},text={
        Text(when {
            loading -> "读取原片 GPS…"
            coordinates==null -> "没有读到有效 GPS 坐标。可能没有记录位置、导入时已隐藏坐标，或当前格式不支持。"
            failed -> "$coordinates\n未找到可用的地图应用。"
            else -> "$coordinates\n点击下方按钮会将坐标交给地图应用。"
        })
    },confirmButton={
        if(coordinates!=null) TextButton(onClick={
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW,Uri.parse("geo:$coordinates?q=$coordinates"))) }
                .onFailure { failed=true }
        }){Text("在地图中查看")}
    },dismissButton={TextButton(close){Text("关闭")}})
}
