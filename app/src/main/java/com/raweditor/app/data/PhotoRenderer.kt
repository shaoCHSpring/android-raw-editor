package com.raweditor.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.raweditor.app.model.EditParameters
import com.raweditor.app.processing.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import kotlin.math.roundToInt

object PhotoRenderer {
    // 缩略图缺失时逐张重建，与整批导出串行，避免多份 RAW 缓冲同时驻留。
    val queue = Mutex()

    suspend fun <T> withPhoto(photo: LibraryPhoto, block: suspend (RawDecoder) -> T): T {
        val d = RawDecoder.open(photo.storedPath)
        return try { block(d) } finally { withContext(NonCancellable) { d.close() } }
    }

    private suspend fun gains(d: RawDecoder, p: EditParameters): FloatArray {
        if (p.isWbNeutral) return FloatArray(4)
        d.processRows(true, true, FloatArray(4), p.highlightRecovery) { _, _, _ -> Unit }
        return ColorTemperature.cameraGains(d.cameraWb() ?: error("白平衡读取失败"), p.temperature, p.tint)
    }

    suspend fun export(context: Context, decoder: RawDecoder, info: RawFileInfo,
        params: EditParameters, options: ExportOptions, wb: FloatArray? = null): String {
        val rendered = render(decoder, params, wb ?: gains(decoder, params), false)
        var result = rendered
        return try {
            withContext(Dispatchers.Default) {
                result = FileExporter.finish(rendered, options)
                FileExporter.save(context, result, info, options)
            }
        } finally { result.recycle() }
    }

    private suspend fun render(d: RawDecoder, p: EditParameters, wb: FloatArray, small: Boolean): Bitmap {
        val tone = withContext(Dispatchers.Default) { ToneProcessor.prepare(p) }
        val src = d.processRows(small, p.isWbNeutral, wb, p.highlightRecovery) { w, h, read ->
            val scale = if (small) minOf(1.0, 512.0 / maxOf(w,h)) else 1.0
            val ow = (w * scale).roundToInt().coerceAtLeast(1)
            val oh = (h * scale).roundToInt().coerceAtLeast(1)
            val bmp = Bitmap.createBitmap(ow, oh, Bitmap.Config.ARGB_8888)
            val rows = if (small) 1 else maxOf(1, (1 shl 20) / (w * 3))
            val band = IntArray(w * 3 * rows)
            val argb = IntArray(ow * rows)
            var y = 0
            while (y < oh) {
                val n = minOf(rows, oh - y)
                check(read(band, y * h / oh, n) == w * 3 * n) { "读取解码数据失败" }
                if (ow < w) {
                    for (x in 0 until ow) {
                        val offset = (x * w / ow) * 3
                        for (c in 0..2) band[x * 3 + c] = band[offset + c]
                    }
                }
                tone?.apply(band, 0, ow * n)
                rgb16RowToArgb(band, 0, argb, ow * n)
                bmp.setPixels(argb, 0, ow, 0, y, ow, n)
                y += n
            }
            bmp
        }
        return withContext(Dispatchers.Default) { CropProcessor.applyOneShot(src, p.crop, 0) }
    }

    fun cache(context: Context, id: String) = File(context.cacheDir, "adjusted-${id.filter { it.isLetterOrDigit() || it == '_' }}.jpg")

    suspend fun thumbnail(context: Context, photo: LibraryPhoto, params: EditParameters): Bitmap =
        withContext(Dispatchers.IO) {
            val file = cache(context, photo.id)
            if (file.isFile) BitmapFactory.decodeFile(file.path)?.let { return@withContext it }
            queue.withLock {
                ensureActive()
                val bmp = withPhoto(photo) { d -> render(d, params, gains(d, params), true) }
                ensureActive()
                runCatching {
                    val tmp = File.createTempFile("thumb", ".jpg", context.cacheDir)
                    try {
                        val ok = tmp.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 92, it) }
                        if (ok && PhotoEdits(context).read(photo.id) == params) tmp.renameTo(file)
                    } finally { tmp.delete() }
                }
                bmp
            }
        }
}
