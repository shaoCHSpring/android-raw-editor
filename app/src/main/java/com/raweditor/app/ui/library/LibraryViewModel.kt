package com.raweditor.app.ui.library

import android.app.Application
import android.net.Uri
import com.raweditor.app.data.*
import kotlinx.coroutines.*
import com.raweditor.app.data.ExportOptions
import com.raweditor.app.data.PhotoEdits
import com.raweditor.app.data.PhotoRenderer
import com.raweditor.app.model.EditParameters
import kotlinx.coroutines.CancellationException
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.raweditor.app.data.LibraryIndex
import com.raweditor.app.data.LibraryPhoto
import com.raweditor.app.data.LibraryStore
import com.raweditor.app.data.PhotoGroup
import com.raweditor.app.data.PhotoImporter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

const val GROUP_ALL = "__all__"
const val GROUP_UNGROUPED = "__ungrouped__"

const val ALBUM_PREFIX = "__shot_month__"
fun shotMonth(photo: LibraryPhoto): String {
    if (photo.capturedAt <= 0) return "日期未知"
    return java.time.Instant.ofEpochMilli(photo.capturedAt).atZone(java.time.ZoneId.systemDefault())
        .let { java.time.YearMonth.from(it).toString() }
}

const val FAVORITES = "__favorites__"
const val EDITED = "__edited__"
const val RATED = "__rated__"

data class BatchProgress(val done: Int, val total: Int, val filename: String, val stopping: Boolean = false,val paused:Boolean=false)

data class LibraryUiState(
    val trash:List<LibraryPhoto> = emptyList(),
    val query:String="", val sort:String="默认", val reverse:Boolean=false,
    val duplicates:Set<String>?=null,val checking:Boolean=false,
    val edited:Map<String,Long> = emptyMap(), val waiting:Int=0,
    val clipboard: EditParameters? = null,
    val edits: Map<String, EditParameters> = emptyMap(),
    val batch: BatchProgress? = null,
    val loading: Boolean = true,
    val index: LibraryIndex = LibraryIndex(),
    /** 当前筛选：GROUP_ALL / GROUP_UNGROUPED / 分组 id */
    val selectedGroup: String = GROUP_ALL,
    val selection: Set<String> = emptySet(),
    val importProgress: PhotoImporter.Progress? = null,
    val importing: Boolean = false,
    val message: String? = null,
    val importIssues:String? = null,
) {
    /** 当前分组下的照片（按导入时间倒序） */
    val visiblePhotos: List<LibraryPhoto>
        get() = ordered(when (selectedGroup) {
            GROUP_ALL -> index.photos.sortedByDescending { it.importedAt }
            FAVORITES -> index.photos.filter { it.favorite }.sortedByDescending { it.importedAt }
            EDITED -> index.photos.filter { it.id in edits }.sortedByDescending { it.importedAt }
            RATED -> index.photos.filter { it.rating > 0 }.sortedByDescending { it.rating }
            GROUP_UNGROUPED -> index.photos.filter { it.groupId == null }
                .sortedByDescending { it.importedAt }
            else -> if (selectedGroup.startsWith(ALBUM_PREFIX)) index.photos
                .filter { shotMonth(it) == selectedGroup.removePrefix(ALBUM_PREFIX) }
                .sortedByDescending { it.capturedAt }
            else index.photos.filter { it.groupId == selectedGroup }
                .sortedByDescending { it.importedAt }
        })
    private fun ordered(input:List<LibraryPhoto>):List<LibraryPhoto>{
        val list=input.filter{ (query.isBlank() || listOf(it.name,it.make,it.model,it.lens).joinToString(" ").contains(query.trim(),true)) && (duplicates==null || it.id in duplicates) }
        val result=when(sort){
            "文件名"->list.sortedBy{it.name.lowercase()}
            "最近导入"->list.sortedByDescending{it.importedAt}
            "最近编辑"->list.filter{it.id in edits}.sortedByDescending{edited[it.id]?:0L}
            "拍摄时间"->list.sortedByDescending{it.capturedAt}
            "文件大小"->list.sortedByDescending{it.sizeBytes}
            "星级"->list.sortedByDescending{it.rating}
            else->list
        }
        return if(reverse)result.reversed() else result
    }

    val currentGroupName: String
        get() = when (selectedGroup) {
            GROUP_ALL -> "全部照片"
            GROUP_UNGROUPED -> "未分组"
            else -> index.groups.firstOrNull { it.id == selectedGroup }?.name ?: "分组"
        }
}

