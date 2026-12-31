package com.raweditor.app.data

import android.content.Context
import android.graphics.*
import android.media.*
import android.os.Environment
import android.os.Build
import android.provider.MediaStore
import android.content.ContentValues
import com.raweditor.app.model.EditParameters
import kotlinx.coroutines.*
import java.io.File

/** Encode the retained edit states in order, without a microphone, screen capture or audio track. */
object EditReplay {
    private const val N=720
    private const val FPS=10
    suspend fun save(ctx:Context,decoder:RawDecoder,history:List<EditParameters>,progress:(Int,Int)->Unit)=withContext(Dispatchers.Default){
        val tmp=File.createTempFile("replay",".mp4",ctx.cacheDir)
        try{
            encode(tmp,decoder,history,progress)
            val name="RAW_${System.currentTimeMillis()}.mp4"
            if(Build.VERSION.SDK_INT>=29){
                val resolver=ctx.contentResolver
                val values=ContentValues().apply{
                    put(MediaStore.Video.Media.DISPLAY_NAME,name)
                    put(MediaStore.Video.Media.MIME_TYPE,"video/mp4")
                    put(MediaStore.Video.Media.RELATIVE_PATH,"Movies/CanonRawEditor")
                    put(MediaStore.Video.Media.IS_PENDING,1)
                }
                val uri=requireNotNull(resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI,values))
                var done=false
                try{
                    requireNotNull(resolver.openOutputStream(uri)).use{out->tmp.inputStream().use{it.copyTo(out)}}
                    values.clear();values.put(MediaStore.Video.Media.IS_PENDING,0)
                    check(resolver.update(uri,values,null,null)>0)
                    done=true
                }finally{if(!done)resolver.delete(uri,null,null)}
                "Movies/CanonRawEditor/$name"
            }else tmp.copyTo(File(ctx.getExternalFilesDir(Environment.DIRECTORY_MOVIES),name)).absolutePath
        }finally{tmp.delete()}
    }

    private suspend fun encode(file:File,d:RawDecoder,states:List<EditParameters>,progress:(Int,Int)->Unit){
        val format=MediaFormat.createVideoFormat("video/avc",N,N).apply{
            setInteger(MediaFormat.KEY_FRAME_RATE,FPS)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL,1)
            setInteger(MediaFormat.KEY_BIT_RATE,3000000)
            setInteger(MediaFormat.KEY_COLOR_FORMAT,MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
        }
        val codec=MediaCodec.createEncoderByType("video/avc")
        val mux=MediaMuxer(file.path,MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var track=-1
        var frame=0
        val info=MediaCodec.BufferInfo()
        fun drain(wait:Long):Boolean{
            val i=codec.dequeueOutputBuffer(info,wait)
            if(i==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED){
                track=mux.addTrack(codec.outputFormat)
                mux.start()
            }else if(i>=0){
                if(info.size>0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG==0)
                    mux.writeSampleData(track,requireNotNull(codec.getOutputBuffer(i)),info)
                codec.releaseOutputBuffer(i,false)
                return info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM!=0
            }
            return false
        }
        fun enqueue(rgb:IntArray?){
            var index=-1
            var tries=0
            while(index<0){
                check(++tries<500){"视频编码超时"}
                drain(0)
                index=codec.dequeueInputBuffer(10000)
            }
            val pts=frame++*1000000L/FPS
            if(rgb==null){codec.queueInputBuffer(index,0,0,pts,MediaCodec.BUFFER_FLAG_END_OF_STREAM);return}
            val image=codec.getInputImage(index) ?: error("此设备编码器不支持 YUV 输入")
            val planes=image.planes
            val buffers=planes.map{it.buffer}
            val stride=planes.map{it.rowStride};val step=planes.map{it.pixelStride}
            for(y in 0 until N)for(x in 0 until N){
                val c=rgb[y*N+x];val r=c shr 16 and 255;val g=c shr 8 and 255;val b=c and 255
                buffers[0].put(y*stride[0]+x*step[0],(16+((66*r+129*g+25*b+128) shr 8)).toByte())
                if((x or y) and 1==0){
                    buffers[1].put(y/2*stride[1]+x/2*step[1],(128+((-38*r-74*g+112*b+128) shr 8)).toByte())
                    buffers[2].put(y/2*stride[2]+x/2*step[2],(128+((112*r-94*g-18*b+128) shr 8)).toByte())
                }
            }
            codec.queueInputBuffer(index,0,N*N*3/2,pts,0)
        }
        val pixels=IntArray(N*N)
        val bmp=Bitmap.createBitmap(N,N,Bitmap.Config.ARGB_8888)
        try{
            codec.configure(format,null,null,MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            val canvas=Canvas(bmp)
            val paint=Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            for((i,p) in states.withIndex()){
                currentCoroutineContext().ensureActive()
                progress(i,states.size)
                val img=PhotoRenderer.frame(d,p,N)
                canvas.drawColor(0xff101415.toInt())
                val scale=minOf(688f/img.width,592f/img.height)
                val x=(N-img.width*scale)/2;val y=(648-img.height*scale)/2
                canvas.drawBitmap(img,null,RectF(x,y,N-x,648-y),paint)
                img.recycle()
                paint.color=0xffa1dfd2.toInt()
                paint.textSize=21f
                canvas.drawText("${i+1} / ${states.size}",20f,679f,paint)
                val label=p.recipe()
                paint.textSize*=minOf(1f,545f/paint.measureText(label))
                canvas.drawText(label,132f,679f,paint)
                canvas.drawRect(0f,712f,N*(i+1f)/states.size,720f,paint)
                bmp.getPixels(pixels,0,N,0,0,N,N)
                repeat(if(i==states.lastIndex)15 else 8){enqueue(pixels)}
            }
            enqueue(null)
            var tries=0
            while(!drain(10000))check(++tries<500){"写入视频超时"}
            mux.stop()
        }finally{
            bmp.recycle()
            runCatching{codec.stop()};codec.release();mux.release()
        }
    }
}
