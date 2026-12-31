package com.raweditor.app.data

import android.content.ContentValues
import android.content.Context
import android.graphics.*
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.raweditor.app.processing.Png16
import java.io.File
import java.io.OutputStream
import kotlin.math.roundToInt

enum class ExportFormat(val label: String, val ext: String) {
    Jpeg("JPEG（8bit，体积小）", "jpg"),
    Png("PNG（8bit，无损）", "png"),
}

enum class FrameStyle(val label: String) { None("无"), White("白框"), Black("黑框"), Dominant("主色"), Blur("柔焦"), Card("作品卡"), Chrome("青影"), Range("赤点"), Film("底片"), Glass("雾玻璃"), Instant("拍立得"), Palette("五色卡"), Recipe("调色卡") }

data class SavedPhoto(val description:String,val uri:android.net.Uri)
data class ExportOptions @JvmOverloads constructor(
    val format: ExportFormat, val quality: Int, val longEdge: Int = 0,
    val name: String = "", val watermark: String = "", val exif: Boolean = true,
    val number: Int = 0, val frame: FrameStyle = FrameStyle.None, val share:Boolean=false,
    val stamp:Bitmap?=null, val comparison:Boolean=false,
    val design:Design=Design(),val recipe:String="",val proof:Boolean=false,
) {
    fun filename(original: String): String {
        val stem = name.trim().ifBlank { original.substringBeforeLast('.') + "_edited" }
            .map { if (it.code < 32 || it in "/\\:*?\"<>|") '_' else it }.joinToString("")
            .trim(' ', '.').take(56).ifBlank { "RAW" }
        val suffix = if (number > 0) "_" + number.toString().padStart(3, '0') else ""
        return stem + suffix + "." + format.ext
    }
}

