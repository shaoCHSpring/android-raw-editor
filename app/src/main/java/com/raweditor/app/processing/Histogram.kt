package com.raweditor.app.processing

/** 256 级直方图（每通道计数） */
object Histogram {

    class Result(
        val r: IntArray,
        val g: IntArray,
        val b: IntArray,
    ) {
        val maxCount: Int
            get() {
                var m = 1
                for (i in 0 until 256) {
                    if (r[i] > m) m = r[i]
                    if (g[i] > m) m = g[i]
                    if (b[i] > m) m = b[i]
                }
                return m
            }
    }

    /** 对 16bit 数据降采样统计直方图 */
    fun compute(data: IntArray, width: Int, height: Int, maxSamples: Int = 400_000): Result {
        val total = width * height
        val step = maxOf(1, total / maxSamples)
        val r = IntArray(256)
        val g = IntArray(256)
        val b = IntArray(256)
        var p = 0
        while (p < total) {
            r[data[p * 3] shr 8]++
            g[data[p * 3 + 1] shr 8]++
            b[data[p * 3 + 2] shr 8]++
            p += step
        }
        return Result(r, g, b)
    }
}
