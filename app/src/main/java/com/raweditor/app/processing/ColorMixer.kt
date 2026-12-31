package com.raweditor.app.processing

import com.raweditor.app.model.HslBand
import com.raweditor.app.model.HueRange
import kotlin.math.abs
import kotlin.math.roundToInt

/** 相邻色相中心间平滑插值，洋红与红色首尾相连。每 0.25° 采样一次。 */
class ColorMixer(bands: List<HslBand>) {
    private val hue = FloatArray(1441)
    private val saturation = FloatArray(1441)
    private val lightness = FloatArray(1441)

    init {
        val ranges = HueRange.entries
        for (i in ranges.indices) {
            val next = (i + 1) % ranges.size
            val from = ranges[i].degrees * 4
            val to = if (next == 0) 1440 else ranges[next].degrees * 4
            val a = bands[i]
            val b = bands[next]
            for (j in from..to) {
                val t = (j - from).toFloat() / (to - from)
                val w = t*t*(3f - 2f*t)
                hue[j] = a.hue + w*(b.hue - a.hue)
                saturation[j] = a.saturation + w*(b.saturation - a.saturation)
                lightness[j] = a.lightness + w*(b.lightness - a.lightness)
            }
        }
    }

    internal fun samples()=IntArray(1441){i->
        fun encode(n:Float)=((n*127).roundToInt()+128).coerceIn(0,255)
        (255 shl 24) or (encode(hue[i]) shl 16) or (encode(saturation[i]) shl 8) or encode(lightness[i])
    }

    fun apply(rgb: IntArray, offset: Int, pixels: Int) {
        for (i in offset until offset + pixels*3 step 3) {
            val r = rgb[i]; val g = rgb[i+1]; val b = rgb[i+2]
            val high = maxOf(r,g,b)
            val low = minOf(r,g,b)
            val delta = (high - low).toFloat()
            if (delta == 0f) continue
            var h = when (high) {
                r -> (g-b)/delta
                g -> 2f + (b-r)/delta
                else -> 4f + (r-g)/delta
            }
            if (h < 0f) h += 6f
            val pos = h * 240f
            val k = pos.toInt().coerceAtMost(1439)
            val f = pos - k
            val dh = hue[k] + f*(hue[k+1]-hue[k])
            val ds = saturation[k] + f*(saturation[k+1]-saturation[k])
            val dl = lightness[k] + f*(lightness[k+1]-lightness[k])
            if (dh == 0f && ds == 0f && dl == 0f) continue
            val l = (high+low)/131070f
            val s = (delta / minOf(high+low,131070-high-low)).coerceIn(0f,1f)
            // 保护低色度区域，避免灰墙、暗部和高光的色噪被放大。
            val mask = (delta / 5200f).coerceAtMost(1f)
            val newL = l + dl * mask * l*(1f-l)*.95f
            val newS = if (ds < 0f) s*(1f+ds) else s+ds*s*(1f-s)*1.6f
            h += dh * .5f
            if (h < 0f) h += 6f
            if (h >= 6f) h -= 6f
            val c = (1f-abs(2f*newL-1f))*newS.coerceIn(0f,1f)
            val m = newL - c*.5f
            val mid = c*(1f-abs(h%2f-1f))
            val top = ((m+c)*65535f).roundToInt().coerceIn(0,65535)
            val bottom = (m*65535f).roundToInt().coerceIn(0,65535)
            val middle = ((m+mid)*65535f).roundToInt().coerceIn(0,65535)
            when (h.toInt()) {
                0 -> { rgb[i]=top; rgb[i+1]=middle; rgb[i+2]=bottom }
                1 -> { rgb[i]=middle; rgb[i+1]=top; rgb[i+2]=bottom }
                2 -> { rgb[i]=bottom; rgb[i+1]=top; rgb[i+2]=middle }
                3 -> { rgb[i]=bottom; rgb[i+1]=middle; rgb[i+2]=top }
                4 -> { rgb[i]=middle; rgb[i+1]=bottom; rgb[i+2]=top }
                else -> { rgb[i]=top; rgb[i+1]=bottom; rgb[i+2]=middle }
            }
        }
    }
}
