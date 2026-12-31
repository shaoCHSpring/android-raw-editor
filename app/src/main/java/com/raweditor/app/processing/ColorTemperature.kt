package com.raweditor.app.processing

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow

/**
 * 色温/色调 → RGB 白平衡增益。
 * 基于 Tanner Helland 的色温近似算法（g 归一化为 1）。
 */
object ColorTemperature {

    /** 开尔文色温 → 归一化 RGB 增益 */
    fun kelvinToRgb(kelvin: Float): FloatArray {
        val t = kelvin.coerceIn(1000f, 40000f) / 100f
        val r: Float = if (t <= 66f) {
            255f
        } else {
            (329.698727446 * (t - 60.0).pow(-0.1332047592)).toFloat()
        }
        val g: Float = if (t <= 66f) {
            (99.4708025861 * ln(t.toDouble()) - 161.1195681661).toFloat()
        } else {
            (288.1221695283 * (t - 60.0).pow(-0.0755148492)).toFloat()
        }
        val b: Float = when {
            t >= 66f -> 255f
            t <= 19f -> 0f
            else -> (138.5177312231 * ln((t - 10.0).toDouble()) - 305.0447927307).toFloat()
        }
        val max = maxOf(r, g, b, 1f)
        return floatArrayOf((r / max).coerceIn(0f, 1f), (g / max).coerceIn(0f, 1f), (b / max).coerceIn(0f, 1f))
    }

    /**
     * 色温偏移(-1..1) → 目标开尔文（0 = 5500K，正值更暖/低开尔文，对齐 Lightroom）；
     * 前段平缓、两端加速（easeWb），幅度温和。
     */
    private fun kelvinFor(temperature: Float): Float {
        val e = easeWb(temperature)
        return if (temperature >= 0f) {
            (5500f * (1f - e * 0.40f)).coerceAtLeast(2000f)
        } else {
            (5500f * (1f + e * 0.60f)).coerceAtMost(12000f)
        }
    }

    /** 白平衡滑杆手感曲线：中段按 45% 斜率响应（不灵敏），两端逐渐加速到全幅 */
    private fun easeWb(v: Float): Float = abs(v) * (0.45f + 0.55f * abs(v))

    /** 色调偏移(-1..1) → 带符号的缓动值（前段平缓，对齐 Lightroom） */
    private fun easeTint(t: Float): Float = t * (0.45f + 0.55f * abs(t))

    fun gainsFor(temperature: Float, tint: Float): FloatArray {
        // 正值 = 更暖（低开尔文），对齐 Lightroom
        val kelvin = kelvinFor(temperature)
        val (r, g, b) = kelvinToRgb(kelvin)
        // 正值 = 偏品红，负值 = 偏绿（对齐 Lightroom，系数温和）
        val et = easeTint(tint)
        val gTint = 2f.pow(-et * 0.2f)
        val rbTint = 2f.pow(et * 0.1f)
        return floatArrayOf(r * rbTint, g * gTint, b * rbTint)
    }

    /**
     * 相对白平衡增益：以 5500K 为基准，返回相对原值的比例。
     * 温度=0、色调=0 时恒为 (1,1,1)——叠加在相机白平衡上时不会跳变。
     */
    fun relativeGains(temperature: Float, tint: Float): FloatArray {
        val base = kelvinToRgb(5500f)
        // 正值 = 更暖（低开尔文），对齐 Lightroom
        val kelvin = kelvinFor(temperature)
        val (r, g, b) = kelvinToRgb(kelvin)
        // 正值 = 偏品红，负值 = 偏绿（对齐 Lightroom，系数温和）
        val et = easeTint(tint)
        val gTint = 2f.pow(-et * 0.2f)
        val rbTint = 2f.pow(et * 0.1f)
        return floatArrayOf(
            (r / base[0]) * rbTint,
            (g / base[1]) * gTint,
            (b / base[2]) * rbTint,
        )
    }

    /** 根据相机白平衡预览估算校正量。用对数通道比消去曝光，近似补偿显示伽马。 */
    fun neutralize(r: Float, g: Float, b: Float): Pair<Float, Float>? {
        if (minOf(r,g,b) < 14f || maxOf(r,g,b) > 245f) return null
        val red = 1.8f * ln(g / r)
        val blue = 1.8f * ln(g / b)
        var best = Float.MAX_VALUE
        var result = 0f to 0f
        for (i in -100..100) {
            val temp = i / 100f
            val gains = relativeGains(temp, 0f)
            val dr = red - ln(gains[0] / gains[1])
            val db = blue - ln(gains[2] / gains[1])
            val amplitude = .3f * ln(2f)
            val move = ((dr + db) / 2f).coerceIn(-amplitude, amplitude)
            val error = (dr-move)*(dr-move) + (db-move)*(db-move)
            if (error < best) {
                best = error
                val value = move / amplitude
                val tint = (kotlin.math.sqrt(.45f*.45f + 2.2f*abs(value)) - .45f) / 1.1f
                result = temp to (kotlin.math.sign(value) * tint.coerceIn(0f,1f))
            }
        }
        return result
    }

    /** 相机实际增益已按同一尺度归一化。G1 和 G2 同步调节，保留原始比例。 */
    fun cameraGains(base: FloatArray, temperature: Float, tint: Float): FloatArray {
        val rel = relativeGains(temperature, tint)
        return floatArrayOf(base[0] * rel[0], base[1] * rel[1], base[2] * rel[2], base[3] * rel[1])
    }
}