object FileExporter {
    fun save(context: Context, bitmap: Bitmap, info: RawFileInfo, options: ExportOptions): SavedPhoto {
        val name = options.filename(info.name)
        val jpeg = options.format == ExportFormat.Jpeg
        fun encode(out: OutputStream) {
            if(jpeg && options.design.target>0)return limitedJpeg(bitmap,out,options,info)
            val exif = if (options.exif) PhotoExif.encode(info, bitmap.width, bitmap.height) else null
            if (jpeg) {
                val stream = if (exif == null) out else PhotoExif.JpegStream(out, exif)
                check(bitmap.compress(Bitmap.CompressFormat.JPEG, options.quality, stream)) { "JPEG 编码失败" }
            } else Png16.write(out, bitmap, exif)
        }
        if (Build.VERSION.SDK_INT < 29) {
            val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_PICTURES), "CanonRawEditor")
            dir.mkdirs()
            var file = File(dir, name)
            var n = 1
            while (!file.createNewFile()) {
                file = File(dir, name.substringBeforeLast('.') + "_${n++}." + options.format.ext)
            }
            var complete = false
            try {
                file.outputStream().buffered().use { encode(it) }
                complete = true
                return SavedPhoto("应用目录/Android/data/${context.packageName}/files/Pictures/CanonRawEditor/${file.name}",
                    androidx.core.content.FileProvider.getUriForFile(context,context.packageName+".exports",file))
            } finally { if (!complete) file.delete() }
        }
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, if (jpeg) "image/jpeg" else "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/CanonRawEditor")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: error("无法写入相册")
        var complete = false
        try {
            resolver.openOutputStream(uri)?.buffered()?.use { encode(it) } ?: error("无法打开输出流")
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            check(resolver.update(uri, values, null, null) > 0) { "相册保存失败" }
            complete = true
            val actual = runCatching {
                resolver.query(uri, arrayOf(MediaStore.Images.Media.DISPLAY_NAME), null, null, null)
                    ?.use { if (it.moveToFirst()) it.getString(0) else null }
            }.getOrNull()
            return SavedPhoto("相册/Pictures/CanonRawEditor/${actual ?: name}",uri)
        } finally { if (!complete) runCatching { resolver.delete(uri, null, null) } }
    }

    /** 消费裁剪后的位图，按长边等比缩小，最后绘制水印。 */
    fun finish(input: Bitmap, options: ExportOptions, info: RawFileInfo, before:Bitmap?=null): Bitmap {
        val src=if((before!=null || options.stamp!=null) && !input.isMutable)
            input.copy(Bitmap.Config.ARGB_8888,true).also { input.recycle() } else input
        if(before!=null) drawSplit(src,before)
        val result=decorate(src,options,info)
        options.stamp?.let { stamp ->
            val ratio=if(options.frame==FrameStyle.None)0f else options.design.border
            val extra=options.footer()
            val base=minOf(result.width/(1+ratio*2),result.height/(1+ratio+extra))
            val m=base*ratio
            val bottom=result.height-base*extra
            val unit=minOf(result.width-2*m,bottom-m)
            val scale=minOf(unit*.25f/stamp.width,unit*.12f/stamp.height)
            val x=m+unit*.04f
            val y=bottom-unit*.04f
            Canvas(result).drawBitmap(stamp,null,RectF(x,y-stamp.height*scale,x+stamp.width*scale,y),Paint(Paint.FILTER_BITMAP_FLAG))
        }
        return socialCanvas(result,options.design,options.proof)
    }

    private fun decorate(input: Bitmap, options: ExportOptions, info: RawFileInfo): Bitmap {
        if (options.frame != FrameStyle.None) return framePhoto(input,options,info)
        val edge = maxOf(input.width, input.height)
        val ratio = if (options.longEdge in 1 until edge) options.longEdge.toDouble() / edge else 1.0
        val mark = options.watermark.trim()
        if (ratio == 1.0 && (mark.isEmpty() || input.isMutable)) {
            if (mark.isNotEmpty()) drawMark(input, mark)
            return input
        }
        val out = Bitmap.createBitmap((input.width * ratio).roundToInt().coerceAtLeast(1),
            (input.height * ratio).roundToInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(input, null, Rect(0, 0, out.width, out.height), Paint(Paint.FILTER_BITMAP_FLAG))
        input.recycle()
        if (mark.isNotEmpty()) drawMark(out, mark)
        return out
    }

    private fun ExportOptions.footer()=when(frame){
        FrameStyle.None->0f
        FrameStyle.Palette,FrameStyle.Recipe,FrameStyle.Card,FrameStyle.Instant->.21f
        else->.12f
    }+(if(design.author.isNotBlank() && frame!=FrameStyle.Instant).046f else 0f)
    private fun framePhoto(input: Bitmap, options: ExportOptions, info: RawFileInfo): Bitmap {
        val card=options.frame==FrameStyle.Card
        val d=options.design
        val style=options.frame
        val colors=if(style==FrameStyle.Palette)palette(input) else null
        val bg=runCatching{Color.parseColor("#"+d.background)}.getOrNull() ?: when(style) {
            FrameStyle.Chrome->0xffe3ebe4.toInt()
            FrameStyle.Range,FrameStyle.Instant,FrameStyle.Palette,FrameStyle.Recipe->0xfffaf9f4.toInt()
            FrameStyle.White,FrameStyle.Card -> Color.WHITE
            FrameStyle.Dominant -> dominant(input)
            else -> Color.rgb(20,21,23)
        }
        val white=Color.red(bg)*299+Color.green(bg)*587+Color.blue(bg)*114>142000
        val short=minOf(input.width,input.height)
        val margin=short*d.border
        val footer=short*options.footer()
        val width = input.width+2*margin
        val height = input.height+margin+footer
        val scale = if (options.longEdge>0) minOf(1f, options.longEdge/maxOf(width,height)) else 1f
        val out = Bitmap.createBitmap(maxOf(1,(width*scale).roundToInt()),
            maxOf(1,(height*scale).roundToInt()),Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(bg)
        if(style==FrameStyle.Blur || style==FrameStyle.Glass) {
            val tiny=Bitmap.createScaledBitmap(input,22,22,true)
            val z=maxOf(out.width.toFloat()/input.width,out.height.toFloat()/input.height)
            val x=(out.width-input.width*z)/2; val y=(out.height-input.height*z)/2
            canvas.drawBitmap(tiny,null,RectF(x,y,out.width-x,out.height-y),Paint(Paint.FILTER_BITMAP_FLAG))
            canvas.drawColor(if(style==FrameStyle.Glass) 0x991b2940.toInt() else 0x80000000.toInt())
            if(tiny!==input) tiny.recycle()
        }
        val rect = RectF(margin*scale,margin*scale,(margin+input.width)*scale,(margin+input.height)*scale)
        val unit=short*.035f*scale
        val radius=short*d.radius*scale
        val brush=Paint(Paint.ANTI_ALIAS_FLAG)
        if(style==FrameStyle.Glass){
            brush.color=0x40ffffff
            canvas.drawRoundRect(RectF(unit*.2f,unit*.2f,out.width-unit*.2f,out.height-unit*.2f),unit,unit,brush)
        }
        if(d.depth>0){
            brush.color=Color.BLACK
            brush.setShadowLayer(unit*d.depth,0f,unit*.25f,0x80000000.toInt())
            canvas.drawRoundRect(rect,radius,radius,brush)
            brush.clearShadowLayer()
        }
        canvas.save()
        if(radius>0)canvas.clipPath(Path().apply{addRoundRect(rect,radius,radius,Path.Direction.CW)})
        canvas.drawBitmap(input,null,rect,Paint(Paint.FILTER_BITMAP_FLAG))
        canvas.restore()
        if(style==FrameStyle.Film){
            brush.color=0xffdedad0.toInt()
            for(j in 0..21){
                val y=rect.top+rect.height()*(j+.25f)/22
                for(x in listOf(rect.left/2,out.width-rect.left/2))
                    canvas.drawRoundRect(RectF(x-rect.left*.26f,y,x+rect.left*.26f,y+rect.height()*.023f),unit*.1f,unit*.1f,brush)
            }
        }
        input.recycle()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        fun line(text: String, x: Float, baseline: Float, limit: Float, bold: Boolean, right: Boolean=false) {
            if (text.isBlank()) return
            val font=when(d.font){1->Typeface.SERIF;2->Typeface.MONOSPACE;else->if(style==FrameStyle.Chrome || style==FrameStyle.Film)Typeface.MONOSPACE else Typeface.DEFAULT}
            paint.typeface=Typeface.create(font,if(bold)Typeface.BOLD else Typeface.NORMAL)
            paint.textAlign = if (right) Paint.Align.RIGHT else Paint.Align.LEFT
            paint.color = if (white) Color.BLACK else Color.WHITE
            paint.alpha = if (bold) 240 else 178
            paint.textSize = unit * (if (bold) .87f else .69f)
            paint.textSize *= minOf(1f,limit/paint.measureText(text).coerceAtLeast(.01f))
            canvas.drawText(text,x,baseline,paint)
        }
        val camera = if (info.model.startsWith(info.make,true)) info.model else
            (info.make+" "+info.model).trim()
        val params = buildList {
            if (info.focalLenMm10>0) add(info.focalText)
            if (info.aperture100>0) add("f/"+(info.aperture100/100f).toString().removeSuffix(".0"))
            val us = info.shutterMicros
            if (us>0) add(if (us<1000000) "1/"+(1000000f/us).roundToInt()+"s" else "${us/1000000f}s")
            else if (info.shutterMs>0) add(info.shutterText)
            if (info.iso>0) add("ISO ${info.iso}")
        }.joinToString("    ")
        val title = camera.ifBlank { info.lens }
        if(style==FrameStyle.Palette && colors!=null){
            for(i in colors.indices){
                brush.color=colors[i]
                canvas.drawRect(rect.left+rect.width()*i/5,rect.bottom+.5f*unit,rect.left+rect.width()*(i+1)/5,rect.bottom+2*unit,brush)
            }
        }
        if(style==FrameStyle.Range){
            brush.color=Color.rgb(195,40,33)
            canvas.drawCircle(rect.centerX(),rect.bottom+unit*1.75f,.32f*unit,brush)
        }
        if(style==FrameStyle.Chrome){
            brush.color=0xff297468.toInt()
            canvas.drawRect(rect.left,rect.bottom,rect.right,rect.bottom+unit*.12f,brush)
        }
        if(style==FrameStyle.Recipe){
            line("EDIT   /   "+options.recipe,rect.left,rect.bottom+unit*1.55f,rect.width(),true)
        }
        if(style==FrameStyle.Instant){
            line(d.author.ifBlank { options.name.ifBlank {info.name.substringBeforeLast('.')} },rect.left,rect.bottom+unit*3.5f,rect.width(),true)
        }else{
        if(d.author.isNotBlank())line("© "+d.author,rect.left,out.height-unit*.54f,rect.width(),false)
        if(style==FrameStyle.Palette || style==FrameStyle.Recipe){canvas.save();canvas.translate(0f,unit*2.4f)}
        if(card) {
            val date=if(info.capturedAt>0) java.text.SimpleDateFormat("yyyy.MM.dd",java.util.Locale.US).format(java.util.Date(info.capturedAt)) else ""
            line(options.name.ifBlank { info.name.substringBeforeLast('.') },rect.left,rect.bottom+unit*1.5f,rect.width()*.67f,true)
            line(date,rect.right,rect.bottom+unit*1.5f,rect.width()*.28f,false,true)
            paint.color=0x33222222
            paint.strokeWidth=unit*.028f
            canvas.drawLine(rect.left,rect.bottom+2*unit,rect.right,rect.bottom+2*unit,paint)
            canvas.save()
            canvas.translate(0f,unit*2.15f)
        }
        if(d.alignment!=0){
            val equipment=listOf(camera,info.lens).filter{it.isNotBlank()}.joinToString("   ")
            line(if(d.alignment==1)params else equipment,rect.left,rect.bottom+unit*1.36f,rect.width(),true)
            line(if(d.alignment==1)equipment else params,rect.left,rect.bottom+unit*2.56f,rect.width(),false)
        }else{
        val baseline = rect.bottom+unit*(if (camera.isBlank() || info.lens.isBlank()) 1.98f else 1.52f)
        line(title,rect.left,baseline,rect.width()*.46f,true)
        if (camera.isNotBlank()) line(info.lens,rect.left,rect.bottom+unit*2.52f,rect.width()*.46f,false)
        line(params,rect.right,rect.bottom+unit*1.98f,rect.width()*(if (title.isEmpty()) .95f else .50f),true,true)
        }
        if(card || style==FrameStyle.Palette || style==FrameStyle.Recipe) canvas.restore()
        }
        if (options.watermark.isNotBlank()) {
            canvas.save()
            canvas.translate(rect.left,rect.top)
            drawMark(out,options.watermark.trim(),canvas,rect.width(),rect.height())
            canvas.restore()
        }
        return out
    }

    private fun drawMark(out: Bitmap, mark: String, canvas: Canvas = Canvas(out),
        width: Float = out.width.toFloat(), height: Float = out.height.toFloat()) {
        val short = minOf(width,height)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textAlign = Paint.Align.RIGHT
            textSize = short * .042f
            textSize *= minOf(1f, width * .63f / measureText(mark).coerceAtLeast(1f))
            setShadowLayer(textSize * .12f, 0f, textSize * .04f, Color.BLACK)
        }
        canvas.drawText(mark, width - short * .04f,
            height - short * .04f - paint.descent(), paint)
    }
}
