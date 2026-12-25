package com.raweditor.app.processing

import android.graphics.Bitmap
import java.io.OutputStream
import java.util.zip.CRC32
import java.util.zip.Deflater

/**
 * 流式 PNG 编码器（8bit 真彩 RGB、无 alpha、逐行无滤波）。
 *
 * 逐行从 Bitmap 读取像素、分块 deflate 后直接写出（IDAT 可分多个连续块），
 * 全程不构造全尺寸中间缓冲。替代 Bitmap.compress(PNG)：后者在编码全尺寸
 * 大图时会在 Skia 内部积累整个编码流，叠加解码管线的内存峰值后容易 OOM 崩溃。
 */
object Png16 {

    private val SIGNATURE =
        byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)

    private const val CHUNK = 64 * 1024

    fun write(out: OutputStream, bmp: Bitmap, exif: ByteArray? = null) {
        val w = bmp.width
        val h = bmp.height
        out.write(SIGNATURE)
        writeChunk(out, "IHDR", ihdr(w, h))
        if (exif != null) writeChunk(out, "eXIf", exif)

        val deflater = Deflater(6)
        val chunk = ByteArray(CHUNK)
        var pos = 0
        val pixels = IntArray(w)
        val row = ByteArray(1 + w * 3)
        try {
            for (y in 0 until h) {
                bmp.getPixels(pixels, 0, w, 0, y, w, 1)
                var b = 1
                for (x in 0 until w) {
                    val c = pixels[x]
                    row[b++] = (c shr 16).toByte()
                    row[b++] = (c shr 8).toByte()
                    row[b++] = c.toByte()
                }
                row[0] = 0 // filter: None
                deflater.setInput(row)
                while (!deflater.needsInput()) {
                    val n = deflater.deflate(chunk, pos, chunk.size - pos)
                    pos += n
                    if (pos == chunk.size) {
                        writeIdat(out, chunk, pos)
                        pos = 0
                    }
                }
            }
            deflater.finish()
            while (!deflater.finished()) {
                val n = deflater.deflate(chunk, pos, chunk.size - pos)
                pos += n
                if (pos == chunk.size) {
                    writeIdat(out, chunk, pos)
                    pos = 0
                }
            }
            if (pos > 0) writeIdat(out, chunk, pos)
        } finally {
            deflater.end()
        }
        writeChunk(out, "IEND", ByteArray(0))
        out.flush()
    }

    private fun ihdr(w: Int, h: Int): ByteArray = ByteArray(13).apply {
        writeIntBE(this, 0, w)
        writeIntBE(this, 4, h)
        this[8] = 8 // bit depth
        this[9] = 2 // color type: truecolor RGB
        this[10] = 0 // compression
        this[11] = 0 // filter
        this[12] = 0 // interlace
    }

    private fun writeIdat(out: OutputStream, data: ByteArray, len: Int) {
        writeIntBE(out, len)
        val type = "IDAT".toByteArray(Charsets.US_ASCII)
        val crc = CRC32()
        crc.update(type)
        out.write(type)
        out.write(data, 0, len)
        crc.update(data, 0, len)
        writeIntBE(out, crc.value.toInt())
    }

    private fun writeChunk(out: OutputStream, type: String, data: ByteArray) {
        writeIntBE(out, data.size)
        val t = type.toByteArray(Charsets.US_ASCII)
        val crc = CRC32()
        crc.update(t)
        crc.update(data)
        out.write(t)
        out.write(data)
        writeIntBE(out, crc.value.toInt())
    }

    private fun writeIntBE(out: OutputStream, v: Int) {
        out.write((v ushr 24) and 0xFF)
        out.write((v ushr 16) and 0xFF)
        out.write((v ushr 8) and 0xFF)
        out.write(v and 0xFF)
    }

    private fun writeIntBE(b: ByteArray, off: Int, v: Int) {
        b[off] = ((v ushr 24) and 0xFF).toByte()
        b[off + 1] = ((v ushr 16) and 0xFF).toByte()
        b[off + 2] = ((v ushr 8) and 0xFF).toByte()
        b[off + 3] = (v and 0xFF).toByte()
    }
}
