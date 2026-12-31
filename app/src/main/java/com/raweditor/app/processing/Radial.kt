package com.raweditor.app.processing

import com.raweditor.app.model.StrokePoint

class Radial(amount:Float,width:Int,height:Int) {
    private val aspect=width.toFloat()/height
    private val dx=aspect*aspect/(1f+aspect*aspect)
    private val k=.22f*amount
    private val scale=1f/(1f+minOf(0f,k))
    fun factor(x:Float,y:Float) = (1f+k*(dx*x*x+(1f-dx)*y*y))*scale
    fun source(x:Float,y:Float):StrokePoint {
        if(k==0f) return StrokePoint(x,y)
        val a=2*x-1; val b=2*y-1
        var lo=0f; var hi=1f
        repeat(17) {
            val t=(lo+hi)*.5f
            if(t*factor(a*t,b*t)>1f) hi=t else lo=t
        }
        return StrokePoint((1+a*lo)*.5f,(1+b*lo)*.5f)
    }
}
