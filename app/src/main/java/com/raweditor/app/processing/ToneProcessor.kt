package com.raweditor.app.processing

import com.raweditor.app.model.CurvePoint
import com.raweditor.app.model.EditParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * 16bit 色调处理管线。
 *
 * 处理顺序（类似 Lightroom）：
 * 白平衡(在 native 完成) → 曝光 → 对比度 → 高光/阴影 → 白色/黑色 → 色调曲线 → 自然饱和度/饱和度。
 *
 * 前六步合成一条 65536 项 LUT，单通道查表，速度快；
 * 饱和度需要逐像素计算，单独做第二趟。
 */
object ToneProcessor {

    /** 对 16bit 交织 RGB 数据（0..65535）应用色调参数，返回新数组 */
    suspend fun apply(src: IntArray, width: Int, height: Int, p: EditParameters): IntArray {
        if (p.isToneNeutral) return src
        val lut = buildLut(p)
        var buf = applyLutParallel(src, width, height, lut)
        if (p.vibrance != 0f || p.saturation != 0f) {
            buf = applySaturationParallel(buf, width, height, p.vibrance, p.saturation)
        }
        return buf
    }

    /**
     * 就地应用色调参数（导出大图用，省去一份全尺寸副本的内存）。
     * LUT 与饱和度都是逐像素独立运算，原地写回安全。
     */
    suspend fun applyInPlace(src: IntArray, width: Int, height: Int, p: EditParameters) {
        if (p.isToneNeutral) return
        val lut = buildLut(p)
        applyLutInPlace(src, width, height, lut)
        if (p.vibrance != 0f || p.saturation != 0f) {
            applySaturationInPlace(src, width, height, p.vibrance, p.saturation)
        }
    }

    /**
     * 行级色调处理器：导出时与 processRows 配合，逐行带处理，
     * 避免整幅 16bit 数组驻留内存。
     * prepare() 返回 null 表示参数完全中性，无需任何处理。
     */
    class RowTone(
        private val lut: IntArray?,
        private val vibrance: Float,
        private val saturation: Float,
    ) {
        fun apply(row: IntArray, offset: Int, pixels: Int) {
            if (lut != null) {
                var i = offset
                val end = offset + pixels * 3
                while (i < end) {
                    row[i] = lut[row[i]]
                    i++
                }
            }
            if (vibrance != 0f || saturation != 0f) {
                var i = offset
                val end = offset + pixels * 3
                while (i < end) {
                    val r = row[i] / 65535f
                    val g = row[i + 1] / 65535f
                    val b = row[i + 2] / 65535f
                    val mx = maxOf(r, g, b)
                    val mn = minOf(r, g, b)
                    val s = if (mx > 0f) (mx - mn) / mx else 0f
                    val factor = (1f + vibrance * (1f - s)) * (1f + saturation)
                    if (factor != 1f) {
                        val avg = (r + g + b) / 3f
                        val rr = r + (r - avg) * factor
                        val gg = g + (g - avg) * factor
                        val bb = b + (b - avg) * factor
                        row[i] = (rr * 65535f).roundToInt().coerceIn(0, 65535)
                        row[i + 1] = (gg * 65535f).roundToInt().coerceIn(0, 65535)
                        row[i + 2] = (bb * 65535f).roundToInt().coerceIn(0, 65535)
                    }
                    i += 3
                }
            }
        }
    }

    /** 为给定参数准备行级处理器（isToneNeutral 时返回 null）。 */
    suspend fun prepare(p: EditParameters): RowTone? {
        if (p.isToneNeutral) return null
        val lut = buildLut(p)
        if (p.vibrance == 0f && p.saturation == 0f) {
            return RowTone(lut, 0f, 0f)
        }
        return RowTone(lut, p.vibrance, p.saturation)
    }

    // ---------------- LUT ----------------

