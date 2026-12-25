package com.raweditor.app.data

import android.content.ContentValues
import android.content.Context
import android.graphics.*
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.raweditor.app.processing.Png16
import java.io.File
import java.io.OutputStream
import kotlin.math.roundToInt

enum class ExportFormat(val label: String, val ext: String) {
    Jpeg("JPEG（8bit，体积小）", "jpg"),
    Png("PNG（8bit，无损）", "png"),
}

data class ExportOptions(
    val format: ExportFormat, val quality: Int, val longEdge: Int = 0,
    val name: String = "", val watermark: String = "", val exif: Boolean = true,
    val number: Int = 0,
) {
    fun filename(original: String): String {
        val stem = name.trim().ifBlank { original.substringBeforeLast('.') + "_edited" }
            .map { if (it.code < 32 || it in "/\\:*?\"<>|") '_' else it }.joinToString("")
            .trim(' ', '.').take(56).ifBlank { "RAW" }
        val suffix = if (number > 0) "_" + number.toString().padStart(3, '0') else ""
        return stem + suffix + "." + format.ext
    }
}

object FileExporter {
    fun save(context: Context, bitmap: Bitmap, info: RawFileInfo, options: ExportOptions): String {
        val name = options.filename(info.name)
        val jpeg = options.format == ExportFormat.Jpeg
        fun encode(out: OutputStream) {
            val exif = if (options.exif) PhotoExif.encode(info, bitmap.width, bitmap.height) else null
            if (jpeg) {
                val stream = if (exif == null) out else PhotoExif.JpegStream(out, exif)
                check(bitmap.compress(Bitmap.CompressFormat.JPEG, options.quality, stream)) { "JPEG 编码失败" }
            } else Png16.write(out, bitmap, exif)
        }
        if (Build.VERSION.SDK_INT < 29) {
            val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_PICTURES), "CanonRawEditor")
            dir.mkdirs()
            var file = File(dir, name)
            var n = 1
            while (!file.createNewFile()) {
                file = File(dir, name.substringBeforeLast('.') + "_${n++}." + options.format.ext)
            }
            var complete = false
            try {
                file.outputStream().buffered().use { encode(it) }
                complete = true
                return "应用目录/Android/data/${context.packageName}/files/Pictures/CanonRawEditor/${file.name}"
            } finally { if (!complete) file.delete() }
        }
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, if (jpeg) "image/jpeg" else "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/CanonRawEditor")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: error("无法写入相册")
        var complete = false
        try {
            resolver.openOutputStream(uri)?.buffered()?.use { encode(it) } ?: error("无法打开输出流")
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            check(resolver.update(uri, values, null, null) > 0) { "相册保存失败" }
            complete = true
            val actual = runCatching {
                resolver.query(uri, arrayOf(MediaStore.Images.Media.DISPLAY_NAME), null, null, null)
                    ?.use { if (it.moveToFirst()) it.getString(0) else null }
            }.getOrNull()
            return "相册/Pictures/CanonRawEditor/${actual ?: name}"
        } finally { if (!complete) runCatching { resolver.delete(uri, null, null) } }
    }

    /** 消费裁剪后的位图，按长边等比缩小，最后绘制水印。 */
    fun finish(input: Bitmap, options: ExportOptions): Bitmap {
        val edge = maxOf(input.width, input.height)
        val ratio = if (options.longEdge in 1 until edge) options.longEdge.toDouble() / edge else 1.0
        val mark = options.watermark.trim()
        if (ratio == 1.0 && (mark.isEmpty() || input.isMutable)) {
            if (mark.isNotEmpty()) drawMark(input, mark)
            return input
        }
        val out = Bitmap.createBitmap((input.width * ratio).roundToInt().coerceAtLeast(1),
            (input.height * ratio).roundToInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(input, null, Rect(0, 0, out.width, out.height), Paint(Paint.FILTER_BITMAP_FLAG))
        input.recycle()
        if (mark.isNotEmpty()) drawMark(out, mark)
        return out
    }

    private fun drawMark(out: Bitmap, mark: String) {
        val short = minOf(out.width, out.height).toFloat()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textAlign = Paint.Align.RIGHT
            textSize = short * .042f
            textSize *= minOf(1f, out.width * .85f / measureText(mark).coerceAtLeast(1f))
            setShadowLayer(textSize * .12f, 0f, textSize * .04f, Color.BLACK)
        }
        Canvas(out).drawText(mark, out.width - short * .04f,
            out.height - short * .04f - paint.descent(), paint)
    }
}