/** 照片库：批量导入、分组、多选管理 */
class LibraryViewModel(app: Application) : AndroidViewModel(app) {

    private val store = LibraryStore(app)
    private val photoEdits = PhotoEdits(app)
    private var importer: PhotoImporter? = null

    private val bin=app.getSharedPreferences("trash",0)
    private val prefs=app.getSharedPreferences("library_order",0)
    private val dates=app.getSharedPreferences("last_edit",0)
    private val _state = MutableStateFlow(LibraryUiState(sort=prefs.getString("sort","默认")!!,reverse=prefs.getBoolean("reverse",false)))
    fun order(query:String,sort:String,reverse:Boolean){
        prefs.edit().putString("sort",sort).putBoolean("reverse",reverse).apply()
        _state.update{it.copy(query=query,sort=sort,reverse=reverse,selection=emptySet())}
    }
    fun duplicates(){
        if(state.value.checking)return
        if(state.value.duplicates!=null){_state.update{it.copy(duplicates=null,selection=emptySet())};return}
        _state.update{it.copy(checking=true)}
        viewModelScope.launch {
            val found=withContext(Dispatchers.IO){
                state.value.index.photos.groupBy{it.sizeBytes}.values.filter{it.size>1}.flatMap { group->
                    group.groupBy{it.digest(getApplication())}.filter{it.key!=null && it.value.size>1}.values.flatten()
                }.map{it.id}.toSet()
            }
            _state.update{it.copy(checking=false,duplicates=found.takeIf{it.isNotEmpty()},message="找到 ${found.size} 张重复照片",selection=emptySet(),selectedGroup=GROUP_ALL,query="")}
        }
    }
    fun recover(ids:Set<String>,erase:Boolean){
        val valid=ids.intersect(state.value.trash.map{it.id}.toSet())
        viewModelScope.launch {
            if(erase) store.deletePhotos(valid)
            bin.edit().apply {valid.forEach{remove(it)}}.apply()
            refresh()
        }
    }
    val state = _state.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            val idx = store.load()
            val records = photoEdits.snapshot()
            _state.update { it.copy(loading = false, index = idx.copy(photos=idx.photos.filterNot{p->bin.contains(p.id)}), trash=idx.photos.filter{p->bin.contains(p.id)}, edited=idx.photos.associate{p->p.id to dates.getLong(p.id,0)}, edits = records) }
        }
    }

    fun copyEdits(params: EditParameters) = _state.update { it.copy(clipboard = params.copy(masks = emptyList())) }

    fun copySelected() {
        val id = state.value.selection.singleOrNull() ?: return
        copyEdits(photoEdits.read(id))
        _state.update { it.copy(selection = emptySet(), message = "已复制参数，可长按其他照片粘贴") }
    }

    fun pasteSelected(includeCrop: Boolean) {
        val clip = state.value.clipboard ?: return
        val ids = state.value.selection
        ids.forEach { id ->
            val target = photoEdits.read(id)
            val result = clip.copy(crop = if (includeCrop) clip.crop else target.crop, masks = target.masks)
            photoEdits.save(id, result)
        }
        _state.update { it.copy(selection = emptySet(), edits = photoEdits.snapshot(),
            message = "已将参数应用到 ${ids.size} 张照片") }
    }

    fun mark(rating: Int? = null, favorite: Boolean? = null) {
        val ids = state.value.selection
        viewModelScope.launch {
            store.mark(ids, rating, favorite)
            val updated = store.load()
            _state.update { it.copy(index = updated.copy(photos=updated.photos.filterNot{p->bin.contains(p.id)}), selection = emptySet(), message = "已更新 ${ids.size} 张照片") }
        }
    }

    private val tasks=java.util.concurrent.ConcurrentLinkedQueue<Pair<List<LibraryPhoto>,ExportOptions>>()
    fun pauseBatch()=_state.update{it.copy(batch=it.batch?.copy(paused=!it.batch.paused))}
    fun stopBatch() = _state.update { it.copy(batch = it.batch?.copy(stopping = true)) }

    fun exportSelected(options: ExportOptions) {
        val s = state.value
        val photos = s.visiblePhotos.filter { it.id in s.selection }
        if(photos.isEmpty())return
        tasks.add(photos to options)
        _state.update{it.copy(selection=emptySet(),waiting=tasks.size)}
        if(s.batch==null) nextBatch()
    }
    private fun nextBatch(){
        val (photos,options)=tasks.poll() ?: return
        _state.update{it.copy(waiting=tasks.size)}
        _state.update { it.copy(batch = BatchProgress(0, photos.size, photos.first().name)) }
        com.raweditor.app.data.ExportService.launch(getApplication(),{
            _state.update { it.copy(batch=null,message="无法启动导出，请稍后再试") }
        }) {
            val outputs=arrayListOf<Uri>()
            var saved = 0
            val failed = mutableSetOf<String>()
            var failure = ""
            try {
                PhotoRenderer.queue.lock()
                try {
                    if(options.design.columns>0){
                        suspend fun assemble():SavedPhoto {
                            val (bmp,meta)=withContext(Dispatchers.Default){ PhotoRenderer.collage(getApplication(),photos,options,false){i->
                                while(state.value.batch?.let{it.paused&&!it.stopping}==true)delay(200)
                                check(state.value.batch?.stopping!=true){"已停止"}
                                progress(i,photos.size)
                                _state.update{it.copy(batch=it.batch?.copy(done=i,filename=photos[i].name))}
                            }
                            }
                            return withContext(Dispatchers.Default){
                                val final=FileExporter.finish(bmp,options.copy(recipe="组图 · ${photos.size} 张"),meta)
                                try{FileExporter.save(getApplication(),final,meta,options.copy(exif=false))}finally{final.recycle()}
                            }
                        }
                        try{
                            val made=try{assemble()}catch(e:Exception){
                                if(e is CancellationException || state.value.batch?.stopping==true)throw e
                                delay(800);assemble()
                            }
                            outputs.add(made.uri);saved=photos.size
                        }catch(e:Exception){failed.addAll(photos.map{it.id});failure=e.message.orEmpty()}
                        catch(e:OutOfMemoryError){failed.addAll(photos.map{it.id});failure="内存不足"}
                    } else for ((i, photo) in photos.withIndex()) {
                        while(state.value.batch?.let{it.paused&&!it.stopping}==true) delay(200)
                        if (state.value.batch?.stopping == true) break
                        progress(i,photos.size)
                        _state.update { it.copy(batch = it.batch?.copy(done = i, filename = photo.name)) }
                        try {
                            suspend fun attempt()=PhotoRenderer.withPhoto(photo) { d ->
                                PhotoRenderer.export(getApplication(), d, d.info(photo.name),
                                    photoEdits.read(photo.id), options.copy(number = if (photos.size > 1) i + 1 else 0))
                            }
                            val output=try{attempt()}catch(e:CancellationException){throw e}catch(e:Exception){
                                _state.update { it.copy(batch=it.batch?.copy(filename="正在重试 · "+photo.name)) }
                                delay(800)
                                attempt()
                            }
                            outputs.add(output.uri)
                            saved++
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            failed.add(photo.id)
                            failure = e.message.orEmpty()
                        } catch (e: OutOfMemoryError) {
                            failed.add(photo.id)
                            failure = "内存不足"
                            break
                        }
                    }
                } finally { PhotoRenderer.queue.unlock() }
            } finally {
                val skipped = photos.size - saved - failed.size
                val msg = (if(options.design.columns>0 && saved>0)"已导出 1 张组图" else "已导出 $saved 张") +
                    (if (failed.isEmpty()) "" else "，失败 ${failed.size} 张（$failure）") +
                    (if (skipped > 0) "，未处理 $skipped 张" else "")
                result=msg
                if(options.share && outputs.isNotEmpty()) com.raweditor.app.data.ExportService.shares.trySend(outputs)
                _state.update { it.copy(batch = null, selection = if(it.selection.isEmpty()) failed.toSet() else it.selection, message = msg) }
                viewModelScope.launch { yield(); if(state.value.batch==null)nextBatch() }
            }
        }
    }

    fun selectGroup(id: String) = _state.update { it.copy(selectedGroup = id, selection = emptySet()) }

    fun toggleSelect(photoId: String) = _state.update {
        val sel = if (photoId in it.selection) it.selection - photoId else it.selection + photoId
        it.copy(selection = sel)
    }

    fun clearSelection() = _state.update { it.copy(selection = emptySet()) }

    fun importFiles(uris: List<Uri>,card:Boolean=false) {
        if (_state.value.importing || uris.isEmpty()) return
        val imp = PhotoImporter(getApplication(), store)
        importer = imp
        viewModelScope.launch {
            _state.update {
                it.copy(
                    importing = true,
                    importProgress = PhotoImporter.Progress(uris.size, 0, 0, ""),
                )
            }
            val ctx=getApplication<Application>()
            val unique=if(!card)uris else withContext(Dispatchers.IO){
                val groups=state.value.index.photos.groupBy{it.sizeBytes}
                val seen=hashSetOf<String>()
                uris.filter{u->
                    val size=runCatching{ctx.contentResolver.openFileDescriptor(u,"r")?.use{it.statSize}}.getOrNull()
                    val candidates=groups[size].orEmpty()
                    val sum=runCatching{ctx.contentResolver.openInputStream(u)?.let{digest(it)}}.getOrNull()
                    val keep=sum==null || (seen.add(sum)&&candidates.none{it.digest(ctx)==sum})
                    if(!keep) Review.read(ctx,u).copy(picked=false).write(ctx,u)
                    keep
                }
            }
            val result = imp.import(
                uris = unique,
                onProgress = { p -> _state.update { it.copy(importProgress = p) } },
                onFileDone = { photo,u ->
                    val groupId = ensureDateGroup(photo.capturedAt)
                    val mark=if(card)Review.read(ctx,u) else Review()
                    store.addPhoto(photo.copy(groupId=groupId,rating=mark.stars,favorite=mark.heart))
                    if(card)mark.copy(picked=false).write(ctx,u)
                },
            )
            importer = null
            val idx = store.load()
            val msg = when {
                result.error != null -> result.error
                result.cancelled -> "已取消导入（已导入 ${result.imported} 张）"
                result.failed > 0 -> "导入完成：${result.imported} 张，失败 ${result.failed} 张"
                else -> "导入完成：${result.imported} 张"
            }
            _state.update {
                it.copy(importing = false, importProgress = null,
                    importIssues=if(result.issues.isEmpty())null else msg+"\n\n"+result.issues.joinToString("\n\n")+if(result.failed>8)"\n仅列出前 8 项" else "", index = idx.copy(photos=idx.photos.filterNot{p->bin.contains(p.id)}), message = msg+if(unique.size<uris.size)"，跳过重复 ${uris.size-unique.size} 张" else "")
            }
        }
    }

    fun cancelImport() {
        importer?.cancel()
    }

    /** 按拍摄日期自动分组（不存在则创建） */
    private suspend fun ensureDateGroup(capturedAt: Long): String? {
        if (capturedAt <= 0L) return null
        val key = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(capturedAt))
        val existing = store.load().groups.firstOrNull { it.dateKey == key }
        if (existing != null) return existing.id
        val group = PhotoGroup(
            id = "g_$key",
            name = key,
            dateKey = key,
            createdAt = System.currentTimeMillis(),
        )
        store.addGroup(group)
        return group.id
    }

    fun createGroup(name: String) {
        val n = name.trim()
        if (n.isBlank()) return
        viewModelScope.launch {
            store.addGroup(
                PhotoGroup(
                    id = "g_${System.currentTimeMillis()}",
                    name = n,
                    dateKey = null,
                    createdAt = System.currentTimeMillis(),
                )
            )
            refresh()
            _state.update { it.copy(message = "已创建分组「$n」") }
        }
    }

    fun renameGroup(id: String, name: String) {
        val n = name.trim()
        if (n.isBlank()) return
        viewModelScope.launch {
            store.renameGroup(id, n)
            refresh()
            _state.update { it.copy(message = "已重命名") }
        }
    }

    fun deleteGroup(id: String) {
        viewModelScope.launch {
            store.deleteGroup(id)
            _state.update { s ->
                s.copy(
                    selectedGroup = if (s.selectedGroup == id) GROUP_ALL else s.selectedGroup,
                )
            }
            refresh()
            _state.update { it.copy(message = "分组已删除（照片移入未分组）") }
        }
    }

    fun moveSelectedTo(groupId: String?) {
        val sel = _state.value.selection
        if (sel.isEmpty()) return
        viewModelScope.launch {
            store.movePhotos(sel, groupId)
            refresh()
            _state.update {
                it.copy(
                    selection = emptySet(),
                    selectedGroup = groupId ?: GROUP_UNGROUPED,
                    message = "已移动 ${sel.size} 张",
                )
            }
        }
    }

    fun deleteSelected() {
        val sel = _state.value.selection
        if (sel.isEmpty()) return
        viewModelScope.launch {
            bin.edit().apply{sel.forEach{putLong(it,System.currentTimeMillis())}}.apply()
            refresh()
            _state.update { it.copy(selection = emptySet(), message = "已移入回收站 ${sel.size} 张") }
        }
    }

    fun dismissIssues() = _state.update { it.copy(importIssues = null) }
    fun dismissMessage() = _state.update { it.copy(message = null) }
}
