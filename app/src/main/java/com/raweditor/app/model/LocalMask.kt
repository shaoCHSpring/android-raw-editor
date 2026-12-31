package com.raweditor.app.model

enum class MaskKind(val label: String, val hint: String) {
    Linear("线性渐变", "从效果最强处拖向消失处"),
    Radial("径向渐变", "从中心拖到椭圆边缘，重新拖动可改范围"),
    Brush("画笔", "在照片上涂抹，可连续画多笔"),
    Color("颜色范围", "轻点照片取色，用容差控制选区"),
    Luma("亮度范围", "轻点照片取样，或调整目标亮度与容差")
}

data class StrokePoint(val x: Float, val y: Float)
data class BrushStroke(val radius: Float, val erase: Boolean, val points: List<StrokePoint>)

// 坐标始终相对未裁剪、已按相机方向解码的整张图。
enum class Combine(val label:String) {
    Independent("独立"), Add("相加"), Subtract("相减"), Intersect("相交");
    fun merge(a:Float,b:Float) = when(this) {
        Independent -> a
        Add -> maxOf(a,b)
        Subtract -> a*(1f-b)
        Intersect -> a*b
    }
}
data class LocalMask @JvmOverloads constructor(
    val kind: MaskKind,
    val x: Float = .5f, val y: Float = .5f,
    val endX: Float = .8f, val endY: Float = .8f,
    val feather: Float = .55f, val tolerance: Float = .22f,
    val target: Float = .5f, val color: Int = 0x808080,
    val invert: Boolean = false,
    val exposure: Float = 0f, val contrast: Float = 0f, val saturation: Float = 0f,
    val strokes: List<BrushStroke> = emptyList(),
    val combine: Combine = Combine.Independent,
    val name:String = "", val opacity:Float = 1f
) {
    val title get() = name.ifBlank { kind.label }
    val adjusted get() = exposure != 0f || contrast != 0f || saturation != 0f
    companion object { const val LIMIT = 8 }
}
