package com.raweditor.app.processing

import com.raweditor.app.model.EditParameters
import kotlin.math.*

/** 按最终构图计算暗角，颗粒以照片坐标为种子，在拖动、重复导出和行带间保持稳定。 */
class FilmEffects(p: EditParameters, private val width: Int, private val height: Int) {
    private val f = p.finish
    private val odd = p.crop.quarterTurns % 2 != 0
    private val rect = p.crop.rect
    private val rw = rect?.width ?: 1f
    private val rh = rect?.height ?: 1f
    private val cx = (rect?.left ?: 0f) + rw*.5f
    private val cy = (rect?.top ?: 0f) + rh*.5f
    private val mirrorX = (p.crop.quarterTurns == 1 || p.crop.quarterTurns == 2) xor p.crop.flipH
    private val mirrorY = (p.crop.quarterTurns >= 2) xor p.crop.flipV
    private val sx = (if (odd) rh else rw)*width
    private val sy = (if (odd) rw else rh)*height
    private val centerX = (if (odd) { if (mirrorY) 1f-cy else cy } else { if (mirrorX) 1f-cx else cx })*width
    private val centerY = (if (odd) { if (mirrorX) 1f-cx else cx } else { if (mirrorY) 1f-cy else cy })*height
    private val frequency = min(1f, 2200f / min(width,height)) / (1f+5f*f.grainSize)

    private fun noise(x: Int, y: Int): Float {
        var t = x*374761393 + y*668265263
        t = (t xor (t ushr 13))*1274126177
        return ((t xor (t ushr 16)) and 65535)/32768f-1f
    }

    private fun grain(x: Int, y: Int): Float {
        val u = x*frequency; val v = y*frequency
        val i = u.toInt(); val j = v.toInt()
        val a = u-i; val b = v-j
        val top = noise(i,j)*(1-a) + noise(i+1,j)*a
        val bottom = noise(i,j+1)*(1-a) + noise(i+1,j+1)*a
        return (top*(1-b) + bottom*b) / sqrt((1-2*a*(1-a))*(1-2*b*(1-b)))
    }

    fun apply(data: IntArray, offset: Int, first: Int, rows: Int) {
        var i = offset
        for (y in first until first+rows) {
            val dy = (y+.5f-centerY)*2/sy
            for (x in 0 until width) {
                if(f.calibrated){
                    val o=f.optics
                    val r=data[i].toFloat(); val g=data[i+1].toFloat(); val b=data[i+2].toFloat()
                    val neutral=min(r,min(g,b))
                    val red=r-neutral;val green=g-neutral;val blue=b-neutral
                    val a=red*o[1]*.5f;val d=green*o[3]*.5f;val e=blue*o[5]*.5f
                    val u=red*o[0]*.32f;val v=green*o[2]*.32f;val w=blue*o[4]*.32f
                    val xx=(2*x+1f-width)/width;val yy=(2*y+1f-height)/height
                    val rad=.5f*(xx*xx+yy*yy)
                    val gain=1f+o[9]*rad*(.45f+.75f*rad)
                    data[i]=((r+a-(d+e)*.5f-v+w)*gain).roundToInt().coerceIn(0,65535)
                    data[i+1]=((g+d-(a+e)*.5f-w+u)*gain).roundToInt().coerceIn(0,65535)
                    data[i+2]=((b+e-(a+d)*.5f-u+v)*gain).roundToInt().coerceIn(0,65535)
                }
                val dx = (x+.5f-centerX)*2/sx
                val t = ((dx*dx+dy*dy-.08f)/1.92f).coerceIn(0f,1f)
                val effect = f.vignette*t*t*(3-2*t)
                val l = (54*data[i]+183*data[i+1]+19*data[i+2])/(256f*65535f)
                val texture = if (f.grain==0f) 0f else grain(x,y)*f.grain*5500f*4*l*(1-l)
                for (c in i..i+2) {
                    val v = data[c]
                    val delta = if (effect < 0) effect*.8f*v else effect*.55f*(65535-v)
                    data[c] = (v+delta+texture).roundToInt().coerceIn(0,65535)
                }
                i += 3
            }
        }
    }
}