    private fun buildLut(p: EditParameters): IntArray {
        val curve = buildCurveLut(p.curvePoints)
        val lut = IntArray(65536)

        val exposureGain = 2.0.pow(p.exposure.toDouble())
        val contrastFactor = if (p.contrast >= 0f) {
            1.0 + p.contrast * 1.5
        } else {
            1.0 / (1.0 - p.contrast * 1.5)
        }
        // 正值提亮高光、负值压暗（手机修图习惯）
        val hlPow = 2.0.pow((-p.highlights * 0.9).toDouble())
        val shPow = 2.0.pow((p.shadows * 0.9).toDouble())
        // 白色点↑提亮、黑色点↑压暗
        val wbPow = 2.0.pow(((p.blacks - p.whites) * 0.6).toDouble())

        for (i in 0 until 65536) {
            var v = i / 65535.0 * exposureGain
            v = 0.5 + (v - 0.5) * contrastFactor
            // 高光/阴影分段处理，中点附近平滑过渡
            val tHi = smoothstep(0.45, 0.55, v)
            val vHi = 0.5 + (v - 0.5).coerceAtLeast(0.0).pow(hlPow)
            val vLo = 0.5 - (0.5 - v).coerceAtLeast(0.0).pow(shPow)
            v = (1.0 - tHi) * vLo + tHi * vHi
            // 白色/黑色点
            v = v.coerceIn(0.0, 1.0).pow(wbPow)
            // 色调曲线
            v = curve[(v * 65535.0).toInt().coerceIn(0, 65535)].toDouble()
            lut[i] = (v * 65535.0).roundToInt().coerceIn(0, 65535)
        }
        return lut
    }

