package com.raweditor.app.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 批量导入引擎：复制原图 → 解析元数据 → 生成缩略图。
 * 由调用方在 onFileDone 中完成分组与入库。
 */
class PhotoImporter(private val context: Context, private val store: LibraryStore) {

    data class Progress(val total: Int, val done: Int, val failed: Int, val currentName: String)

    data class Result(
        val imported: Int,
        val failed: Int,
        val cancelled: Boolean,
        val error: String?,
        val issues: List<String> = emptyList(),
    )

    @Volatile
    private var cancelled = false

    fun cancel() {
        cancelled = true
    }

    suspend fun import(
        uris: List<Uri>,
        onProgress: (Progress) -> Unit,
        onFileDone: suspend (LibraryPhoto,Uri) -> Unit,
    ): Result = withContext(Dispatchers.IO) {
        if (uris.isEmpty()) return@withContext Result(0, 0, false, null)

        // 空间检查：需要总大小 ×1.2
        var needed = 0L
        for (u in uris) needed += sizeOf(u)
        if (needed > 0) {
            val free = context.filesDir.usableSpace
            if (free < needed * 12L / 10L) {
                return@withContext Result(
                    0, 0, false,
                    "存储空间不足：需要约 ${fmtGb(needed)}，可用 ${fmtGb(free)}",
                )
            }
        }

        var done = 0
        var failed = 0
        val issues = mutableListOf<String>()
        var imported = 0
        val total = uris.size

        for ((index, uri) in uris.withIndex()) {
            if (cancelled) return@withContext Result(imported, failed, true, null)
            val name = displayName(uri) ?: "raw_${index + 1}"
            onProgress(Progress(total, done, failed, name))
            val photo = try {
                importOne(uri, name)
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (e: Exception) {
                val reason = when {
                    e is java.io.IOException || e is SecurityException -> "读取失败，请检查文件权限、空间和读卡器连接"
                    name.substringAfterLast('.').lowercase() in setOf("jpg","jpeg","heic","heif","png","webp","mov","mp4") ->
                        "请选择相机 RAW 原片，普通图片和视频不能作为 RAW 编辑"
                    name.endsWith(".cr3",true) -> (e.message ?: "无法解析")+"。请确认是 RAW 或 C-RAW，非 HEIF。"
                    name.endsWith(".nef",true) -> (e.message ?: "无法解析")+"。部分高效率压缩 NEF 不受支持。"
                    else -> e.message ?: "原片不完整或暂不支持此编码"
                }
                if(issues.size<8) issues.add(name.take(80)+"\n"+reason)
                null
            }
            done++
            if (photo == null) {
                failed++
            } else {
                onFileDone(photo,uri)
                imported++
            }
            onProgress(Progress(total, done, failed, name))
        }
        Result(imported, failed, cancelled, null, issues)
    }

    private suspend fun importOne(uri: Uri, name: String): LibraryPhoto? {
        val ext = if (name.contains('.')) name.substringAfterLast('.').lowercase().takeIf{it.matches(Regex("[a-z0-9]{1,10}"))} ?: "raw" else "raw"
        val id = "${System.currentTimeMillis()}_${(1000..9999).random()}"
        val target = File(store.photosDir, "$id.$ext")

        val copied = runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                target.outputStream().use { out -> input.copyTo(out, 256 * 1024) }
            } ?: throw IllegalStateException("无法读取所选文件")
            target.length()
        }.getOrElse {
            target.delete()
            throw it
        }

        return try {
            val decoder = RawDecoder.open(target.absolutePath)
            val (info,thumbBytes) = try {
                decoder.info(name) to decoder.thumbnail()
            } finally {
                withContext(kotlinx.coroutines.NonCancellable){ decoder.close() }
            }
            val thumbFile = File(store.thumbsDir, "$id.jpg")
            // 缩略图统一规范化：两级解码（长边 ≤1024 再精读到 ≤512）、
            // 按 flip 旋转直立、JPEG 85 重压缩覆盖写。
            // 不直接存内嵌 JPEG：CR3 内嵌缩略图可能近全尺寸，照片库解码会卡顿；
            // 且内嵌图不带旋转，竖拍在网格里会横躺。
            if (thumbBytes != null) {
                runCatching { normalizeThumb(thumbFile, thumbBytes, info.rotationDegrees) }
            }
            LibraryPhoto(
                id = id,
                name = name,
                storedPath = target.absolutePath,
                thumbPath = if (thumbBytes != null && thumbFile.exists()) thumbFile.absolutePath else null,
                width = info.width,
                height = info.height,
                flip = info.flip,
                iso = info.iso,
                make = info.make, model = info.model, lens = info.lens,
                capturedAt = info.capturedAt,
                importedAt = System.currentTimeMillis(),
                groupId = null,
                sizeBytes = copied,
            )
        } catch (e: Exception) {
            target.delete()
            throw e
        }
    }

    /**
     * 把内嵌缩略图规范化为 ≤512 长边、直立方向的 JPEG 写入 file：
     * 两级解码（bounds→inSampleSize，长边 ≤1024；再解码后矩阵压到 ≤512），
     * 避免大缩略图在照片库网格解码时的内存与卡顿。
     */
    private fun normalizeThumb(file: File, bytes: ByteArray, degrees: Int) {
        val opts = android.graphics.BitmapFactory.Options()
        opts.inJustDecodeBounds = true
        android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        if (opts.outWidth <= 0 || opts.outHeight <= 0) return
        val maxDim = maxOf(opts.outWidth, opts.outHeight)
        var sample = 1
        while (maxDim / (sample * 2) >= 1024) sample *= 2
        val dec = android.graphics.BitmapFactory.Options().apply {
            inSampleSize = sample
        }
        val src = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, dec) ?: return
        val scale = minOf(1f, 512f / maxOf(src.width, src.height).toFloat())
        val m = android.graphics.Matrix().apply {
            if (degrees % 360 != 0) postRotate(degrees.toFloat())
            if (scale < 1f) postScale(scale, scale)
        }
        val out = if (m.isIdentity) src else {
            android.graphics.Bitmap.createBitmap(
                src, 0, 0, src.width, src.height, m, true,
            ).also { src.recycle() }
        }
        file.outputStream().use { o ->
            if (!out.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, o)) return
        }
        out.recycle()
    }

    private fun sizeOf(uri: Uri): Long = runCatching {
        context.contentResolver.query(uri, null, null, null, null)?.use { c ->
            val idx = c.getColumnIndex(OpenableColumns.SIZE)
            if (idx >= 0 && c.moveToFirst()) c.getLong(idx) else 0L
        } ?: 0L
    }.getOrDefault(0L)

    private fun displayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, null, null, null, null)?.use { c ->
            val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && c.moveToFirst()) c.getString(idx) else null
        }
    }.getOrNull()

    private fun fmtGb(b: Long): String = "%.1f GB".format(b.toDouble() / (1024 * 1024 * 1024))
}
