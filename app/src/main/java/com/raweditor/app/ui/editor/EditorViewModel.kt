package com.raweditor.app.ui.editor

import android.app.Application
import android.graphics.Bitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.raweditor.app.data.ExportFormat
import com.raweditor.app.data.FileExporter
import com.raweditor.app.data.LibraryPhoto
import com.raweditor.app.data.PhotoEdits
import com.raweditor.app.data.RawDecoder
import com.raweditor.app.data.RawFileInfo
import com.raweditor.app.model.EditParameters
import com.raweditor.app.processing.ColorTemperature
import com.raweditor.app.processing.CropProcessor
import com.raweditor.app.processing.Histogram
import com.raweditor.app.processing.ToneProcessor
import com.raweditor.app.processing.rgb16RowToArgb
import com.raweditor.app.processing.rgb16ToBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class EditorUiState(
    val loading: Boolean = false,
    val error: String? = null,
    val info: RawFileInfo? = null,
    /** 当前编辑预览（8bit，半尺寸） */
    val previewBitmap: Bitmap? = null,
    val histogram: Histogram.Result? = null,
    val params: EditParameters = EditParameters(),
    /** native 重新解码中（色温/高光恢复变化时） */
    val busyDecode: Boolean = false,
    val exporting: Boolean = false,
    val message: String? = null,
)

/**
 * 编辑核心：
 * - 打开：native 解码半尺寸 16bit 数据（完整 RAW 管线）
 * - 参数变化走"合并式刷新循环"：拖动滑块时约每 100ms 取最新值处理一次，实时跟手
 * - 色温/色调以相机白平衡为基准做相对调整（0 位置完全中性，不会跳变）
 * - 导出：全尺寸解码 + 色调 + 裁剪旋转 + 写入相册
 */
class EditorViewModel(application: Application) : AndroidViewModel(application) {

    private val _state = MutableStateFlow(EditorUiState())
    val state = _state.asStateFlow()

    /** 待处理参数（合并式：只处理最新值） */
    private val pendingParams = MutableStateFlow<EditParameters?>(null)

    private val edits = PhotoEdits(application)
    private var photoId: String? = null
    private var decoder: RawDecoder? = null
    private var baseRgb16: IntArray? = null

    /** baseRgb16 对应的参数（用于判断是否需要重新 native 解码） */
    private var baseParams: EditParameters? = null

    /** 相机白平衡系数 [R,G,B,G2] */
    private var camMul: FloatArray = floatArrayOf(1f, 1f, 1f, 1f)

    private var baseW = 0
    private var baseH = 0
    private var openVersion = 0

    // 关闭解码器用的独立作用域（onCleared 时 viewModelScope 已取消）
    private val closeScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    init {
        // 合并式刷新循环：拖动时连续变化被合并，始终处理最新参数
        viewModelScope.launch(Dispatchers.Default) {
            pendingParams.filterNotNull().conflate().collect { requested ->
                delay(30) // 合并连续快速变化（更短的响应间隔）
                val latest = pendingParams.value ?: requested
                processParams(latest)
            }
        }
    }

    fun open(photo: LibraryPhoto) {
        photoId = photo.id
        val version = ++openVersion
        baseRgb16 = null
        baseParams = null
        pendingParams.value = null
        val old = decoder
        decoder = null
        if (old != null) {
            closeScope.launch { runCatching { old.close() } }
        }
        viewModelScope.launch {
            _state.value = EditorUiState(loading = true)
            try {
                val p = withContext(Dispatchers.IO) { edits.read(photo.id) }
                if (version != openVersion) return@launch
                val d = RawDecoder.open(photo.storedPath)
                if (version != openVersion) {
                    closeScope.launch { runCatching { d.close() } }
                    return@launch
                }
                val info = d.info(photo.name)
                decoder = d
                // 初始解码：半尺寸 + 相机白平衡 + 高光恢复模式 2
                // libraw 输出已应用旋转标记（竖拍照片已直立、宽高已互换），以返回的真实尺寸为准
                val initial = d.process(
                    halfSize = true,
                    useCameraWb = true,
                    wbMul = FloatArray(4),
                    highlight = p.highlightRecovery,
                )
                val appliedWb = d.cameraWb() ?: error("读取白平衡失败")
                if (version != openVersion) return@launch
                camMul = appliedWb
                val img = if (p.isWbNeutral) initial else d.process(
                    halfSize = true, useCameraWb = false, wbMul = wbMulFor(p),
                    highlight = p.highlightRecovery,
                )
                if (version != openVersion) return@launch
                baseRgb16 = img.data
                baseW = img.width
                baseH = img.height
                baseParams = p
                val toned = ToneProcessor.apply(img.data, baseW, baseH, p)
                val bmp = withContext(Dispatchers.Default) { rgb16ToBitmap(toned, baseW, baseH) }
                val hist = withContext(Dispatchers.Default) { Histogram.compute(toned, baseW, baseH) }
                if (version != openVersion) return@launch
                _state.update {
                    it.copy(
                        loading = false,
                        info = info,
                        params = p,
                        previewBitmap = bmp,
                        histogram = hist,
                    )
                }
            } catch (e: Exception) {
                if (version == openVersion) {
                    _state.update { it.copy(loading = false, error = e.message ?: "打开失败") }
                }
            }
        }
    }