    private fun smoothstep(edge0: Double, edge1: Double, x: Double): Double {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0.0, 1.0)
        return t * t * (3.0 - 2.0 * t)
    }

    /**
     * 由曲线控制点生成 65536 项曲线 LUT。
     * 使用 Fritsch–Carlson 单调三次 Hermite 插值，保证结果单调（不会产生异常色阶）。
     */
    private fun buildCurveLut(points: List<CurvePoint>): FloatArray {
        val sorted = (points + listOf(CurvePoint(0f, 0f), CurvePoint(1f, 1f)))
            .map { CurvePoint(it.x.coerceIn(0f, 1f), it.y.coerceIn(0f, 1f)) }
            .sortedBy { it.x }
        val xs = mutableListOf<Float>()
        val ys = mutableListOf<Float>()
        for (p in sorted) {
            if (xs.isEmpty() || p.x - xs.last() > 0.0005f) {
                xs += p.x
                ys += p.y
            } else {
                ys[ys.lastIndex] = p.y
            }
        }
        if (xs.first() > 0f) {
            xs.add(0, 0f)
            ys.add(0, 0f)
        }
        if (xs.last() < 1f) {
            xs.add(1f)
            ys.add(1f)
        }
        val n = xs.size

        // 分段斜率（Fritsch–Carlson）
        val d = FloatArray(n)
        for (i in 1 until n - 1) {
            val s1 = (ys[i] - ys[i - 1]) / (xs[i] - xs[i - 1])
            val s2 = (ys[i + 1] - ys[i]) / (xs[i + 1] - xs[i])
            d[i] = if (s1 * s2 <= 0f) 0f else {
                val m = 3f * min(abs(s1), abs(s2))
                ((s1 + s2) / 2f).coerceIn(-m, m)
            }
        }
        d[0] = (ys[1] - ys[0]) / (xs[1] - xs[0])
        d[n - 1] = (ys[n - 1] - ys[n - 2]) / (xs[n - 1] - xs[n - 2])

        val lut = FloatArray(65536)
        var seg = 0
        for (i in 0 until 65536) {
            val t = i / 65535f
            while (seg < n - 2 && t > xs[seg + 1]) seg++
            val h = xs[seg + 1] - xs[seg]
            val s = ((t - xs[seg]) / h).coerceIn(0f, 1f)
            val y0 = ys[seg]
            val y1 = ys[seg + 1]
            val m0 = d[seg] * h
            val m1 = d[seg + 1] * h
            val s2 = s * s
            val s3 = s2 * s
            val v = y0 * (2 * s3 - 3 * s2 + 1) + m0 * (s3 - 2 * s2 + s) +
                y1 * (-2 * s3 + 3 * s2) + m1 * (s3 - s2)
            lut[i] = v.coerceIn(0f, 1f)
        }
        return lut
    }

    /** 采样曲线（用于曲线编辑器绘制），返回 count 个 0..1 输出值 */
    fun sampleCurve(points: List<CurvePoint>, count: Int = 128): FloatArray {
        val lut = buildCurveLut(points)
        val step = 65536f / count
        return FloatArray(count) { i -> lut[(i * step).toInt().coerceIn(0, 65535)] }
    }

    // ---------------- 并行执行 ----------------

    private suspend fun applyLutParallel(
        src: IntArray,
        width: Int,
        height: Int,
        lut: IntArray,
    ): IntArray = coroutineScope {
        val dst = IntArray(src.size)
        val rowBytes = width * 3
        val jobs = splitRows(height).map { (from, to) ->
            launch(Dispatchers.Default) {
                val start = from * rowBytes
                val end = to * rowBytes
                for (i in start until end) dst[i] = lut[src[i]]
            }
        }
        jobs.joinAll()
        dst
    }

    private suspend fun applyLutInPlace(
        src: IntArray,
        width: Int,
        height: Int,
        lut: IntArray,
    ) = coroutineScope {
        val rowBytes = width * 3
        val jobs = splitRows(height).map { (from, to) ->
            launch(Dispatchers.Default) {
                val start = from * rowBytes
                val end = to * rowBytes
                for (i in start until end) src[i] = lut[src[i]]
            }
        }
        jobs.joinAll()
    }

    private suspend fun applySaturationParallel(
        src: IntArray,
        width: Int,
        height: Int,
        vibrance: Float,
        saturation: Float,
    ): IntArray = coroutineScope {
        val dst = IntArray(src.size)
        val jobs = splitRows(height).map { (from, to) ->
            launch(Dispatchers.Default) {
                val start = from * width * 3
                val end = to * width * 3
                var i = start
                while (i < end) {
                    val r = src[i] / 65535f
                    val g = src[i + 1] / 65535f
                    val b = src[i + 2] / 65535f
                    val mx = maxOf(r, g, b)
                    val mn = minOf(r, g, b)
                    val s = if (mx > 0f) (mx - mn) / mx else 0f
                    // 自然饱和度：对低饱和度像素作用更强
                    val factor = (1f + vibrance * (1f - s)) * (1f + saturation)
                    if (factor != 1f) {
                        val avg = (r + g + b) / 3f
                        val rr = r + (r - avg) * factor
                        val gg = g + (g - avg) * factor
                        val bb = b + (b - avg) * factor
                        dst[i] = (rr * 65535f).roundToInt().coerceIn(0, 65535)
                        dst[i + 1] = (gg * 65535f).roundToInt().coerceIn(0, 65535)
                        dst[i + 2] = (bb * 65535f).roundToInt().coerceIn(0, 65535)
                    } else {
                        dst[i] = src[i]
                        dst[i + 1] = src[i + 1]
                        dst[i + 2] = src[i + 2]
                    }
                    i += 3
                }
            }
        }
        jobs.joinAll()
        dst
    }

    private suspend fun applySaturationInPlace(
        src: IntArray,
        width: Int,
        height: Int,
        vibrance: Float,
        saturation: Float,
    ) = coroutineScope {
        val jobs = splitRows(height).map { (from, to) ->
            launch(Dispatchers.Default) {
                val start = from * width * 3
                val end = to * width * 3
                var i = start
                while (i < end) {
                    val r = src[i] / 65535f
                    val g = src[i + 1] / 65535f
                    val b = src[i + 2] / 65535f
                    val mx = maxOf(r, g, b)
                    val mn = minOf(r, g, b)
                    val s = if (mx > 0f) (mx - mn) / mx else 0f
                    // 自然饱和度：对低饱和度像素作用更强
                    val factor = (1f + vibrance * (1f - s)) * (1f + saturation)
                    if (factor != 1f) {
                        val avg = (r + g + b) / 3f
                        val rr = r + (r - avg) * factor
                        val gg = g + (g - avg) * factor
                        val bb = b + (b - avg) * factor
                        src[i] = (rr * 65535f).roundToInt().coerceIn(0, 65535)
                        src[i + 1] = (gg * 65535f).roundToInt().coerceIn(0, 65535)
                        src[i + 2] = (bb * 65535f).roundToInt().coerceIn(0, 65535)
                    }
                    i += 3
                }
            }
        }
        jobs.joinAll()
    }

    /** 把高度按 CPU 核数切成若干行区间 */
    private fun splitRows(height: Int): List<Pair<Int, Int>> {
        val n = (Runtime.getRuntime().availableProcessors() * 2).coerceIn(1, height)
        val step = height / n
        return buildList {
            for (c in 0 until n) {
                val from = c * step
                val to = if (c == n - 1) height else from + step
                if (to > from) add(from to to)
            }
        }
    }
}
