package com.raweditor.app.processing

import android.graphics.Bitmap

/** 16bit 交织 RGB → ARGB_8888 Bitmap（高 8 位）。逐行写入，不构造全尺寸中间数组 */
fun rgb16ToBitmap(data: IntArray, width: Int, height: Int): Bitmap {
    val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val row = IntArray(width)
    for (y in 0 until height) {
        var i = y * width * 3
        for (x in 0 until width) {
            row[x] = (0xFF shl 24) or ((data[i] shr 8) shl 16) or ((data[i + 1] shr 8) shl 8) or (data[i + 2] shr 8)
            i += 3
        }
        bmp.setPixels(row, 0, width, 0, y, width, 1)
    }
    return bmp
}

/** 把 16bit 交织 RGB 的 [count] 个像素（从 [srcOffset] 开始）写成 ARGB 行数据（dst 从 0 开始填 count 项） */
fun rgb16RowToArgb(src: IntArray, srcOffset: Int, dst: IntArray, count: Int) {
    var i = srcOffset
    for (x in 0 until count) {
        dst[x] = (0xFF shl 24) or ((src[i] shr 8) shl 16) or ((src[i + 1] shr 8) shl 8) or (src[i + 2] shr 8)
        i += 3
    }
}

/**
 * ARGB_8888 Bitmap → 16bit 交织 RGB（8bit 扩展为 16bit）。
 * 用于 C-RAW 降级路径：把内嵌预览 JPEG 转成 16bit 数据后走同一套色调管线。
 */
fun bitmapToRgb16(bmp: Bitmap): IntArray {
    val w = bmp.width
    val h = bmp.height
    val pixels = IntArray(w * h)
    bmp.getPixels(pixels, 0, w, 0, 0, w, h)
    val out = IntArray(w * h * 3)
    for (p in pixels.indices) {
        val c = pixels[p]
        out[p * 3] = ((c shr 16) and 0xFF) * 257
        out[p * 3 + 1] = ((c shr 8) and 0xFF) * 257
        out[p * 3 + 2] = (c and 0xFF) * 257
    }
    return out
}
