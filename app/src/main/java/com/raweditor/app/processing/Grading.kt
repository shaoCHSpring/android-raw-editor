package com.raweditor.app.processing

import com.raweditor.app.model.Wheel
import kotlin.math.*

/** 三段权重随亮度平滑过渡，黑白端点不染色。 */
class Grading(wheels: List<Wheel>) {
    private val delta = Array(3) { FloatArray(65536) }
    init {
        wheels.forEachIndexed { zone, wheel ->
            val angle = 2.0*PI*wheel.hue
            val rgb = FloatArray(3) { cos(angle-2*PI*it/3).toFloat() }
            val y = .2126f*rgb[0]+.7152f*rgb[1]+.0722f*rgb[2]
            for (i in 0..65535) {
                val l = i/65535f
                val t = (1f-abs(2*l-zone)).coerceIn(0f,1f)
                val weight = t*t*(3-2*t)*4*l*(1-l)*65535f
                for (c in 0..2) delta[c][i] += weight*(.16f*wheel.light+.14f*wheel.amount*(rgb[c]-y))
            }
        }
    }
    fun apply(row: IntArray, offset: Int, pixels: Int) {
        for (i in offset until offset+pixels*3 step 3) {
            val y = (54*row[i]+183*row[i+1]+19*row[i+2]) ushr 8
            for (c in 0..2) row[i+c] = (row[i+c]+delta[c][y]).roundToInt().coerceIn(0,65535)
        }
    }
}
