package com.raweditor.app.processing

import com.raweditor.app.model.Finish
import kotlin.math.*

/** 输入上下各含一行邻域，只有图像边界才复制边缘，输出可按任意行数分块。 */
object DetailFilter {
    fun render(src: IntArray, first: Int, dst: IntArray, offset: Int, width: Int, rows: Int,
               available: Int, f: Finish) {
        val stride = width*3
        var out = offset
        for (y in first until first+rows) for (x in 0 until width) {
            val i = y*stride+x*3
            val r = src[i]; val g = src[i+1]; val b = src[i+2]
            val l = (54*r+183*g+19*b)/256f
            var peak=0f;var chromaChange=0f;var count=0
            var sum = 0f; var red = 0f; var blue = 0f; var mass = 0f
            for (v in max(0,y-1)..min(available-1,y+1)) {
                for (u in max(0,x-1)..min(width-1,x+1)) {
                    val j = v*stride+u*3
                    if (i == j) continue
                    val a = src[j]; val c = src[j+2]
                    val nl = (54*a+183*src[j+1]+19*c)/256f
                    peak=max(peak,abs(nl-l));chromaChange+=abs((a-src[j+1])-(r-g))+abs((c-src[j+1])-(b-g));count++
                    val d = (nl-l)/6300f
                    val weight = (if (x==u || y==v) 1f else .7f)/(1f+d*d)
                    sum += (nl-l)*weight
                    red += (a-nl)*weight
                    blue += (c-nl)*weight
                    mass += weight
                }
            }
            val blur = sum/(1f+mass)
            val edge = abs(blur)/(abs(blur)+850f)
            val shift = blur*(f.luma*(1f-.65f*edge) - 1.65f*f.sharp*edge)
            val optics=f.optics
            val purple=((min(r,b)-g)/5400f).coerceIn(0f,1f)*optics[6]
            val green=((g-max(r,b))/5400f).coerceIn(0f,1f)*optics[7]
            val fringe=(purple+green)*((peak-2500f)/16000f).coerceIn(0f,1f)
            val alias=optics[8]*(chromaChange/(max(1,count)*9500f)).coerceIn(0f,1f)
            val smooth=max(f.chroma,alias)/(1f+mass)
            val dr=(red-(r-l)*mass)*smooth*(1-fringe)-(r-l)*fringe
            val db=(blue-(b-l)*mass)*smooth*(1-fringe)-(b-l)*fringe
            val dg = -(54f*dr+19f*db)/183f
            dst[out++] = (r+shift+dr).roundToInt().coerceIn(0,65535)
            dst[out++] = (g+shift+dg).roundToInt().coerceIn(0,65535)
            dst[out++] = (b+shift+db).roundToInt().coerceIn(0,65535)
        }
    }
}
