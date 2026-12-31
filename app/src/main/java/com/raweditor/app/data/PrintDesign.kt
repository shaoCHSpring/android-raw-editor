package com.raweditor.app.data

import android.graphics.*
import com.raweditor.app.model.EditParameters
import java.io.OutputStream
import kotlin.math.*

data class Design(
    val border:Float=.035f,val radius:Float=0f,val depth:Float=0f,val background:String="",
    val font:Int=0,val alignment:Int=0,val author:String="",val social:Int=0,
    val target:Int=0,val columns:Int=0
)

internal fun EditParameters.recipe()=listOf("EV" to exposure,"对比" to contrast,"高光" to highlights,"阴影" to shadows,
    "白色" to whites,"黑色" to blacks,"色温偏移" to temperature,"色调" to tint,"自然饱和" to vibrance,
    "饱和" to saturation,"清晰" to clarity,"去雾" to dehaze).filter{it.second!=0f}.joinToString("    "){
        it.first+" "+(if(it.first=="EV")"%+.2f".format(it.second) else "%+d".format((it.second*100).roundToInt()))
    }.ifBlank{"EV 0.00"}

internal fun palette(b:Bitmap):IntArray {
    val samples=IntArray(4096){b.getPixel(it%64*b.width/64,it/64*b.height/64)}
    samples.sortByLuma()
    val colors=IntArray(5){samples[400+it*810]}
    repeat(7){
        val sums=Array(5){IntArray(4)}
        for(c in samples){
            val r=Color.red(c);val g=Color.green(c);val blue=Color.blue(c)
            val idx=colors.indices.minBy{i->
                val x=r-Color.red(colors[i]);val y=g-Color.green(colors[i]);val z=blue-Color.blue(colors[i])
                x*x+y*y+z*z
            }
            sums[idx][0]+=r;sums[idx][1]+=g;sums[idx][2]+=blue;sums[idx][3]++
        }
        for(i in colors.indices){
            val a=sums[i];val n=a[3]
            if(n>0)colors[i]=Color.rgb(a[0]/n,a[1]/n,a[2]/n)
        }
    }
    colors.sortByLuma()
    return colors
}
private fun IntArray.sortByLuma(){
    sortedBy{Color.red(it)*54+Color.green(it)*183+Color.blue(it)*19}.toIntArray().copyInto(this)
}

internal fun socialCanvas(input:Bitmap,d:Design,proof:Boolean):Bitmap{
    if(d.social==0)return input
    val w=if(proof)480 else 1080
    val h=if(d.social==1)w else w*4/3
    val out=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888)
    val s=min(w.toFloat()/input.width,h.toFloat()/input.height)
    val x=(w-input.width*s)/2;val y=(h-input.height*s)/2
    Canvas(out).apply {
        drawColor(input.getPixel(0,0))
        drawBitmap(input,null,RectF(x,y,w-x,h-y),Paint(Paint.FILTER_BITMAP_FLAG))
    }
    input.recycle()
    return out
}

internal fun limitedJpeg(original:Bitmap,out:OutputStream,options:ExportOptions,info:RawFileInfo){
    var src=original
    val limit=options.design.target*1024L
    try{
        while(true){
            val exif=if(options.exif)PhotoExif.encode(info,src.width,src.height) else null
            fun compress(stream:OutputStream,q:Int){
                val sink=if(exif==null)stream else PhotoExif.JpegStream(stream,exif)
                check(src.compress(Bitmap.CompressFormat.JPEG,q,sink))
            }
            var lo=25;var hi=options.quality;var best=0
            while(lo<=hi){
                val q=(lo+hi)/2
                var bytes=0L
                compress(object:OutputStream(){
                    override fun write(b:Int){bytes++}
                    override fun write(b:ByteArray,off:Int,len:Int){bytes+=len}
                },q)
                if(bytes<=limit){best=q;lo=q+1}else hi=q-1
            }
            if(best>0){compress(out,best);return}
            check(max(src.width,src.height)>64){"目标太小，请提高文件大小上限"}
            val next=Bitmap.createScaledBitmap(src,max(1,src.width*3/4),max(1,src.height*3/4),true)
            if(src!==original)src.recycle()
            src=next
        }
    }finally{if(src!==original)src.recycle()}
}
