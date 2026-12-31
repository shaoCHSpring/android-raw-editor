package com.raweditor.app.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * 照片库索引存储（library/index.json，原子写入）。
 * 所有读写经 Mutex 串行化；文件删除/移动由调用方配合 [photosDir]/[thumbsDir] 处理。
 */
class LibraryStore(private val context: Context) {

    private val mutex = Mutex()

    val libraryDir: File
        get() = File(context.filesDir, "library").apply { mkdirs() }

    val photosDir: File
        get() = File(libraryDir, "photos").apply { mkdirs() }

    val thumbsDir: File
        get() = File(libraryDir, "thumbs").apply { mkdirs() }

    private val indexFile: File
        get() = File(libraryDir, "index.json")

    suspend fun load(): LibraryIndex = mutex.withLock { readLocked() }

    suspend fun addPhoto(photo: LibraryPhoto) = mutex.withLock {
        val idx = readLocked()
        writeLocked(idx.copy(photos = idx.photos + photo))
    }

    suspend fun movePhotos(ids: Set<String>, groupId: String?) = mutex.withLock {
        val idx = readLocked()
        writeLocked(
            idx.copy(photos = idx.photos.map { p -> if (p.id in ids) p.copy(groupId = groupId) else p })
        )
    }

    suspend fun mark(ids: Set<String>, rating: Int?, favorite: Boolean?) = mutex.withLock {
        val index = readLocked()
        writeLocked(index.copy(photos = index.photos.map {
            if (it.id !in ids) it else it.copy(rating = rating ?: it.rating, favorite = favorite ?: it.favorite)
        }))
    }

    /** 删除照片记录及其文件 */
    suspend fun deletePhotos(ids: Set<String>) {
        val toDelete = mutex.withLock {
            val idx = readLocked()
            val targets = idx.photos.filter { it.id in ids }
            writeLocked(idx.copy(photos = idx.photos.filterNot { it.id in ids }))
            targets
        }
        withContext(Dispatchers.IO) {
            val edits = PhotoEdits(context)
            toDelete.forEach { p ->
                edits.remove(p.id)
                runCatching { File(p.storedPath).delete() }
                p.thumbPath?.let { runCatching { File(it).delete() } }
            }
        }
    }

    suspend fun addGroup(group: PhotoGroup) = mutex.withLock {
        val idx = readLocked()
        writeLocked(idx.copy(groups = idx.groups + group))
    }

    suspend fun renameGroup(id: String, name: String) = mutex.withLock {
        val idx = readLocked()
        writeLocked(idx.copy(groups = idx.groups.map { if (it.id == id) it.copy(name = name) else it }))
    }

    /** 删除分组：组内照片移入"未分组" */
    suspend fun deleteGroup(id: String) = mutex.withLock {
        val idx = readLocked()
        writeLocked(
            idx.copy(
                groups = idx.groups.filterNot { it.id == id },
                photos = idx.photos.map { if (it.groupId == id) it.copy(groupId = null) else it },
            )
        )
    }

    // ---------------- JSON 读写 ----------------

    private fun readLocked(): LibraryIndex {
        val f = indexFile
        if (!f.exists()) return LibraryIndex()
        return runCatching {
            val root = JSONObject(f.readText())
            val photosArr = root.optJSONArray("photos") ?: JSONArray()
            val groupsArr = root.optJSONArray("groups") ?: JSONArray()
            val photos = buildList {
                for (i in 0 until photosArr.length()) {
                    val o = photosArr.getJSONObject(i)
                    add(
                        LibraryPhoto(
                            id = o.getString("id"),
                            name = o.optString("name", "RAW"),
                            storedPath = o.getString("storedPath"),
                            thumbPath = o.optString("thumbPath", "").ifBlank { null },
                            width = o.optInt("width"),
                            height = o.optInt("height"),
                            flip = o.optInt("flip"),
                            iso = o.optInt("iso"),
                            make=o.optString("make"), model=o.optString("model"), lens=o.optString("lens"),
                            capturedAt = o.optLong("capturedAt"),
                            importedAt = o.optLong("importedAt"),
                            groupId = o.optString("groupId", "").ifBlank { null },
                            sizeBytes = o.optLong("sizeBytes"),
                            rating = o.optInt("rating").coerceIn(0, 5),
                            favorite = o.optBoolean("favorite", false),
                        )
                    )
                }
            }
            val groups = buildList {
                for (i in 0 until groupsArr.length()) {
                    val o = groupsArr.getJSONObject(i)
                    add(
                        PhotoGroup(
                            id = o.getString("id"),
                            name = o.optString("name", "分组"),
                            dateKey = o.optString("dateKey", "").ifBlank { null },
                            createdAt = o.optLong("createdAt"),
                        )
                    )
                }
            }
            LibraryIndex(photos, groups)
        }.getOrDefault(LibraryIndex())
    }

    private fun writeLocked(index: LibraryIndex) {
        val root = JSONObject()
        val photosArr = JSONArray()
        index.photos.forEach { p ->
            photosArr.put(
                JSONObject()
                    .put("id", p.id)
                    .put("name", p.name)
                    .put("storedPath", p.storedPath)
                    .put("thumbPath", p.thumbPath ?: "")
                    .put("width", p.width)
                    .put("height", p.height)
                    .put("flip", p.flip)
                    .put("iso", p.iso)
                    .put("make",p.make).put("model",p.model).put("lens",p.lens)
                    .put("capturedAt", p.capturedAt)
                    .put("importedAt", p.importedAt)
                    .put("groupId", p.groupId ?: "")
                    .put("sizeBytes", p.sizeBytes)
                    .put("rating", p.rating)
                    .put("favorite", p.favorite)
            )
        }
        val groupsArr = JSONArray()
        index.groups.forEach { g ->
            groupsArr.put(
                JSONObject()
                    .put("id", g.id)
                    .put("name", g.name)
                    .put("dateKey", g.dateKey ?: "")
                    .put("createdAt", g.createdAt)
            )
        }
        root.put("photos", photosArr)
        root.put("groups", groupsArr)
        // 原子写入：先写临时文件再改名
        val tmp = File(indexFile.parentFile, "index.json.tmp")
        tmp.writeText(root.toString())
        if (!tmp.renameTo(indexFile)) {
            indexFile.delete()
            tmp.renameTo(indexFile)
        }
    }
}
