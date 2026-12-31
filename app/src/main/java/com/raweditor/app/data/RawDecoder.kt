package com.raweditor.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * RAW 文件解码器：封装 libraw 句柄，串行化所有 native 调用。
 * 用完后务必调用 [close]。
 */
class RawDecoder private constructor(
    private val handle: Long,
    val path: String,
) {
    private val mutex = Mutex()

    companion object {
        internal fun fromCard(fd:Int):RawDecoder {
            val h=RawBridge.nativeCard(fd)
            check(h!=0L){RawBridge.nativeGetLastError()}
            return RawDecoder(h,"")
        }

        suspend fun open(path: String): RawDecoder = withContext(Dispatchers.Default) {
            val h = RawBridge.nativeOpen(path)
            if (h == 0L) {
                throw IllegalStateException("无法打开 RAW 文件：${RawBridge.nativeGetLastError()}")
            }
            RawDecoder(h, path)
        }
    }

    internal suspend fun unpackCard()=mutex.withLock {
        check(path.isEmpty() && RawBridge.nativeUnpackCard(handle)){RawBridge.nativeGetLastError()}
    }

    suspend fun info(name: String): RawFileInfo = mutex.withLock {
        withContext(Dispatchers.Default) {
            val a = RawBridge.nativeGetInfo(handle)
                ?: throw IllegalStateException("读取信息失败：${RawBridge.nativeGetLastError()}")
            val equipment = RawBridge.nativeEquipment(handle)?.decodeToString()?.split('\u0000').orEmpty()
            fun field(i:Int)=equipment.getOrNull(i).orEmpty().trim().takeUnless {
                it.equals("unknown",true) || it=="----" || it=="(null)"
            }.orEmpty()
            val lens=field(2).ifBlank{field(5)}
            RawFileInfo(
                width = a[0],
                height = a[1],
                flip = a[2],
                iso = a[3],
                shutterMs = a[4],
                focalLenMm10 = a[5],
                colors = a[6],
                name = name,
                path = path,
                capturedAt = a.getOrElse(7) { 0 } * 1000L,
                aperture100 = a[8], shutterMicros = a[9],
                make = field(3).ifBlank{field(0)},
                model = field(1).ifBlank{field(4)},
                lens = if(lens.isNotEmpty() && field(6).isNotEmpty() && !lens.startsWith(field(6),true)) field(6)+" "+lens else lens,
            )
        }
    }

    /** 提取内嵌 JPEG 缩略图，可能返回 null（C-RAW 等格式没有） */
    suspend fun thumbnail(): ByteArray? = mutex.withLock {
        withContext(Dispatchers.Default) { RawBridge.nativeGetThumbnail(handle) }
    }

    /**
     * 解码为 16bit 交织 RGB。halfSize=true 输出半尺寸（快速预览）。
     * 失败抛异常。
     *
     * 返回的 width/height 是**真实输出尺寸**：libraw 在输出时已应用旋转标记，
     * 竖拍照片（flip 5/6）的宽高已互换，像素已直立，上层无需再旋转。
     */
    suspend fun process(
        halfSize: Boolean,
        useCameraWb: Boolean,
        wbMul: FloatArray,
        highlight: Int,
    ): ProcessedImage = mutex.withLock {
        withContext(Dispatchers.Default) {
            val dims = RawBridge.nativeProcessToBuffer(handle, halfSize, useCameraWb, wbMul, highlight)
                ?: throw IllegalStateException("解码失败：${RawBridge.nativeGetLastError()}")
            try {
                val w = dims[0]
                val h = dims[1]
                val data = IntArray(w * h * 3)
                readAllRows(data, w, h)
                ProcessedImage(data, w, h)
            } finally {
                RawBridge.nativeFreeProcessed(handle)
            }
        }
    }

    /**
     * 解码并按行带取数据（导出大图用，避免整幅 int[] 驻留内存）。
     * block 在锁内执行：拿到宽高和 read 函数；read(dst, startRow, rows) 把
     * rows 行数据拷贝进 dst（从 0 开始），返回元素个数。block 结束后自动释放解码缓冲。
     */
    suspend fun <T> processRows(
        halfSize: Boolean,
        useCameraWb: Boolean,
        wbMul: FloatArray,
        highlight: Int,
        block: (width: Int, height: Int, read: (dst: IntArray, startRow: Int, rows: Int) -> Int) -> T,
    ): T = mutex.withLock {
        withContext(Dispatchers.Default) {
            val dims = RawBridge.nativeProcessToBuffer(handle, halfSize, useCameraWb, wbMul, highlight)
                ?: throw IllegalStateException("解码失败：${RawBridge.nativeGetLastError()}")
            try {
                block(dims[0], dims[1]) { dst, startRow, rows ->
                    RawBridge.nativeReadRows(handle, dst, startRow, rows)
                }
            } finally {
                RawBridge.nativeFreeProcessed(handle)
            }
        }
    }

    private fun readAllRows(dst: IntArray, w: Int, h: Int) {
        val rowLen = w * 3
        val rowsPerCall = maxOf(1, (1 shl 20) / rowLen)
        val band = IntArray(rowsPerCall * rowLen)
        var start = 0
        while (start < h) {
            val rows = minOf(rowsPerCall, h - start)
            val got = RawBridge.nativeReadRows(handle, band, start, rows)
            if (got != rows * rowLen) throw IllegalStateException("读取解码数据失败")
            System.arraycopy(band, 0, dst, start * rowLen, got)
            start += rows
        }
    }

    /** 解码结果：16bit 交织 RGB 数据 + 真实输出尺寸（已含旋转） */
    data class ProcessedImage(val data: IntArray, val width: Int, val height: Int)

    /** 读取相机白平衡系数（用于色温/色调的相对调整） */
    suspend fun cameraWb(): FloatArray? = mutex.withLock {
        withContext(Dispatchers.Default) { RawBridge.nativeGetCameraWb(handle) }
    }

    suspend fun close() {
        mutex.withLock {
            withContext(Dispatchers.Default) { RawBridge.nativeFree(handle) }
        }
    }
}
