package com.raweditor.app.model

import kotlin.math.abs
import kotlin.math.pow

data class HslBand(val hue: Float = 0f, val saturation: Float = 0f, val lightness: Float = 0f)

enum class HueRange(val label: String, val degrees: Int) {
    Red("红", 0), Orange("橙", 30), Yellow("黄", 60), Green("绿", 120),
    Aqua("青", 180), Blue("蓝", 240), Purple("紫", 275), Magenta("洋红", 320)
}

/** 曲线控制点（归一化坐标 0..1） */
data class CurvePoint(val x: Float, val y: Float)

/** 裁剪宽高比 */
enum class CropAspect(val label: String, val ratio: Float?) {
    Free("自由", null),
    Square("1:1", 1f),
    Ratio4_3("4:3", 4f / 3f),
    Ratio3_2("3:2", 3f / 2f),
    Ratio16_9("16:9", 16f / 9f),
    Ratio9_16("9:16", 9f / 16f),
    Ratio3_4("3:4", 3f / 4f),
    Ratio2_3("2:3", 2f / 3f),
}

/** 裁剪状态 */
data class CropState @JvmOverloads constructor(
    /** 顺时针 90° 旋转次数 0..3（在裁剪之外叠加） */
    val quarterTurns: Int = 0,
    val flipH: Boolean = false,
    val flipV: Boolean = false,
    /** 裁剪区域，相对原图坐标（0..1）；null 表示不裁剪 */
    val rect: CropRect? = null,
    val aspect: CropAspect = CropAspect.Free,
    val angle: Float = 0f, val horizontal: Float = 0f, val vertical: Float = 0f,
    val distortion: Float = 0f,
) {
    fun fit(mode: CropAspect, width: Int, height: Int): CropRect? {
        val desired = mode.ratio ?: return rect
        val oriented = if (quarterTurns % 2 == 0) width.toFloat()/height else height.toFloat()/width
        val ratio = desired/oriented
        val w = minOf(1f,ratio)
        val h = minOf(1f,1f/ratio)
        return CropRect((1-w)/2,(1-h)/2,(1+w)/2,(1+h)/2)
    }

    fun rotateClockwise(): CropState {
        val rotated = rect?.let { CropRect(1-it.bottom,it.left,1-it.top,it.right) }
        val mode = when(aspect) {
            CropAspect.Ratio4_3 -> CropAspect.Ratio3_4
            CropAspect.Ratio3_4 -> CropAspect.Ratio4_3
            CropAspect.Ratio3_2 -> CropAspect.Ratio2_3
            CropAspect.Ratio2_3 -> CropAspect.Ratio3_2
            CropAspect.Ratio16_9 -> CropAspect.Ratio9_16
            CropAspect.Ratio9_16 -> CropAspect.Ratio16_9
            else -> aspect
        }
        return copy(quarterTurns=(quarterTurns+1)%4,flipH=flipV,flipV=flipH,rect=rotated,aspect=mode,
            horizontal = -vertical, vertical = horizontal)
    }

    val warped get() = angle != 0f || horizontal != 0f || vertical != 0f

    val isDefault: Boolean
        get() = quarterTurns == 0 && !flipH && !flipV && rect == null && !warped && distortion==0f
}

/** 归一化裁剪矩形（left/top/right/bottom，0..1） */
data class CropRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = right - left
    val height: Float get() = bottom - top
    val aspect: Float get() = width / height
}

/**
 * 全部编辑参数。
 * temperature/tint 是相对相机白平衡的偏移（-1..1），会触发 native 重新解码；
 * 其余为色调参数，在 Kotlin 端 16bit 数据上处理。
 */
data class EditParameters(
    val exposure: Float = 0f,       // 曝光 EV
    val contrast: Float = 0f,       // -1..1
    val highlights: Float = 0f,     // -1..1
    val shadows: Float = 0f,        // -1..1
    val whites: Float = 0f,         // -1..1
    val blacks: Float = 0f,         // -1..1
    val temperature: Float = 0f,    // -1..1，0=原图白平衡
    val tint: Float = 0f,           // -1..1
    val vibrance: Float = 0f,       // -1..1
    val saturation: Float = 0f,     // -1..1
    val highlightRecovery: Int = 2, // libraw 高光恢复模式 0..9
    val curvePoints: List<CurvePoint> = defaultCurvePoints,
    val crop: CropState = CropState(),
    val clarity: Float = 0f,
    val dehaze: Float = 0f,
    val hsl: List<HslBand> = neutralHsl,
    val masks: List<LocalMask> = emptyList(),
    val finish: Finish = Finish(),
) {
    companion object {
        val neutralHsl = HueRange.entries.map { HslBand() }
        val defaultCurvePoints = listOf(CurvePoint(0f, 0f), CurvePoint(1f, 1f))

        /** 白平衡滑杆手感曲线：中段按 45% 斜率响应（不灵敏），两端逐渐加速到全幅 */
        fun easeWb(v: Float): Float = abs(v) * (0.45f + 0.55f * abs(v))
    }

    /** 是否需要重跑 native 解码（只影响白平衡/高光恢复） */
    fun needsReDecode(other: EditParameters): Boolean =
        temperature != other.temperature ||
            tint != other.tint ||
            highlightRecovery != other.highlightRecovery

    /** 色温/色调是否处于中性区（近似 0 时直接用相机白平衡，保证"拉回即复原"） */
    val isWbNeutral: Boolean
        get() = abs(temperature) < 0.02f && abs(tint) < 0.02f

    /** 色调参数是否全部为默认（可跳过处理） */
    val isToneNeutral: Boolean
        get() = exposure == 0f && contrast == 0f && highlights == 0f && shadows == 0f &&
            whites == 0f && blacks == 0f && vibrance == 0f && saturation == 0f &&
            clarity == 0f && dehaze == 0f && hsl == neutralHsl && isDefaultCurve && masks.none { it.adjusted } && !finish.detail && !finish.grading && !finish.effects

    val isDefaultCurve: Boolean
        get() = curvePoints.size == 2 &&
            curvePoints[0] == CurvePoint(0f, 0f) &&
            curvePoints[1] == CurvePoint(1f, 1f)

    /** 色温偏移 → 目标开尔文色温（正值 = 更暖；前段平缓、越往两头越有力，对齐 Lightroom 手感） */
    fun temperatureKelvin(): Float {
        val e = easeWb(temperature)
        return if (temperature >= 0f) {
            5500f * (1f - e * 0.40f)
        } else {
            5500f * (1f + e * 0.60f)
        }
    }
}
