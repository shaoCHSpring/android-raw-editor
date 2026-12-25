package com.raweditor.app.data

import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** JPEG APP1 与 PNG eXIf 共用的 TIFF 数据。只写入明确选择的拍摄字段。 */
object PhotoExif {
    private data class Field(val tag: Int, val type: Int, val count: Int, val bytes: ByteArray)

    private fun buffer(size: Int) = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN)
    private fun short(tag: Int, n: Int) = Field(tag, 3, 1, buffer(2).putShort(n.toShort()).array())
    private fun long(tag: Int, n: Int) = Field(tag, 4, 1, buffer(4).putInt(n).array())
    private fun rational(tag: Int, n: Int, scale: Int) =
        Field(tag, 5, 1, buffer(8).putInt(n).putInt(scale).array())
    private fun MutableList<Field>.text(tag: Int, input: String) {
        val s = input.filter { it.code in 32..126 }.trim().take(128)
        if (s.isNotEmpty()) add(Field(tag, 2, s.length + 1, (s + '\u0000').toByteArray()))
    }

    fun encode(info: RawFileInfo, width: Int, height: Int): ByteArray {
        val root = mutableListOf(short(0x112, 1))
        root.text(0x10f, info.make)
        root.text(0x110, info.model)
        val exif = mutableListOf(
            Field(0x9000, 7, 4, "0231".toByteArray()),
            short(0xa001, 1), long(0xa002, width), long(0xa003, height)
        )
        if (info.shutterMicros > 0) exif.add(rational(0x829a, info.shutterMicros, 1000000))
        if (info.aperture100 > 0) exif.add(rational(0x829d, info.aperture100, 100))
        if (info.iso > 0) {
            exif.add(short(0x8827, info.iso.coerceAtMost(65535)))
            if (info.iso >= 65535) {
                exif.add(short(0x8830, 3))
                exif.add(long(0x8833, info.iso))
            }
        }
        if (info.focalLenMm10 > 0) exif.add(rational(0x920a, info.focalLenMm10, 10))
        if (info.capturedAt > 0) {
            val date = SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).format(Date(info.capturedAt))
            root.text(0x132, date)
            exif.text(0x9003, date)
        }
        exif.text(0xa434, info.lens)
        val offset = 8 + 6 + 12 * (root.size + 1)
        root.add(long(0x8769, offset))
        val out = buffer(2048)
        out.putShort(0x4949).putShort(42).putInt(8)
        var tail = offset + 6 + 12 * exif.size
        for (fields in listOf(root, exif)) {
            out.putShort(fields.size.toShort())
            for (f in fields.sortedBy { it.tag }) {
                out.putShort(f.tag.toShort()).putShort(f.type.toShort()).putInt(f.count)
                if (f.bytes.size <= 4) out.put(f.bytes.copyOf(4)) else {
                    out.putInt(tail)
                    f.bytes.copyInto(out.array(), tail)
                    tail += f.bytes.size + f.bytes.size % 2
                }
            }
            out.putInt(0)
        }
        return out.array().copyOf(tail)
    }

    /** 在 SOI 后插入 APP1，无需将整张 JPEG 再放入内存。 */
    class JpegStream(private val dest: OutputStream, private val data: ByteArray) : OutputStream() {
        private var seen = 0
        override fun write(b: Int) {
            dest.write(b)
            if (seen < 2 && ++seen == 2) {
                val length = data.size + 8
                dest.write(byteArrayOf(-1, -31, (length shr 8).toByte(), length.toByte()))
                dest.write("Exif\u0000\u0000".toByteArray())
                dest.write(data)
            }
        }
        override fun write(b: ByteArray, off: Int, len: Int) {
            var pos = off
            while (seen < 2 && pos < off + len) write(b[pos++].toInt())
            if (pos < off + len) dest.write(b, pos, off + len - pos)
        }
        override fun flush() = dest.flush()
    }
}
