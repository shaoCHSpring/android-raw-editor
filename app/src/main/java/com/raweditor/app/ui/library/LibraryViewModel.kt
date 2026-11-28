package com.raweditor.app.ui.library

import android.app.Application
import android.net.Uri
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

data class LibraryUiState(
    val loading: Boolean = true,
    val index: LibraryIndex = LibraryIndex(),
    /** 当前筛选：GROUP_ALL / GROUP_UNGROUPED / 分组 id */
    val selectedGroup: String = GROUP_ALL,
    val selection: Set<String> = emptySet(),
    val importProgress: PhotoImporter.Progress? = null,
    val importing: Boolean = false,
    val message: String? = null,
) {
    /** 当前分组下的照片（按导入时间倒序） */
    val visiblePhotos: List<LibraryPhoto>
        get() = when (selectedGroup) {
            GROUP_ALL -> index.photos.sortedByDescending { it.importedAt }
            GROUP_UNGROUPED -> index.photos.filter { it.groupId == null }
                .sortedByDescending { it.importedAt }
            else -> index.photos.filter { it.groupId == selectedGroup }
                .sortedByDescending { it.importedAt }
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
    private var importer: PhotoImporter? = null

    private val _state = MutableStateFlow(LibraryUiState())
    val state = _state.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            val idx = store.load()
            _state.update { it.copy(loading = false, index = idx) }
        }
    }

    fun selectGroup(id: String) = _state.update { it.copy(selectedGroup = id, selection = emptySet()) }

    fun toggleSelect(photoId: String) = _state.update {
        val sel = if (photoId in it.selection) it.selection - photoId else it.selection + photoId
        it.copy(selection = sel)
    }

    fun clearSelection() = _state.update { it.copy(selection = emptySet()) }

    fun importFiles(uris: List<Uri>) {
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
            val result = imp.import(
                uris = uris,
                onProgress = { p -> _state.update { it.copy(importProgress = p) } },
                onFileDone = { photo ->
                    val groupId = ensureDateGroup(photo.capturedAt)
                    store.addPhoto(photo.copy(groupId = groupId))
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
                it.copy(importing = false, importProgress = null, index = idx, message = msg)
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
            store.deletePhotos(sel)
            refresh()
            _state.update { it.copy(selection = emptySet(), message = "已删除 ${sel.size} 张") }
        }
    }

    fun dismissMessage() = _state.update { it.copy(message = null) }
}
