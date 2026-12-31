package com.raweditor.app.processing

import com.raweditor.app.model.EditParameters
import kotlin.math.*

object AutoAdjust {
    /** 对相机白平衡下的预览做亮度分位统计，限制提亮时高光损失。 */
    fun tune(p:EditParameters,pixels:IntArray,color:Boolean):EditParameters {
        val hist=IntArray(256)
        var sat=0.0
        var rSum=0.0;var gSum=0.0;var bSum=0.0;var n=0
        for(c in pixels) {
            val r=c shr 16 and 255;val g=c shr 8 and 255;val b=c and 255
            val y=(54*r+183*g+19*b) shr 8
            hist[y]++
            val delta=maxOf(r,g,b)-minOf(r,g,b)
            sat+=delta/255.0
            if(y in 45..219 && delta<y*.28f) { rSum+=r;gSum+=g;bSum+=b;n++ }
        }
        fun percentile(q:Float):Int {
            var left=max(1,(pixels.size*q).toInt())
            for(i in hist.indices) { left-=hist[i];if(left<=0)return i }
            return 255
        }
        val lo=percentile(.04f);val mid=percentile(.5f);val hi=percentile(.97f)
        val ev=log2(112f/max(8,mid)).coerceIn(-1.5f,1.5f)
        val limit=log2(253f/max(1,hi)).coerceAtLeast(0f)
        val light=p.copy(exposure=min(ev,limit+.12f)*.85f)
        if(!color) return light
        val wb=if(n>pixels.size/20) ColorTemperature.neutralize((rSum/n).toFloat(),(gSum/n).toFloat(),(bSum/n).toFloat()) else null
        return light.copy(contrast=((181f-hi+lo)/440f).coerceIn(-.1f,.29f),
            highlights=-((hi-208f)/170f).coerceIn(0f,.26f),
            shadows=((50f-lo)/180f).coerceIn(0f,.26f),
            vibrance=(.21f-(sat/pixels.size).toFloat()*.55f).coerceIn(-.06f,.2f),
            temperature=wb?.first?.times(.55f) ?: p.temperature,tint=wb?.second?.times(.55f) ?: p.tint)
    }

    /** 使用近水平和近垂直边缘的方向峰值，证据不足不改角度。 */
    fun level(rgb:IntArray,w:Int,h:Int):Float? {
        val bins=DoubleArray(61)
        fun y(i:Int):Int {
            val p=rgb[i]
            return (54*(p shr 16 and 255)+183*(p shr 8 and 255)+19*(p and 255)) shr 8
        }
        for(row in 1 until h-1) for(col in 1 until w-1) {
            val i=row*w+col
            val dx=y(i-w+1)+2*y(i+1)+y(i+w+1)-y(i-w-1)-2*y(i-1)-y(i+w-1)
            val dy=y(i+w-1)+2*y(i+w)+y(i+w+1)-y(i-w-1)-2*y(i-w)-y(i-w+1)
            val power=hypot(dx.toDouble(),dy.toDouble())
            if(power<60) continue
            val angle=(atan2(dy.toDouble(),dx.toDouble())*180/PI+225)%90-45
            if(abs(angle)<=15) bins[30+(angle*2).roundToInt()]+=power
        }
        val peak=bins.indices.maxBy { bins[it] }
        var weight=0.0;var sum=0.0
        for(j in max(0,peak-3)..min(60,peak+3)) {
            weight+=bins[j];sum+=bins[j]*(30-j)*.5
        }
        return if(weight<min(w,h)*28 || weight<bins.sum()*.16) null else (sum/weight).toFloat()
    }
}
