package com.raweditor.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.raweditor.app.model.EditParameters
import com.raweditor.app.processing.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import kotlin.math.roundToInt

object PhotoRenderer {
    // 缩略图缺失时逐张重建，与整批导出串行，避免多份 RAW 缓冲同时驻留。
    val queue = Mutex()

    suspend fun <T> withPhoto(photo: LibraryPhoto, block: suspend (RawDecoder) -> T): T {
        val d = RawDecoder.open(photo.storedPath)
        return try { block(d) } finally { withContext(NonCancellable) { d.close() } }
    }

    private suspend fun gains(d: RawDecoder, p: EditParameters): FloatArray {
        if (p.isWbNeutral) return FloatArray(4)
        d.processRows(true, true, FloatArray(4), p.highlightRecovery) { _, _, _ -> Unit }
        return ColorTemperature.cameraGains(d.cameraWb() ?: error("白平衡读取失败"), p.temperature, p.tint)
    }

    suspend fun export(context: Context, decoder: RawDecoder, info: RawFileInfo,
        params: EditParameters, options: ExportOptions, wb: FloatArray? = null): SavedPhoto {
        val before=if(options.comparison) render(decoder,EditParameters(crop=params.crop),FloatArray(4),true,2048) else null
        val rendered = render(decoder, params, wb ?: gains(decoder, params), false)
        var result = rendered
        return try {
            withContext(Dispatchers.Default) {
                result = FileExporter.finish(rendered, options.copy(recipe=params.recipe()), info,before)
                FileExporter.save(context, result, info, options)
            }
        } finally { result.recycle();before?.recycle() }
    }

    suspend fun frame(d:RawDecoder,p:EditParameters,edge:Int)=render(d,p,gains(d,p),true,edge)

    suspend fun collage(ctx:Context,photos:List<LibraryPhoto>,opts:ExportOptions,proof:Boolean,
        tick:suspend (Int)->Unit={}):Pair<Bitmap,RawFileInfo> {
        val cols=opts.design.columns
        val rows=(photos.size+cols-1)/cols
        val side=if(proof)640 else (opts.longEdge.takeIf{it>0}?:3240).coerceIn(256,4096)
        val cell=side/maxOf(rows,cols)
        val gap=maxOf(1,cell/65)
        val out=Bitmap.createBitmap(cols*cell,rows*cell,Bitmap.Config.ARGB_8888)
        val canvas=android.graphics.Canvas(out)
        canvas.drawColor(android.graphics.Color.WHITE)
        val paint=android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
        val edits=PhotoEdits(ctx)
        photos.forEachIndexed{i,photo->
            tick(i)
            val p=edits.read(photo.id)
            val b=if(proof)thumbnail(ctx,photo,p) else withPhoto(photo){frame(it,p,cell*2)}
            val r=i/cols;val col=i%cols
            val n=minOf(cols,photos.size-r*cols)
            val x=(cols-n)*cell/2+col*cell;val y=r*cell
            val s=minOf(b.width,b.height);val left=(b.width-s)/2;val top=(b.height-s)/2
            canvas.drawBitmap(b,android.graphics.Rect(left,top,left+s,top+s),android.graphics.Rect(x+gap,y+gap,x+cell-gap,y+cell-gap),paint)
            if(!proof)b.recycle()
        }
        val meta=RawFileInfo(out.width,out.height,0,0,0,0,3,"Collage","")
        return out to meta
    }

    suspend fun sample(photo:LibraryPhoto,p:EditParameters)=queue.withLock {
        withPhoto(photo) { d ->
            val info=d.info(photo.name)
            val before=render(d,EditParameters(),FloatArray(4),true)
            Triple(render(d,p.copy(crop=com.raweditor.app.model.CropState()),gains(d,p),true),before,info)
        }
    }

    private suspend fun render(d: RawDecoder, p: EditParameters, wb: FloatArray, small: Boolean,edge:Int=512): Bitmap {
        val tone = withContext(Dispatchers.Default) { ToneProcessor.prepare(p) }
        val src = d.processRows(small, p.isWbNeutral, wb, p.highlightRecovery) { w, h, read ->
            val scale = if (small) minOf(1.0, edge.toDouble() / maxOf(w,h)) else 1.0
            val ow = (w * scale).roundToInt().coerceAtLeast(1)
            val oh = (h * scale).roundToInt().coerceAtLeast(1)
            val bmp = Bitmap.createBitmap(ow, oh, Bitmap.Config.ARGB_8888)
            val rows = if (small) 1 else maxOf(1, (1 shl 20) / (w * 3))
            val band = IntArray(w * 3 * rows)
            val neighbors = if (p.finish.detail) IntArray(w*3*(rows+2)) else null
            val argb = IntArray(ow * rows)
            val local = LocalTone.build(w, h, p) { line, index ->
                check(read(line, index, 1) == w * 3)
            }
            val effects = if (p.finish.effects) FilmEffects(p,ow,oh) else null
            val masks = MaskProcessor.build(p, w, h)
            var y = 0
            while (y < oh) {
                val n = minOf(rows, oh - y)
                val start = y*h/oh
                if (neighbors == null) {
                    check(read(band, start, n) == w * 3 * n) { "读取解码数据失败" }
                } else {
                    val first = maxOf(0,start-1)
                    val count = minOf(h,start+n+1)-first
                    check(read(neighbors,first,count) == w*3*count)
                    DetailFilter.render(neighbors,start-first,band,0,w,n,count,p.finish)
                }
                masks?.apply(band, 0, y * h / oh, n)
                local?.apply(band, 0, y * h / oh, n)
                if (ow < w) {
                    for (x in 0 until ow) {
                        val offset = (x * w / ow) * 3
                        for (c in 0..2) band[x * 3 + c] = band[offset + c]
                    }
                }
                tone?.apply(band, 0, ow * n)
                effects?.apply(band,0,y,n)
                rgb16RowToArgb(band, 0, argb, ow * n)
                bmp.setPixels(argb, 0, ow, 0, y, ow, n)
                y += n
            }
            bmp
        }
        return withContext(Dispatchers.Default) { CropProcessor.applyOneShot(src, p.crop, 0) }
    }

    fun cache(context: Context, id: String) = File(context.cacheDir, "adjusted-${id.filter { it.isLetterOrDigit() || it == '_' }}.jpg")

    suspend fun thumbnail(context: Context, photo: LibraryPhoto, params: EditParameters): Bitmap =
        withContext(Dispatchers.IO) {
            val file = cache(context, photo.id)
            if (file.isFile) BitmapFactory.decodeFile(file.path)?.let { return@withContext it }
            queue.withLock {
                ensureActive()
                val bmp = withPhoto(photo) { d -> render(d, params, gains(d, params), true) }
                ensureActive()
                runCatching {
                    val tmp = File.createTempFile("thumb", ".jpg", context.cacheDir)
                    try {
                        val ok = tmp.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 92, it) }
                        if (ok && PhotoEdits(context).read(photo.id) == params) tmp.renameTo(file)
                    } finally { tmp.delete() }
                }
                bmp
            }
        }
}
