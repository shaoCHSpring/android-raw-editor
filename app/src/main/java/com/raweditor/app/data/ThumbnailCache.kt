package com.raweditor.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File

/** 首页列表用的缩略图缓存（cacheDir，按 uri 哈希命名） */
object ThumbnailCache {

    private fun dir(context: Context) = File(context.cacheDir, "thumbs").apply { mkdirs() }

    private fun file(context: Context, uri: String) =
        File(dir(context), uri.hashCode().toString() + ".jpg")

    fun save(context: Context, uri: String, bytes: ByteArray) {
        runCatching { file(context, uri).writeBytes(bytes) }
    }

    fun load(context: Context, uri: String): Bitmap? =
        file(context, uri).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.absolutePath) }
}
