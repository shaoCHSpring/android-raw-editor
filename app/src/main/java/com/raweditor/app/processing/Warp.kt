package com.raweditor.app.processing

import android.graphics.*
import com.raweditor.app.model.CropState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.nativeCanvas

private fun Geometry.matrix(w:Float,h:Float):Matrix {
    val dst=floatArrayOf(0f,0f,w,0f,w,h,0f,h)
    val src=FloatArray(8)
    for(i in 0..6 step 2) {
        val p=source(dst[i]/w,dst[i+1]/h)
        src[i]=p.x*w;src[i+1]=p.y*h
    }
    return Matrix().apply { check(setPolyToPoly(src,0,dst,0,4)) }
}

fun Modifier.project(geometry: Geometry?):Modifier = if(geometry==null) this else drawWithContent {
    val canvas=drawContext.canvas.nativeCanvas
    val saved=canvas.save()
    try {
        canvas.clipRect(0f,0f,size.width,size.height)
        canvas.concat(geometry.matrix(size.width,size.height))
        drawContent()
    } finally { canvas.restoreToCount(saved) }
}

fun correctLens(input:Bitmap,amount:Float):Bitmap {
    if(amount==0f) return input
    val w=input.width; val h=input.height
    val lens=Radial(amount,w,h)
    val n=96
    val vertices=FloatArray((n+1)*(n+1)*2)
    var i=0
    for(y in 0..n) for(x in 0..n) {
        val u=2f*x/n-1f;val v=2f*y/n-1f
        val f=lens.factor(u,v)
        vertices[i++]=(1f+u*f)*w*.5f
        vertices[i++]=(1f+v*f)*h*.5f
    }
    return Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888).also {
        Canvas(it).drawBitmapMesh(input,n,n,vertices,0,null,0,Paint(Paint.FILTER_BITMAP_FLAG))
    }
}

fun warpPhoto(input:Bitmap,crop:CropState):Bitmap {
    if(!crop.warped) return correctLens(input,crop.distortion)
    val out=Bitmap.createBitmap(input.width,input.height,Bitmap.Config.ARGB_8888)
    val geometry=Geometry(crop,input.width,input.height)
    val lens=correctLens(input,crop.distortion)
    Canvas(out).drawBitmap(lens,geometry.matrix(input.width.toFloat(),input.height.toFloat()),Paint(Paint.FILTER_BITMAP_FLAG))
    if(lens!==input) lens.recycle()
    return out
}
