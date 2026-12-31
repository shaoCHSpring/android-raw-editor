package com.raweditor.app.data

import android.graphics.*

internal fun dominant(src:Bitmap):Int {
    val hist=IntArray(4096)
    val r=IntArray(4096);val g=IntArray(4096);val b=IntArray(4096)
    for(y in 0..63) for(x in 0..63) {
        val c=src.getPixel(x*src.width/64,y*src.height/64)
        val i=(Color.red(c)/16)*256+(Color.green(c)/16)*16+Color.blue(c)/16
        hist[i]++
        r[i]+=Color.red(c);g[i]+=Color.green(c);b[i]+=Color.blue(c)
    }
    val k=hist.indices.maxBy { hist[it] }
    return Color.rgb(r[k]/hist[k],g[k]/hist[k],b[k]/hist[k])
}

internal fun drawSplit(out:Bitmap,before:Bitmap) {
    val w=out.width;val h=out.height
    val u=minOf(w,h)*.035f
    val p=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    Canvas(out).apply {
        save()
        clipRect(0,0,w/2,h)
        drawBitmap(before,null,Rect(0,0,w,h),p)
        restore()
        p.color=Color.WHITE
        p.strokeWidth=u*.07f
        drawLine(w*.5f,0f,w*.5f,h.toFloat(),p)
        p.textSize=u
        p.setShadowLayer(u*.18f,0f,0f,Color.BLACK)
        drawText("原图",u,2*u,p)
        p.textAlign=Paint.Align.RIGHT
        drawText("调色后",w-u,2*u,p)
    }
}
