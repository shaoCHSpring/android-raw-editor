package com.raweditor.app.data

/**
 * JNI 桥接层：与 app/src/main/cpp/raw_bridge.cpp 一一对应。
 * 所有 native 方法内部都有互斥保护（见 RawDecoder），不要跨线程同时调用。
 */
object RawBridge {

    init {
        System.loadLibrary("rawbridge")
    }

    /**
     * 打开 RAW 文件。成功返回句柄(>0)，失败返回 0，错误信息见 [nativeGetLastError]。
     */
    external fun nativeOpen(path: String): Long

    /** 上一次 native 调用的错误信息（可能为空字符串） */
    external fun nativeGetLastError(): String

    /**
     * 读取文件基础信息。
     * 返回数组：[宽, 高, 旋转标记, ISO, 快门毫秒, 焦距x10, 颜色通道数]；失败返回 null。
     */
    external fun nativeGetInfo(handle: Long): IntArray?

    /** 提取内嵌 JPEG 缩略图（原始字节）。无缩略图或失败返回 null。 */
    external fun nativeGetThumbnail(handle: Long): ByteArray?

    /**
     * 执行解码 + 去马赛克 + 白平衡 + 高光恢复。
     * 解码结果保存在 native 侧（每句柄一份），返回 [宽, 高]；失败返回 null。
     * 随后必须用 [nativeReadRows] 取走数据并调用 [nativeFreeProcessed] 释放。
     *
     * 输出的宽高是**真实输出尺寸**（libraw 已应用旋转标记，竖拍已直立）。
     */
    external fun nativeProcessToBuffer(
        handle: Long,
        halfSize: Boolean,
        useCameraWb: Boolean,
        wbMul: FloatArray,
        highlight: Int
    ): IntArray?

    /**
     * 把解码结果中 [startRow, startRow+rowCount) 行的 16bit 交织 RGB
     * 拷贝到 dst（从 dst[0] 开始）。返回拷贝的元素个数；失败返回 -1。
     */
    external fun nativeReadRows(handle: Long, dst: IntArray, startRow: Int, rowCount: Int): Int

    /** 释放句柄对应的解码结果（不关闭文件句柄） */
    external fun nativeFreeProcessed(handle: Long)

    /** 读取相机记录的白平衡系数 [R, G, B, G2]。未记录时返回 1；失败返回 null。 */
    external fun nativeGetCameraWb(handle: Long): FloatArray?

    /** 释放句柄 */
    external fun nativeFree(handle: Long)
}
