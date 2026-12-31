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
 * 预览和导出共用行处理器。阴影按亮度同比例调整 RGB，避免把黑色抬成灰色。
 */
object ToneProcessor {

    /** 对 16bit 交织 RGB 数据（0..65535）应用色调参数，返回新数组 */
    suspend fun apply(src: IntArray, width: Int, height: Int, p: EditParameters): IntArray {
        val tone = prepare(p) ?: return src
        return src.copyOf().also { processRows(it, width, height, tone, p, src) }
    }

    suspend fun applyInPlace(src: IntArray, width: Int, height: Int, p: EditParameters) {
        val tone = prepare(p) ?: return
        processRows(src, width, height, tone, p, if (p.finish.detail) src.copyOf() else src)
    }

    private suspend fun processRows(src: IntArray, width: Int, height: Int, tone: RowTone, p: EditParameters, original: IntArray) = coroutineScope {
        val local = kotlinx.coroutines.withContext(Dispatchers.Default) {
            LocalTone.build(width, height, p) { row, y ->
                src.copyInto(row, 0, y * width * 3, (y + 1) * width * 3)
            }
        }
        val masks = kotlinx.coroutines.withContext(Dispatchers.Default) { MaskProcessor.build(p,width,height) }
        val effects = if (p.finish.effects) FilmEffects(p,width,height) else null
        splitRows(height).map { (from, to) ->
            launch(Dispatchers.Default) {
                if (p.finish.detail) DetailFilter.render(original, from, src, from*width*3, width, to-from, height, p.finish)
                masks?.apply(src, from * width * 3, from, to - from)
                local?.apply(src, from * width * 3, from, to - from)
                tone.apply(src, from * width * 3, (to - from) * width)
                effects?.apply(src, from*width*3, from, to-from)
            }
        }.joinAll()
    }

    class RowTone(
        private val shadows: FloatArray?,
        private val lut: IntArray?,
        private val contrastDelta: IntArray?,
        private val vibrance: Float,
        private val saturation: Float,
        private val mixer: ColorMixer?,
        private val grading: Grading?,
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
            if (shadows != null) {
                var i = offset
                val end = offset + pixels * 3
                while (i < end) {
                    val r = row[i]
                    val g = row[i + 1]
                    val b = row[i + 2]
                    val y = (54 * r + 183 * g + 19 * b) ushr 8
                    if (y < shadows.size) {
                        val gain = minOf(shadows[y], 65535f / maxOf(1, r, g, b))
                        row[i] = (r * gain).roundToInt()
                        row[i + 1] = (g * gain).roundToInt()
                        row[i + 2] = (b * gain).roundToInt()
                    }
                    i += 3
                }
            }
            if (contrastDelta != null) {
                var i = offset
                val end = offset + pixels * 3
                while (i < end) {
                    val r = row[i]
                    val g = row[i + 1]
                    val b = row[i + 2]
                    val y = (54 * r + 183 * g + 19 * b + 128) ushr 8
                    val delta = contrastDelta[y]
                    // 三通道等量移动，保留通道差。最多使用一半余量，避免某个通道先溢出。
                    val shift = if (delta > 0) minOf(delta, (65535 - maxOf(r, g, b)) / 2)
                        else maxOf(delta, -(minOf(r, g, b) / 2))
                    row[i] = r + shift
                    row[i + 1] = g + shift
                    row[i + 2] = b + shift
                    i += 3
                }
            }
            grading?.apply(row, offset, pixels)
            mixer?.apply(row, offset, pixels)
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
        val lut = if (p.exposure != 0f || p.highlights != 0f ||
            p.whites != 0f || p.blacks != 0f || !p.isDefaultCurve) buildLut(p) else null
        // 黑点固定，至 50% 亮度平滑衰减到单位增益，斜率也回到零。
        val shadows = if (p.shadows == 0f) null else FloatArray(32768) { i ->
            val weight = 1.0 - i / 32768.0
            2.0.pow(p.shadows * 1.35 * weight * weight).toFloat()
        }
        return RowTone(shadows, lut, contrastTable(p.contrast), p.vibrance, p.saturation,
            if (p.hsl == EditParameters.neutralHsl) null else ColorMixer(p.hsl),
            if (p.finish.grading) Grading(p.finish.wheels) else null)
    }

    /** 中灰固定，黑白两端斜率回到 1。滑杆中段变化更细，正负方向对称。 */
    private fun contrastTable(value: Float): IntArray? {
        if (value == 0f) return null
        val c = value.coerceIn(-1f, 1f).toDouble()
        val strength = 0.70 * c * (0.65 + 0.35 * abs(c))
        return IntArray(65536) { i ->
            val x = i / 65535.0
            val weight = 4.0 * x * (1.0 - x)
            (strength * (i - 32767.5) * weight * weight).roundToInt()
        }
    }

    // ---------------- LUT ----------------

    private fun buildLut(p: EditParameters): IntArray {
        val curve = buildCurveLut(p.curvePoints)
        val lut = IntArray(65536)

        val exposureGain = 2.0.pow(p.exposure.toDouble())
        // 正值提亮高光、负值压暗（手机修图习惯）
        val hlPow = 2.0.pow((-p.highlights * 0.9).toDouble())
        // 白色点↑提亮、黑色点↑压暗
        val wbPow = 2.0.pow(((p.blacks - p.whites) * 0.6).toDouble())

        for (i in 0 until 65536) {
            var v = i / 65535.0 * exposureGain
            // 只在高光参数非零时改变上半段；中性时保持恒等映射。
            if (p.highlights != 0f && v > 0.5) {
                val hi = 0.5 + (v - 0.5).pow(hlPow)
                v += smoothstep(0.5, 0.55, v) * (hi - v)
            }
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
    internal fun buildCurveLut(points: List<CurvePoint>): FloatArray {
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
