package com.raweditor.app.processing

import android.graphics.Bitmap
import android.graphics.Matrix
import com.raweditor.app.model.CropState
import kotlin.math.roundToInt

/** 裁剪/旋转/翻转（导出时应用；预览时由 UI 层实时变换） */
object CropProcessor {

    fun apply(src: Bitmap, crop: CropState, baseRotation: Int): Bitmap {
        var bmp = warpPhoto(src,crop)
        val total = ((crop.quarterTurns * 90) + baseRotation) % 360
        if (total != 0) {
            bmp = rotate(bmp, total)
        }
        if (crop.flipH) bmp = flip(bmp, horizontal = true)
        if (crop.flipV) bmp = flip(bmp, horizontal = false)
        crop.rect?.let { r ->
            val w = bmp.width
            val h = bmp.height
            val l = (r.left * w).roundToInt().coerceIn(0, w - 1)
            val t = (r.top * h).roundToInt().coerceIn(0, h - 1)
            val rr = (r.right * w).roundToInt().coerceIn(l + 1, w)
            val bb = (r.bottom * h).roundToInt().coerceIn(t + 1, h)
            bmp = Bitmap.createBitmap(bmp, l, t, rr - l, bb - t)
        }
        return bmp
    }

    /**
     * 同 [apply]，但「消费」输入位图：每次变换生成新图后立即回收旧图，
     * 导出大图时峰值内存最多 = src + 一个中间图（而不是三份全尺寸位图并存）。
     * 调用后不要再使用 src。
     */
    fun applyOneShot(src: Bitmap, crop: CropState, baseRotation: Int): Bitmap {
        var bmp = warpPhoto(src,crop)
        if (bmp !== src) src.recycle()
        val total = ((crop.quarterTurns * 90) + baseRotation) % 360
        if (total != 0) {
            val rotated = rotate(bmp, total)
            bmp.recycle()
            bmp = rotated
        }
        if (crop.flipH) {
            val flipped = flip(bmp, horizontal = true)
            bmp.recycle()
            bmp = flipped
        }
        if (crop.flipV) {
            val flipped = flip(bmp, horizontal = false)
            bmp.recycle()
            bmp = flipped
        }
        crop.rect?.let { r ->
            val w = bmp.width
            val h = bmp.height
            val l = (r.left * w).roundToInt().coerceIn(0, w - 1)
            val t = (r.top * h).roundToInt().coerceIn(0, h - 1)
            val rr = (r.right * w).roundToInt().coerceIn(l + 1, w)
            val bb = (r.bottom * h).roundToInt().coerceIn(t + 1, h)
            val cropped = Bitmap.createBitmap(bmp, l, t, rr - l, bb - t)
            if (cropped !== bmp) bmp.recycle()
            bmp = cropped
        }
        return bmp
    }

    private fun rotate(src: Bitmap, degrees: Int): Bitmap {
        val m = Matrix().apply { postRotate(degrees.toFloat()) }
        return Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
    }

    private fun flip(src: Bitmap, horizontal: Boolean): Bitmap {
        val m = Matrix().apply {
            if (horizontal) postScale(-1f, 1f) else postScale(1f, -1f)
        }
        return Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
    }
}
