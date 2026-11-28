package com.raweditor.app.data

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.raweditor.app.processing.Png16
import java.io.File

enum class ExportFormat(val label: String, val ext: String) {
    Jpeg("JPEG（8bit，体积小）", "jpg"),
    Png("PNG（8bit，无损）", "png"),
}

/** 导出到相册（API 29+ 用 MediaStore，低版本写应用专属目录，均无需权限） */
object FileExporter {

    /** 返回保存位置描述 */
    fun save(context: Context, bitmap: Bitmap, baseName: String, format: ExportFormat, quality: Int): String {
        val name = baseName.substringBeforeLast('.') + "_edited." + format.ext
        if (Build.VERSION.SDK_INT >= 29) {
            return saveViaMediaStore(context, bitmap, name, format, quality)
        }
        return saveToAppDir(context, bitmap, name, format, quality)
    }

    private fun saveViaMediaStore(
        context: Context,
        bitmap: Bitmap,
        name: String,
        format: ExportFormat,
        quality: Int,
    ): String {
        val mime = if (format == ExportFormat.Jpeg) "image/jpeg" else "image/png"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, mime)
            put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/CanonRawEditor")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException("无法写入相册")
        resolver.openOutputStream(uri)?.use { out ->
            // PNG 用流式编码器逐行写出，避免大图 compress(PNG) 的内存峰值导致崩溃
            if (format == ExportFormat.Jpeg) {
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)) {
                    throw IllegalStateException("图像编码失败")
                }
            } else {
                Png16.write(out, bitmap)
            }
        } ?: throw IllegalStateException("无法打开输出流")
        values.clear()
        values.put(MediaStore.Images.Media.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        return "相册/Pictures/CanonRawEditor/$name"
    }

    private fun saveToAppDir(
        context: Context,
        bitmap: Bitmap,
        name: String,
        format: ExportFormat,
        quality: Int,
    ): String {
        val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_PICTURES), "CanonRawEditor")
        dir.mkdirs()
        val f = File(dir, name)
        f.outputStream().use { out ->
            if (format == ExportFormat.Jpeg) {
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)) {
                    throw IllegalStateException("图像编码失败")
                }
            } else {
                Png16.write(out, bitmap)
            }
        }
        return "应用目录/Android/data/com.raweditor.app/files/Pictures/CanonRawEditor/$name"
    }
}
