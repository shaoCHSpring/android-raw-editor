package com.raweditor.app.processing

import com.raweditor.app.model.*
import kotlin.math.*

/** 预览与逐行导出使用相同的归一化像素中心。范围蒙版从全局调色前的 RGB 取样。 */
class MaskField(val m: LocalMask, width: Int, height: Int, resolution: Int = 1024) {
    private val aspect = width.toFloat()/height
    private val dx = (m.endX-m.x)*aspect
    private val dy = m.endY-m.y
    private val length2 = max(.000001f, dx*dx + dy*dy)
    private val rx = max(.01f, abs(m.endX-m.x))
    private val ry = max(.01f, abs(m.endY-m.y))
    private val red = (m.color shr 16)/255f
    private val green = (m.color shr 8 and 255)/255f
    private val blue = (m.color and 255)/255f
    private val w = (resolution*min(1f, aspect)).roundToInt().coerceAtLeast(2)
    private val h = (resolution*min(1f, 1f/aspect)).roundToInt().coerceAtLeast(2)
    private val alpha = if (m.kind == MaskKind.Brush) FloatArray(w*h) else null
    val gain = 2f.pow(m.exposure) - 1f

    init {
        if (alpha != null) for (stroke in m.strokes) {
            val radius = max(1f, stroke.radius*min(w,h))
            var px = stroke.points.first().x*(w-1)
            var py = stroke.points.first().y*(h-1)
            for (point in stroke.points) {
                val x = point.x*(w-1)
                val y = point.y*(h-1)
                val n = max(1, ceil(hypot(x-px,y-py)/max(1f,radius*.2f)).toInt())
                for (j in 1..n) {
                    val cx = px + (x-px)*j/n
                    val cy = py + (y-py)*j/n
                    for (v in max(0,(cy-radius).toInt())..min(h-1,(cy+radius).toInt())) {
                        val yy = (v-cy)*(v-cy)
                        for (u in max(0,(cx-radius).toInt())..min(w-1,(cx+radius).toInt())) {
                            val d = (u-cx)*(u-cx)+yy
                            if (d >= radius*radius) continue
                            val a = edge(sqrt(d)/radius)
                            val i = v*w+u
                            alpha[i] = if (stroke.erase) min(alpha[i],1f-a) else max(alpha[i],a)
                        }
                    }
                }
                px = x; py = y
            }
        }
    }

    private fun edge(distance: Float): Float {
        val t = ((1f-distance)/max(.001f,m.feather)).coerceIn(0f,1f)
        return t*t*(3f-2f*t)
    }

    fun weight(x: Float, y: Float, r: Float, g: Float, b: Float): Float {
        val a = when (m.kind) {
            MaskKind.Linear -> {
                val t = ((x-m.x)*aspect*dx + (y-m.y)*dy)/length2
                edge(t + (1f-m.feather)*.5f)
            }
            MaskKind.Radial -> {
                val u = (x-m.x)/rx; val v = (y-m.y)/ry
                edge(sqrt(u*u+v*v))
            }
            MaskKind.Color -> {
                val dr = r-red; val dg = g-green; val db = b-blue
                edge(sqrt((dr*dr+dg*dg+db*db)/3f)/m.tolerance)
            }
            MaskKind.Luma -> edge(abs(.2126f*r+.7152f*g+.0722f*b-m.target)/m.tolerance)
            MaskKind.Brush -> {
                val u = x*(w-1); val v = y*(h-1)
                val i = min(w-2,u.toInt()); val j = min(h-2,v.toInt())
                val k = j*w+i
                val map = alpha!!
                val top = map[k]+(map[k+1]-map[k])*(u-i)
                val bottom = map[k+w]+(map[k+w+1]-map[k+w])*(u-i)
                top+(bottom-top)*(v-j)
            }
        }
        return if (m.invert) 1f-a else a
    }
}

class CombinedField(val field: MaskField, private val previous: CombinedField?) {
    val m get() = field.m
    val gain get() = field.gain
    fun weight(x:Float,y:Float,r:Float,g:Float,b:Float):Float {
        val a=field.weight(x,y,r,g,b)
        if (previous==null || m.combine==Combine.Independent) return a
        return m.combine.merge(a,previous.weight(x,y,r,g,b))
    }
    companion object {
        fun fields(masks:List<LocalMask>,w:Int,h:Int,resolution:Int=1024):List<CombinedField> {
            val layers=mutableListOf<CombinedField>()
            for(m in masks) layers.add(CombinedField(MaskField(m,w,h,resolution),layers.lastOrNull()))
            return layers
        }
    }
}

class MaskProcessor private constructor(private val fields: List<CombinedField>, val width: Int, val height: Int) {
    companion object {
        fun build(p: EditParameters, w: Int, h: Int): MaskProcessor? {
            if (p.masks.none { it.adjusted }) return null
            return MaskProcessor(CombinedField.fields(p.masks,w,h).filter { it.m.adjusted }, w,h)
        }
    }

    fun apply(data: IntArray, offset: Int, first: Int, rows: Int) {
        var i = offset
        for (y in first until first+rows) {
            val fy = (y+.5f)/height
            for (x in 0 until width) {
                val fx = (x+.5f)/width
                val r = data[i]/65535f; val g = data[i+1]/65535f; val b = data[i+2]/65535f
                var gain = 1f; var contrast = 0f; var saturation = 1f
                for (j in fields.indices) {
                    val field = fields[j]
                    val t = field.weight(fx,fy,r,g,b)*field.m.opacity
                    gain *= 1f + t*field.gain
                    contrast += t*field.m.contrast
                    saturation *= 1f + t*field.m.saturation
                }
                val l = .2126f*r+.7152f*g+.0722f*b
                val shift = contrast.coerceIn(-1f,1f)*2f*l*(1f-l)*(l-.5f)
                for (c in i..i+2) {
                    val v = l + (data[c]/65535f-l)*saturation + shift
                    data[c] = ((v*gain).coerceIn(0f,1f)*65535f).roundToInt()
                }
                i += 3
            }
        }
    }
}