    /** 修改参数：立即更新 UI，处理交给合并式循环（拖动过程中持续出图） */
    fun setParam(transform: (EditParameters) -> EditParameters) {
        val id = photoId ?: return
        if (_state.value.loading || _state.value.info == null || _state.value.exporting) return
        val current = _state.value.params
        val next = transform(current)
        if (next == current) return
        _state.update { it.copy(params = next) }
        edits.save(id, next)
        pendingParams.value = next
    }

    fun resetAll() {
        setParam { EditParameters() }
    }

    fun dismissMessage() = _state.update { it.copy(message = null, error = null) }

    /** 处理一组参数：需要时先 native 重解码，再跑色调管线 */
    private suspend fun processParams(p: EditParameters) {
        val version = openVersion
        // base 为 null 时（首次、或导出时已释放）必须重新解码
        val needReDecode = baseRgb16 == null || baseParams?.let { p.needsReDecode(it) } ?: true
        var data: IntArray

        if (needReDecode) {
            val d = decoder ?: return
            _state.update { it.copy(busyDecode = true) }
            data = try {
                val img = d.process(
                    halfSize = true,
                    useCameraWb = p.isWbNeutral,
                    wbMul = wbMulFor(p),
                    highlight = p.highlightRecovery,
                )
                baseW = img.width
                baseH = img.height
                img.data
            } catch (e: Exception) {
                _state.update { it.copy(busyDecode = false, error = e.message ?: "解码失败") }
                return
            }
            if (version != openVersion) return
            baseRgb16 = data
            baseParams = p
        } else {
            data = baseRgb16!!
        }

        val toned = ToneProcessor.apply(data, baseW, baseH, p)
        val bmp = withContext(Dispatchers.Default) { rgb16ToBitmap(toned, baseW, baseH) }
        val hist = withContext(Dispatchers.Default) { Histogram.compute(toned, baseW, baseH) }
        if (version != openVersion) return
        _state.update {
            if (it.exporting || it.params.needsReDecode(p)) it.copy(busyDecode = false)
            else it.copy(previewBitmap = bmp, histogram = hist, busyDecode = false)
        }
    }

    /** 色温/色调作为相对相机白平衡的偏移，避免 0 位置跳变 */
    private fun wbMulFor(p: EditParameters) =
        ColorTemperature.cameraGains(camMul, p.temperature, p.tint)

    /** 导出全尺寸成片 */
    fun export(format: ExportFormat, quality: Int) {
        val st = _state.value
        if (st.exporting || st.info == null) return
        val version = openVersion
        viewModelScope.launch {
            _state.update { it.copy(exporting = true, message = null) }
            try {
                val d = decoder ?: error("文件未打开")
                val info = st.info
                val p = st.params
                // 全尺寸导出期间释放预览，完成后重新请求当前参数的预览。
                pendingParams.value = null
                baseRgb16 = null
                baseParams = null
                _state.update { it.copy(previewBitmap = null, histogram = null) }
                val full = buildFullBitmap(d, p)
                val out = withContext(Dispatchers.Default) {
                    CropProcessor.applyOneShot(full, p.crop, 0)
                }
                try {
                    val desc = withContext(Dispatchers.Default) {
                        FileExporter.save(getApplication(), out, info.name, format, quality)
                    }
                    _state.update { it.copy(exporting = false, message = "已导出：$desc") }
                } finally {
                    out.recycle()
                }
            } catch (e: OutOfMemoryError) {
                _state.update {
                    it.copy(
                        exporting = false,
                        message = "导出失败：内存不足。可改用 JPEG 格式，或先在裁剪页裁小画面",
                    )
                }
            } catch (e: Exception) {
                _state.update { it.copy(exporting = false, message = "导出失败：${e.message}") }
            } finally {
                if (version == openVersion && _state.value.previewBitmap == null) {
                    pendingParams.value = _state.value.params
                }
            }
        }
    }

    /**
     * 全尺寸导出位图：processRows 逐行带取数 + 行级色调 + 逐行写入 Bitmap，
     * 内存峰值 = native 解码缓冲 + 1 个行带 + 全尺寸 Bitmap（无整幅 int[] 中间层）。
     */
    private suspend fun buildFullBitmap(d: RawDecoder, p: EditParameters): Bitmap {
        val tone = ToneProcessor.prepare(p)
        return d.processRows(
            halfSize = false,
            useCameraWb = p.isWbNeutral,
            wbMul = wbMulFor(p),
            highlight = p.highlightRecovery,
        ) { w, h, read ->
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val rowLen = w * 3
            val rowsPerBand = maxOf(1, (1 shl 20) / rowLen)
            val band = IntArray(rowsPerBand * rowLen)
            val argb = IntArray(rowsPerBand * w)
            var start = 0
            while (start < h) {
                val rows = minOf(rowsPerBand, h - start)
                val got = read(band, start, rows)
                if (got != rows * rowLen) error("读取解码数据失败")
                if (tone != null) {
                    for (r in 0 until rows) tone.apply(band, r * rowLen, w)
                }
                rgb16RowToArgb(band, 0, argb, rows * w)
                bmp.setPixels(argb, 0, w, 0, start, w, rows)
                start += rows
            }
            bmp
        }
    }

    override fun onCleared() {
        val d = decoder
        decoder = null
        if (d != null) {
            closeScope.launch { runCatching { d.close() } }
        }
        super.onCleared()
    }
}
