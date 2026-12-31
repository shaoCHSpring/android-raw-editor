package com.raweditor.app.ui.library

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.provider.DocumentsContract as Docs
import android.util.LruCache
import com.raweditor.app.data.RawDecoder
import com.raweditor.app.processing.rgb16RowToArgb
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal data class CardFile(val uri:Uri,val name:String,val size:Long,val modified:Long,val parent:String)

internal class CardSource(private val resolver:ContentResolver) {
    private val cache=object:LruCache<String,Bitmap>(18*1024*1024) {
        override fun sizeOf(key:String,value:Bitmap)=value.allocationByteCount
    }
    private val metadata=java.util.concurrent.ConcurrentHashMap<Uri,com.raweditor.app.data.RawFileInfo>()
    private val errors=java.util.concurrent.ConcurrentHashMap<Uri,String>()
    fun problem(file:CardFile)=errors[file.uri]
    fun info(file:CardFile)=metadata[file.uri]
    private val gate=Mutex()

    suspend fun scan(tree:Uri,emit:suspend (List<CardFile>)->Unit)=withContext(Dispatchers.IO) {
        val dirs=ArrayDeque<String>()
        val seen=hashSetOf<String>()
        val raw=setOf("cr2","cr3","crw","dng","arw","nef","nrw","raf","rw2","orf","pef","srw","raw","rwl","3fr","fff","iiq","erf","sr2","srf","mrw","mos","mef","kdc","dcr","x3f","ori")
        dirs.add(Docs.getTreeDocumentId(tree))
        var skipped=0
        while(dirs.isNotEmpty()) {
            ensureActive()
            val id=dirs.removeFirst()
            if(!seen.add(id)) continue
            val children=Docs.buildChildDocumentsUriUsingTree(tree,id)
            val files=mutableListOf<CardFile>()
            try {
                val cols=arrayOf(Docs.Document.COLUMN_DOCUMENT_ID,Docs.Document.COLUMN_DISPLAY_NAME,Docs.Document.COLUMN_MIME_TYPE,Docs.Document.COLUMN_SIZE,Docs.Document.COLUMN_LAST_MODIFIED)
                requireNotNull(resolver.query(children,cols,null,null,null)).use { c ->
                    while(c.moveToNext()) {
                        ensureActive()
                        val doc=c.getString(0) ?: continue
                        val name=c.getString(1) ?: continue
                        if(c.getString(2)==Docs.Document.MIME_TYPE_DIR) dirs.add(doc)
                        else if(name.substringAfterLast('.',"").lowercase() in raw && !name.startsWith("._"))
                            files.add(CardFile(Docs.buildDocumentUriUsingTree(tree,doc),name,c.getLong(3),c.getLong(4),id))
                    }
                }
            } catch(e:CancellationException){throw e}
            catch(e:Exception){skipped++}
            if(files.isNotEmpty()) emit(files.sortedBy { it.name.lowercase() })
        }
        skipped
    }

    suspend fun read(file:CardFile,large:Boolean):Bitmap?=withContext(Dispatchers.IO) {
        val edge=if(large) 1920 else 384
        val key="${file.uri}#$edge"
        cache.get(key)?.let { return@withContext it }
        gate.withLock {
            ensureActive()
            cache.get(key)?.let { return@withLock it }
            errors.remove(file.uri)
            val bmp=try {
                requireNotNull(resolver.openFileDescriptor(file.uri,"r")).use { fd ->
                    require(fd.statSize>0)
                    withContext(NonCancellable) {
                        val decoder=RawDecoder.fromCard(fd.fd)
                        try { metadata[file.uri]=decoder.info(file.name); preview(decoder,file.name,edge) } finally { decoder.close() }
                    }
                }
            } catch(e:CancellationException){throw e}
            catch(e:Exception){
                errors[file.uri]=if(e is IllegalStateException)e.message?:"原片暂不兼容" else "请检查读卡器连接与访问权限"
                if(android.os.Build.VERSION.SDK_INT>=29) runCatching {
                    resolver.loadThumbnail(file.uri,android.util.Size(edge,edge),null)
                }.getOrNull() else null
            }
            if(bmp!=null) cache.put(key,bmp)
            bmp
        }
    }

    private suspend fun preview(d:RawDecoder,name:String,edge:Int):Bitmap {
        val bytes=runCatching { d.thumbnail() }.getOrNull()
        if(bytes!=null) {
            val opt=BitmapFactory.Options().apply { inJustDecodeBounds=true }
            BitmapFactory.decodeByteArray(bytes,0,bytes.size,opt)
            opt.inJustDecodeBounds=false
            while(maxOf(opt.outWidth,opt.outHeight)/opt.inSampleSize>edge*1.4) opt.inSampleSize*=2
            BitmapFactory.decodeByteArray(bytes,0,bytes.size,opt)?.let { b ->
                val angle=when(d.info(name).flip){3->180f;5->270f;6->90f;else->0f}
                return if(angle==0f) b else Bitmap.createBitmap(b,0,0,b.width,b.height,Matrix().apply { postRotate(angle) },true)
            }
        }
        d.unpackCard()
        return d.processRows(true,true,FloatArray(4),2) { w,h,read ->
            val scale=minOf(1f,edge.toFloat()/maxOf(w,h))
            val ow=maxOf(1,(w*scale).toInt())
            val oh=maxOf(1,(h*scale).toInt())
            val b=Bitmap.createBitmap(ow,oh,Bitmap.Config.ARGB_8888)
            val row=IntArray(w*3)
            val line=IntArray(ow)
            for(y in 0 until oh) {
                check(read(row,y*h/oh,1)==w*3)
                for(x in 0 until ow) for(c in 0..2) row[x*3+c]=row[(x*w/ow)*3+c]
                rgb16RowToArgb(row,0,line,ow)
                b.setPixels(line,0,ow,0,y,ow,1)
            }
            b
        }
    }
}
