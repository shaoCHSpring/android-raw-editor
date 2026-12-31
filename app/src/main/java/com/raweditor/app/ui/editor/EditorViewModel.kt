package com.raweditor.app.ui.editor

import android.app.Application
import android.graphics.Bitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.raweditor.app.data.ExportOptions
import com.raweditor.app.data.PhotoRenderer
import com.raweditor.app.data.LibraryPhoto
import com.raweditor.app.data.PhotoEdits
import com.raweditor.app.data.RawDecoder
import com.raweditor.app.data.RawFileInfo
import com.raweditor.app.model.EditParameters
import com.raweditor.app.model.EditHistory
import com.raweditor.app.processing.ColorTemperature
import com.raweditor.app.processing.Histogram
import com.raweditor.app.processing.ToneProcessor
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
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val loading: Boolean = false,
    val error: String? = null,
    val info: RawFileInfo? = null,
    /** 当前编辑预览（8bit，半尺寸） */
    val rendered:EditParameters?=null,
    val previewBitmap: Bitmap? = null,
    val original: Bitmap? = null,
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
    @Volatile var gpuDragging=false
    private val pendingParams = MutableStateFlow<EditParameters?>(null)

    private val edits = PhotoEdits(application)
    private var history = EditHistory()
    private var photoId: String? = null
    private var decoder: RawDecoder? = null
    private var baseRgb16: IntArray? = null

    /** baseRgb16 对应的参数（用于判断是否需要重新 native 解码） */
    private var baseParams: EditParameters? = null

    /** 相机白平衡系数 [R,G,B,G2] */
    private var camMul: FloatArray = floatArrayOf(1f, 1f, 1f, 1f)

    private var baseW = 0
    private var baseH = 0
    @Volatile private var openVersion = 0

    // 关闭解码器用的独立作用域（onCleared 时 viewModelScope 已取消）
    private val closeScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    init {
        // 合并式刷新循环：拖动时连续变化被合并，始终处理最新参数
        viewModelScope.launch(Dispatchers.Default) {
            pendingParams.filterNotNull().conflate().collect { requested ->
                delay(30) // 合并连续快速变化（更短的响应间隔）
                while(gpuDragging) delay(16)
                val latest = pendingParams.value ?: return@collect
                processParams(latest)
            }
        }
    }

    private suspend fun previewDecode(d:RawDecoder,halfSize:Boolean,useCameraWb:Boolean,wbMul:FloatArray,highlight:Int):RawDecoder.ProcessedImage {
        val cap=getApplication<Application>().getSharedPreferences("editor_tools",0).getInt("previewEdge",0)
        if(cap==0)return d.process(halfSize,useCameraWb,wbMul,highlight)
        return d.processRows(halfSize,useCameraWb,wbMul,highlight){w,h,read->
            val scale=minOf(1f,cap.toFloat()/maxOf(w,h))
            val ow=maxOf(1,(w*scale).toInt());val oh=maxOf(1,(h*scale).toInt())
            val data=IntArray(ow*oh*3);val line=IntArray(w*3)
            for(y in 0 until oh){
                check(read(line,y*h/oh,1)==line.size)
                for(x in 0 until ow)for(i in 0..2)data[(y*ow+x)*3+i]=line[(x*w/ow)*3+i]
            }
            RawDecoder.ProcessedImage(data,ow,oh)
        }
    }

    fun open(photo: LibraryPhoto) {
        held=null
        history = EditHistory()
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
                decoder = d
                val info = d.info(photo.name)
                if (version != openVersion) return@launch
                // 初始解码：半尺寸 + 相机白平衡 + 高光恢复模式 2
                // libraw 输出已应用旋转标记（竖拍照片已直立、宽高已互换），以返回的真实尺寸为准
                val initial = previewDecode(d,
                    halfSize = true,
                    useCameraWb = true,
                    wbMul = FloatArray(4),
                    highlight = p.highlightRecovery,
                )
                val appliedWb = d.cameraWb() ?: error("读取白平衡失败")
                if (version != openVersion) return@launch
                camMul = appliedWb
                val original = withContext(Dispatchers.Default) {
                    rgb16ToBitmap(initial.data, initial.width, initial.height)
                }
                if (version != openVersion) return@launch
                val img = if (p.isWbNeutral) initial else previewDecode(d,
                    halfSize = true, useCameraWb = false, wbMul = wbMulFor(p),
                    highlight = p.highlightRecovery,
                )
                if (version != openVersion) return@launch
                baseRgb16 = img.data
                baseW = img.width
                baseH = img.height
                baseParams = p
                val toned = ToneProcessor.apply(img.data, baseW, baseH, p)
                val bmp = if (toned === initial.data) original else withContext(Dispatchers.Default) { rgb16ToBitmap(toned, img.width, img.height) }
                val hist = withContext(Dispatchers.Default) { Histogram.compute(toned, baseW, baseH) }
                if (version != openVersion) return@launch
                _state.update {
                    it.copy(
                        loading = false,
                        info = info,
                        params = p,
                        previewBitmap = bmp, rendered=p,
                        original = original,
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

    /** 长按对比仅改变预览与界面，退出后还原，不写入历史和存储。 */
    private var held:EditParameters?=null
    fun hold(active:Boolean) {
        if(active) held=state.value.params else {
            val restore=held ?: return
            held=null
            _state.update { it.copy(params=restore) }
            pendingParams.value=restore
        }
    }

    fun steps() = history.snapshots(held ?: state.value.params)
    fun position() = history.position
    fun jumpTo(i:Int) {
        val id=photoId ?: return
        if(state.value.exporting || held!=null) return
        commit(id,history.jump(state.value.params,i))
    }

    fun auto(action:String) {
        val image=state.value.original ?: return
        val version=openVersion
        val params=state.value.params
        viewModelScope.launch {
            val next=withContext(Dispatchers.Default) {
                val ratio=minOf(1.0,640.0/maxOf(image.width,image.height))
                val w=maxOf(1,(image.width*ratio).toInt());val h=maxOf(1,(image.height*ratio).toInt())
                val sample=Bitmap.createScaledBitmap(image,w,h,true)
                val pixels=IntArray(w*h)
                sample.getPixels(pixels,0,w,0,0,w,h)
                if(sample!==image) sample.recycle()
                if(action=="水平") {
                    val angle=com.raweditor.app.processing.AutoAdjust.level(pixels,w,h)
                    angle?.let {
                        val crop=params.crop
                        params.copy(crop=crop.copy(angle=if(crop.flipH xor crop.flipV) -it else it))
                    }
                } else com.raweditor.app.processing.AutoAdjust.tune(params,pixels,action=="调色")
            }
            if(version!=openVersion || state.value.params!=params || held!=null || state.value.exporting) return@launch
            if(next!=null) setParam { next }
            _state.update { it.copy(message=if(next==null) "未找到可靠的水平线，请手动拉直" else "已自动"+action) }
        }
    }

    fun setParam(transform: (EditParameters) -> EditParameters) {
        val id = photoId ?: return
        if (_state.value.loading || _state.value.info == null || _state.value.exporting) return
        val current = _state.value.params
        val next = transform(current)
        if (next == current) return
        if(held!=null) {
            _state.update { it.copy(params=next) }
            pendingParams.value=next
            return
        }
        history.record(current, next)
        commit(id, next)
    }

    fun beginGesture() = history.begin()

    fun endGesture() {
        history.end(_state.value.params)
        _state.update { it.copy(canUndo = history.canUndo, canRedo = history.canRedo) }
    }

    fun stepHistory(redo: Boolean) {
        val id = photoId ?: return
        val s = _state.value
        if (s.loading || s.exporting || s.info == null) return
        val next = if (redo) history.redo(s.params) else history.undo(s.params)
        commit(id, next ?: return)
    }

    private fun commit(id: String, next: EditParameters) {
        _state.update { it.copy(params = next, canUndo = history.canUndo, canRedo = history.canRedo) }
        edits.save(id, next)
        pendingParams.value = next
    }

    /** 取样和选区预览都基于当前白平衡、尚未应用其他编辑的图像。 */
    fun maskSample(x: Float, y: Float): Int? {
        val data = baseRgb16 ?: return null
        val w = baseW; val h = baseH
        if (w <= 0 || h <= 0 || data.size < w*h*3) return null
        val i = ((y*h).toInt().coerceIn(0,h-1)*w+(x*w).toInt().coerceIn(0,w-1))*3
        return (data[i] shr 8 shl 16) or (data[i+1] shr 8 shl 8) or (data[i+2] shr 8)
    }

    fun pickWhite(x: Float, y: Float): Boolean {
        val bmp = state.value.original ?: return false
        if (state.value.exporting || x !in 0f..1f || y !in 0f..1f) return false
        val cx = (x * bmp.width).toInt().coerceAtMost(bmp.width - 1)
        val cy = (y * bmp.height).toInt().coerceAtMost(bmp.height - 1)
        var r = 0f; var g = 0f; var b = 0f; var n = 0
        for (j in maxOf(0, cy-4)..minOf(bmp.height-1, cy+4)) {
            for (i in maxOf(0, cx-4)..minOf(bmp.width-1, cx+4)) {
                val c = bmp.getPixel(i, j)
                r += android.graphics.Color.red(c)
                g += android.graphics.Color.green(c)
                b += android.graphics.Color.blue(c)
                n++
            }
        }
        val wb = ColorTemperature.neutralize(r/n, g/n, b/n)
        if (wb == null) {
            _state.update { it.copy(message = "取样太暗或太亮，请重选灰白区域") }
            return false
        }
        setParam { it.copy(temperature = wb.first, tint = wb.second) }
        _state.update { it.copy(message = "已估算白平衡，可微调色温和色调") }
        return true
    }

    fun notifyCopied() = _state.update { it.copy(message = "参数已复制") }

    fun resetAll() {
        setParam { EditParameters() }
    }

    fun dismissMessage() = _state.update { it.copy(message = null, error = null) }

    /** 处理一组参数：需要时先 native 重解码，再跑色调管线 */
    private suspend fun processParams(p: EditParameters) {
        val version = openVersion
        // base 为 null 时（首次、或导出时已释放）必须重新解码
        val cached = baseRgb16
        val needReDecode = cached == null || baseParams?.let { p.needsReDecode(it) } ?: true
        var data: IntArray

        if (needReDecode) {
            val d = decoder ?: return
            _state.update { it.copy(busyDecode = true) }
            data = try {
                val img = previewDecode(d,
                    halfSize = true,
                    useCameraWb = p.isWbNeutral,
                    wbMul = wbMulFor(p),
                    highlight = p.highlightRecovery,
                )
                if (version != openVersion) return
                baseW = img.width
                baseH = img.height
                img.data
            } catch (e: Exception) {
                if (version != openVersion) return
                _state.update { it.copy(busyDecode = false, error = e.message ?: "解码失败") }
                return
            }
            if (version != openVersion) return
            baseRgb16 = data
            baseParams = p
        } else {
            data = cached ?: return
        }

        val toned = ToneProcessor.apply(data, baseW, baseH, p)
        val bmp = withContext(Dispatchers.Default) { rgb16ToBitmap(toned, baseW, baseH) }
        val hist = withContext(Dispatchers.Default) { Histogram.compute(toned, baseW, baseH) }
        if (version != openVersion) return
        _state.update {
            if (it.exporting || it.params != p) it.copy(busyDecode = false)
            else it.copy(previewBitmap = bmp, rendered=p, histogram = hist, busyDecode = false)
        }
    }

    /** 色温/色调作为相对相机白平衡的偏移，避免 0 位置跳变 */
    private fun wbMulFor(p: EditParameters) =
        ColorTemperature.cameraGains(camMul, p.temperature, p.tint)

    /** 导出全尺寸成片 */
    fun replay(){
        val current=state.value
        if(current.loading || current.exporting || current.info==null)return
        val d=decoder?:return
        val steps=(listOf(EditParameters())+steps().take(position()+1)).fold(mutableListOf<EditParameters>()){list,p->
            if(list.lastOrNull()!=p)list.add(p)
            list
        }
        if(steps.size<2){_state.update{it.copy(message="请先做一次调色调整")};return}
        _state.update{it.copy(exporting=true)}
        com.raweditor.app.data.ExportService.launch(getApplication(),{
            _state.update{it.copy(exporting=false,message="请等待其他导出任务结束")}
        }){
            try{
                val saved=com.raweditor.app.data.EditReplay.save(getApplication(),d,steps){i,n->progress(i,n)}
                result="已保存回放到 $saved"
            }catch(e:Exception){result="回放失败 · "+e.message}
            catch(e:OutOfMemoryError){result="回放失败 · 内存不足"}
            finally{_state.update{it.copy(exporting=false,message=result)}}
        }
    }

    fun export(options: ExportOptions) {
        val st = _state.value
        if (st.exporting || st.info == null || held!=null) return
        val version = openVersion
        _state.update { it.copy(exporting = true, message = null) }
        com.raweditor.app.data.ExportService.launch(getApplication(),{
            _state.update { it.copy(exporting=false,message="无法启动导出，请稍后再试") }
        }) {
            progress(0,1)
            try {
                val d = decoder ?: error("文件未打开")
                val info = st.info
                val p = st.params
                // 全尺寸导出期间释放预览，完成后重新请求当前参数的预览。
                pendingParams.value = null
                baseRgb16 = null
                baseParams = null
                _state.update { it.copy(previewBitmap = null, histogram = null) }
                val desc = PhotoRenderer.export(getApplication(), d, info, p, options, wbMulFor(p))
                result="已导出 1 张照片"
                if(options.share) com.raweditor.app.data.ExportService.shares.trySend(arrayListOf(desc.uri))
                if(version==openVersion) _state.update { it.copy(exporting = false, message = "已导出：${desc.description}") }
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

    fun leave() {
        ++openVersion
        held=null
        history = EditHistory()
        photoId = null
        pendingParams.value = null
        baseRgb16 = null
        baseParams = null
        _state.value = EditorUiState()

        val d = decoder
        decoder = null
        if (d != null) {
            closeScope.launch { runCatching { d.close() } }
        }
    }

    override fun onCleared() {
        leave()
        super.onCleared()
    }
}
