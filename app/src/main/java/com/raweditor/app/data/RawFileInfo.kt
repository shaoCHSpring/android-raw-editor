package com.raweditor.app.data

import kotlin.math.roundToInt

/** RAW 文件基础信息 */
data class RawFileInfo(
    val width: Int,
    val height: Int,
    /** libraw 的旋转标记 0..7 */
    val flip: Int,
    val iso: Int,
    /** 快门时间（毫秒） */
    val shutterMs: Int,
    /** 焦距（毫米 x10） */
    val focalLenMm10: Int,
    val colors: Int,
    val name: String,
    val path: String,
    /** 拍摄时间（epoch 毫秒，0=未知） */
    val capturedAt: Long = 0L,
    val aperture100: Int = 0,
    val shutterMicros: Int = 0,
    val make: String = "",
    val model: String = "",
    val lens: String = "",
) {
    val cameraName: String get() = if (model.startsWith(make,true)) model else (make+" "+model).trim()
    val equipmentLabel: String get() = listOf(cameraName,lens).filter{it.isNotBlank()}.joinToString(" · ")
    /** 快门显示文本，如 1/125s、2.5s */
    val shutterText: String
        get() = if (shutterMicros in 1..999999) "1/"+(1000000f/shutterMicros).roundToInt()+"s"
        else if (shutterMs <= 0) "—" else {
            val s = shutterMs / 1000.0
            if (s >= 1.0) "${s}s" else "1/${(1000.0 / shutterMs).roundToInt()}s"
        }

    /** 焦距显示文本，如 50mm */
    val focalText: String
        get() = if (focalLenMm10 <= 0) "—" else "${focalLenMm10 / 10f}mm"

    /**
     * 由 libraw flip 标记得到顺时针旋转角度（度）。
     * 只处理纯旋转（0/180/90CCW/90CW），镜像情况按无旋转处理。
     */
    val rotationDegrees: Int
        get() = when (flip) {
            3 -> 180
            5 -> 270  // libraw flip=5：需逆时针旋转 90°
            6 -> 90   // libraw flip=6：需顺时针旋转 90°
            else -> 0
        }
}
