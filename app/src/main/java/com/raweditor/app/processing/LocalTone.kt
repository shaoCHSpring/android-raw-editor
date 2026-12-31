package com.raweditor.app.processing

import com.raweditor.app.model.EditParameters
import kotlin.math.roundToInt

/** 从未调整的解码数据预取小型亮度/暗通道图，跨行带插值，避免导出时分块接缝。 */
class LocalTone private constructor(private val w: Int, private val h: Int, p: EditParameters) {
    private val clarity = p.clarity * .52f
    private val haze = p.dehaze * .32f
    private val step = (maxOf(w, h) / 384f).coerceAtLeast(1f)
    private val cols = (w / step).roundToInt().coerceAtLeast(1)
    private val rows = (h / step).roundToInt().coerceAtLeast(1)
    private val light = FloatArray(cols * rows)
    private val dark = FloatArray(cols * rows)

    companion object {
        fun build(w: Int, h: Int, p: EditParameters, read: (IntArray, Int) -> Unit): LocalTone? {
            if (p.clarity == 0f && p.dehaze == 0f) return null
            return LocalTone(w, h, p).apply {
                val line = IntArray(w * 3)
                for (y in 0 until rows) {
                    read(line, ((y + .5f) * h / rows).toInt().coerceAtMost(h - 1))
                    for (x in 0 until cols) {
                        val i = ((x + .5f) * w / cols).toInt().coerceAtMost(w - 1) * 3
                        val r = line[i]; val g = line[i + 1]; val b = line[i + 2]
                        light[y * cols + x] = (54*r + 183*g + 19*b) / (256f * 65535f)
                        dark[y * cols + x] = minOf(r,g,b) / 65535f
                    }
                }
                val temp = FloatArray(light.size)
                if (clarity != 0f) repeat(2) { filter(light, temp, 3, false) }
                if (haze != 0f) {
                    filter(dark, temp, 4, true)
                    repeat(2) { filter(dark, temp, 6, false) }
                }
            }
        }
    }

    private fun filter(map: FloatArray, temp: FloatArray, radius: Int, minimum: Boolean) {
        fun pass(src: FloatArray, dst: FloatArray, length: Int, stride: Int, count: Int, pitch: Int) {
            for (i in 0 until count) for (j in 0 until length) {
                val start = maxOf(0, j - radius)
                val end = minOf(length - 1, j + radius)
                var v = if (minimum) 1f else 0f
                for (k in start..end) {
                    val t = src[i * pitch + k * stride]
                    v = if (minimum) minOf(v, t) else v + t
                }
                dst[i * pitch + j * stride] = if (minimum) v else v / (end - start + 1)
            }
        }
        pass(map, temp, cols, 1, rows, cols)
        pass(temp, map, rows, cols, cols, 1)
    }

    private fun sample(map: FloatArray, x: Float, y: Float): Float {
        val i = y.toInt() * cols + x.toInt()
        val j = if (x.toInt() + 1 < cols) i + 1 else i
        val d = if (i + cols < map.size) cols else 0
        val fx = x - x.toInt()
        val a = map[i] + (map[j] - map[i]) * fx
        val b = map[i+d] + (map[j+d] - map[i+d]) * fx
        return a + (b - a) * (y - y.toInt())
    }

    fun apply(data: IntArray, offset: Int, first: Int, count: Int) {
        var i = offset
        for (y in first until first + count) {
            val gy = ((y + .5f) * rows / h - .5f).coerceIn(0f, rows - 1f)
            for (x in 0 until w) {
                val gx = ((x + .5f) * cols / w - .5f).coerceIn(0f, cols - 1f)
                val l = (54*data[i] + 183*data[i+1] + 19*data[i+2]) / (256f * 65535f)
                val detail = l - sample(light, gx, gy)
                val shift = clarity * detail / (1f + 10f * kotlin.math.abs(detail)) * (4f*l*(1f-l))
                val veil = haze * (.14f + sample(dark, gx, gy))
                for (c in i..i+2) {
                    val v = data[c] / 65535f
                    val corrected = v - veil * (1f-v) * v / (v + .15f)
                    data[c] = ((corrected + shift) * 65535f).roundToInt().coerceIn(0,65535)
                }
                i += 3
            }
        }
    }
}
