package com.raweditor.app.data

import com.raweditor.app.model.*

internal object MaskCodec {
    fun encode(m: LocalMask) = with(m) {
        buildList {
            addAll(listOf(kind.name,x,y,endX,endY,feather,tolerance,target,color,invert,
                exposure,contrast,saturation,strokes.size))
            for (stroke in strokes) {
                add(stroke.radius); add(stroke.erase); add(stroke.points.size)
                stroke.points.forEach { add(it.x); add(it.y) }
            }
            if(combine!=Combine.Independent || name.isNotEmpty() || opacity!=1f) add(combine.name)
            if(name.isNotEmpty() || opacity!=1f) {
                add(opacity)
                add(java.util.Base64.getEncoder().encodeToString(name.toByteArray()))
            }
        }.joinToString(",")
    }

    fun decode(s: String): LocalMask {
        val v = s.split(',').iterator()
        fun f(min: Float = 0f, max: Float = 1f) = v.next().toFloat().also { require(it in min..max) }
        fun count() = v.next().toInt().also { require(it in 0..100000) }
        val m = LocalMask(MaskKind.valueOf(v.next()), f(), f(), f(), f(), f(), f(.01f), f(),
            v.next().toInt().also { require(it in 0..0xffffff) }, v.next().toBooleanStrict(),
            f(-3f,3f), f(-1f), f(-1f), List(count()) {
                BrushStroke(f(.005f,.25f), v.next().toBooleanStrict(),
                    List(count()) { StrokePoint(f(),f()) }.also { require(it.isNotEmpty()) })
            })
        val mode=if(v.hasNext()) Combine.valueOf(v.next()) else Combine.Independent
        val opacity=if(v.hasNext()) f() else 1f
        val label=if(v.hasNext()) java.util.Base64.getDecoder().decode(v.next()).decodeToString() else ""
        require(!v.hasNext() && label.length<=32)
        return m.copy(combine=mode,name=label,opacity=opacity)
    }
}
