package com.raweditor.app.model

data class Wheel(val hue: Float = 0f, val amount: Float = 0f, val light: Float = 0f)
data class Finish @JvmOverloads constructor(
    val sharp: Float = 0f, val luma: Float = 0f, val chroma: Float = 0f,
    val wheels: List<Wheel> = List(3) { Wheel() },
    val vignette: Float = 0f, val grain: Float = 0f, val grainSize: Float = .35f,
    val optics:List<Float> = List(10){0f}
) {
    val calibrated get()=optics.any{it!=0f}
    val effects get() = calibrated || vignette != 0f || grain != 0f
    val detail get() = optics[6]+optics[7]+optics[8]>0f || sharp != 0f || luma != 0f || chroma != 0f
    val grading get() = wheels.any { it.amount != 0f || it.light != 0f }
}
