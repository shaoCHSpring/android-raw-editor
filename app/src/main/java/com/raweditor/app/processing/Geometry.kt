package com.raweditor.app.processing

import com.raweditor.app.model.*
import kotlin.math.*

/** 把输出矩形逆投影到原片，统一缩放到四个角都落在原片内。 */
class Geometry(val crop: CropState, width:Int, height:Int) {
    private val odd=crop.quarterTurns%2!=0
    private val aspect=if(odd) height.toFloat()/width else width.toFloat()/height
    private val rad=crop.angle*PI/180
    private val c=cos(rad).toFloat()
    private val s=sin(rad).toFloat()
    private var scale=1f
    init {
        var extent=1f
        for(x in listOf(0f,1f)) for(y in listOf(0f,1f)) {
            val p=source(x,y)
            extent=maxOf(extent,abs(p.x*2-1),abs(p.y*2-1))
        }
        scale=1f/extent
    }
    fun source(x:Float,y:Float):StrokePoint {
        val a=x*2-1;val b=y*2-1
        val fx=if(crop.flipH) -1f else 1f
        val fy=if(crop.flipV) -1f else 1f
        val u=(when(crop.quarterTurns){1-> -b;2-> -a;3-> b;else->a})*fx
        val v=(when(crop.quarterTurns){1-> a;2-> -b;3-> -a;else->b})*fy
        val k=scale/(1f+.24f*(crop.horizontal*u+crop.vertical*v))
        val l=(c*u+s*v/aspect)*k*fx
        val t=(c*v-s*u*aspect)*k*fy
        val px=when(crop.quarterTurns){1->t;2-> -l;3-> -t;else->l}
        val py=when(crop.quarterTurns){1-> -l;2-> -t;3->l;else->t}
        return StrokePoint((px+1)*.5f,(py+1)*.5f)
    }
}
