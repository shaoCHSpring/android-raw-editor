package com.raweditor.app.ui.library

import android.graphics.Bitmap
import androidx.compose.ui.platform.LocalContext
import com.raweditor.app.data.ExportFormat
import com.raweditor.app.data.PhotoRenderer
import com.raweditor.app.model.EditParameters
import com.raweditor.app.ui.editor.ExportDialog
import com.raweditor.app.ui.components.PasteDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Slider
import androidx.compose.runtime.mutableFloatStateOf
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.raweditor.app.data.LibraryPhoto
import com.raweditor.app.data.PhotoGroup
import com.raweditor.app.data.PhotoImporter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 照片库：批量导入、分组切换、多选管理 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    viewModel: LibraryViewModel,
    grid: LazyGridState,
    defaultFormat: ExportFormat,
    defaultQuality: Int,
    groupScroll: ScrollState,
    sharedPhoto: @Composable (String) -> Modifier,
    returningId: String?,
    returningThumb: Bitmap?,
    onOpen: (LibraryPhoto, Bitmap?) -> Unit,
    onOpenSettings: (TransformOrigin) -> Unit,
) {
    val state by viewModel.state.collectAsState()
    var origin by remember { mutableStateOf(TransformOrigin(1f, 0f)) }
    val snackbar = remember { SnackbarHostState() }

    val gridPrefs = androidx.compose.ui.platform.LocalContext.current.getSharedPreferences("library_grid",0)
    var columns by remember { androidx.compose.runtime.mutableStateOf(gridPrefs.getInt("columns",3).coerceIn(2,6)) }
    var months by remember { mutableStateOf(false) }
    if (months) MonthAlbums(state.index.photos, { months=false }) {
        viewModel.selectGroup(it)
        months=false
    }
    var showRating by remember { mutableStateOf(false) }
    var showPaste by remember { mutableStateOf(false) }
    var showExport by remember { mutableStateOf(false) }
    var showCreateGroup by remember { mutableStateOf(false) }
    var showManageGroups by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<PhotoGroup?>(null) }
    var showMoveSheet by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    var cardTree by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<android.net.Uri?>(null) }
    val reader=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { cardTree=it }
    cardTree?.let { tree ->
        CardBrowser(tree,state.index.photos,{cardTree=null}) { chosen ->
            cardTree=null
            viewModel.importFiles(chosen,true)
        }
        return
    }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) viewModel.importFiles(uris)
    }

    state.importIssues?.let { issues ->
        AlertDialog(onDismissRequest={viewModel.dismissIssues()},
            title={Text("部分原片未导入")},
            text={androidx.compose.foundation.lazy.LazyColumn { item { Text(issues) } }},
            confirmButton={TextButton(onClick={viewModel.dismissIssues()}){Text("知道了")}})
    }
    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            viewModel.dismissMessage()
        }
    }

    val photos = state.visiblePhotos
    var minimized by remember(state.batch==null){mutableStateOf(false)}
    val importPhotos: () -> Unit = { picker.launch(arrayOf("*/*")) }
    BackHandler(enabled = state.selection.isNotEmpty()) { viewModel.clearSelection() }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        if (state.selection.isEmpty()) "照片库"
                        else "已选 ${state.selection.size} 张",
                        fontWeight = FontWeight.SemiBold,
                    )
                },
                actions = {
                    if (state.selection.isEmpty()) {
                        androidx.compose.material3.TextButton({reader.launch(null)}) { Text("读卡器选片") }
                        IconButton(
                            onClick = { onOpenSettings(origin) },
                            modifier = Modifier.onGloballyPositioned { coords ->
                                val root = coords.findRootCoordinates().size
                                val center = coords.boundsInRoot().center
                                if (root.width > 0 && root.height > 0) {
                                    origin = TransformOrigin(center.x / root.width, center.y / root.height)
                                }
                            },
                        ) {
                            Icon(Icons.Filled.Settings, contentDescription = "设置")
                        }
                        IconButton(onClick = { showManageGroups = true }) {
                            Icon(Icons.Filled.MoreVert, contentDescription = "分组管理")
                        }
                    } else {
                        TextButton(onClick = { viewModel.clearSelection() }) { Text("取消") }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
        floatingActionButton = {
            if (state.selection.isEmpty() && photos.isNotEmpty()) {
                ExtendedFloatingActionButton(
                    onClick = importPhotos,
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    icon = { Icon(Icons.Filled.Add, null) },
                    text = { Text("导入照片") },
                )
            }
        },
        bottomBar = {
            if (state.selection.isNotEmpty()) {
                SelectionBar(
                    count = state.selection.size,
                    canPaste = state.clipboard != null,
                    onPaste = { showPaste = true },
                    onCopy = viewModel::copySelected,
                    onExport = { showExport = true },
                    onRating = { showRating = true },
                    favorite = state.index.photos.filter { it.id in state.selection }.all { it.favorite },
                    onFavorite = { viewModel.mark(favorite = it) },
                    onMove = { showMoveSheet = true },
                    onDelete = { showDeleteConfirm = true },
                )
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            val started = state.index.photos.isNotEmpty() || state.query.isNotEmpty() || state.duplicates != null
            if (state.selection.isEmpty() && (started || state.trash.isNotEmpty() || state.batch != null))
                CatalogBar(state,viewModel){minimized=false}
            if (started) {
            GroupChips(
                scroll = groupScroll,
                groups = state.index.groups,
                selected = state.selectedGroup,
                onSelect = viewModel::selectGroup,
            )
            Row(Modifier.fillMaxWidth().padding(horizontal=16.dp),verticalAlignment=Alignment.CenterVertically) {
                TextButton(onClick={ months=true }) {
                    Text(if(state.selectedGroup.startsWith(ALBUM_PREFIX)) state.selectedGroup.removePrefix(ALBUM_PREFIX)+" ▾" else "拍摄相册 ▾")
                }
                    Text("${photos.size} 张照片", style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.weight(1f))
                    Text(if (state.selection.isEmpty()) "双指缩放 · 长按多选" else "点选照片",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Box(Modifier.fillMaxSize()) {
                when {
                    state.loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                    photos.isEmpty() -> EmptyState(
                        reader = { reader.launch(null) },
                        filtered = state.query.isNotEmpty() || state.duplicates != null,
                        all = state.selectedGroup == GROUP_ALL,
                        onAction = {
                            if (state.query.isNotEmpty() || state.duplicates != null) {
                                viewModel.order("",state.sort,state.reverse)
                                if(state.duplicates != null) viewModel.duplicates()
                            } else if(state.selectedGroup == GROUP_ALL) importPhotos() else viewModel.selectGroup(GROUP_ALL)
                        },
                        modifier = Modifier.align(Alignment.Center),
                    )
                    else -> LazyVerticalGrid(
                        state = grid,
                        columns = GridCells.Fixed(columns),
                        modifier = Modifier.pinchGrid(columns) { count ->
                            columns=count
                            gridPrefs.edit().putInt("columns",count).apply()
                        },
                        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 96.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(photos, key = { it.id }) { photo ->
                            PhotoCell(
                                photo = photo,
                                motion = sharedPhoto(photo.id),
                                params = state.edits[photo.id],
                                pauseRender = state.batch != null || state.importing,
                                initial = if (returningId == photo.id) returningThumb else null,
                                selected = photo.id in state.selection,
                                onClick = { thumb ->
                                    if (state.selection.isEmpty()) {
                                        onOpen(photo, thumb)
                                    } else {
                                        viewModel.toggleSelect(photo.id)
                                    }
                                },
                                onLongClick = { viewModel.toggleSelect(photo.id) },
                            )
                        }
                    }
                }
            }
        }
    }

    if (showRating) {
        var rating by remember { mutableFloatStateOf(
            state.index.photos.firstOrNull { it.id in state.selection }?.rating?.toFloat() ?: 0f) }
        AlertDialog(onDismissRequest = { showRating = false },
            title = { Text("为 ${state.selection.size} 张照片评分") },
            text = {
                Column {
                    val stars = rating.roundToInt()
                    Text(if (stars == 0) "清除评分" else "★ ".repeat(stars) + "☆ ".repeat(5 - stars),
                        color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.headlineMedium)
                    Slider(rating, { rating = it }, valueRange = 0f..5f, steps = 4)
                }
            },
            confirmButton = { TextButton(onClick = {
                viewModel.mark(rating = rating.roundToInt())
                showRating = false
            }) { Text("确定") } },
            dismissButton = { TextButton(onClick = { showRating = false }) { Text("取消") } })
    }
    if (showPaste) PasteDialog(state.selection.size, { showPaste = false }) {
        viewModel.pasteSelected(it)
        showPaste = false
    }
    if (showExport) ExportDialog(false, defaultFormat, defaultQuality, state.selection.size,
        selection=photos.filter{it.id in state.selection},first=photos.firstOrNull { it.id in state.selection },
        onExport = { showExport = false; viewModel.exportSelected(it) },
        onDismiss = { showExport = false })
    if(!minimized) state.batch?.let { batch ->
        AlertDialog(onDismissRequest = {minimized=true}, title = { Text("导出照片  ${batch.done} / ${batch.total}") },
            text = {
                Column {
                    Text("等待任务 ${state.waiting} 组")
                    Row{
                        TextButton({minimized=true}){Text("后台运行")}
                        TextButton({viewModel.pauseBatch()},enabled=!batch.stopping){Text(if(batch.paused)"继续" else "当前张后暂停")}
                    }
                    Text(batch.filename, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    LinearProgressIndicator(progress = { batch.done.toFloat() / batch.total },
                        modifier = Modifier.fillMaxWidth().padding(top = 16.dp))
                    Text(if (batch.stopping) "正在完成当前照片…" else "可切换至其他应用，通知栏查看进度",
                        modifier = Modifier.padding(top = 12.dp))
                }
            },
            confirmButton = { TextButton(onClick = viewModel::stopBatch, enabled = !batch.stopping) { Text("完成当前张后停止") } })
    }

    if (state.importing) {
        ImportProgressDialog(
            progress = state.importProgress,
            onCancel = viewModel::cancelImport,
        )
    }

    if (showMoveSheet) {
        MoveToGroupSheet(
            groups = state.index.groups,
            onPick = { gid ->
                viewModel.moveSelectedTo(gid)
                showMoveSheet = false
            },
            onDismiss = { showMoveSheet = false },
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("删除照片") },
            text = { Text("确定删除选中的 ${state.selection.size} 张照片吗？应用内副本将移入回收站，可恢复，导入前的原文件不受影响。") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteSelected()
                    showDeleteConfirm = false
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("取消") }
            },
        )
    }

    if (showCreateGroup) {
        GroupNameDialog(
            title = "新建分组",
            initial = "",
            onConfirm = { name ->
                viewModel.createGroup(name)
                showCreateGroup = false
            },
            onDismiss = { showCreateGroup = false },
        )
    }

    if (showManageGroups) {
        ManageGroupsDialog(
            groups = state.index.groups,
            onRename = { g ->
                renameTarget = g
                showManageGroups = false
            },
            onDelete = { g -> viewModel.deleteGroup(g.id) },
            onCreate = {
                showManageGroups = false
                showCreateGroup = true
            },
            onDismiss = { showManageGroups = false },
        )
    }

    renameTarget?.let { g ->
        GroupNameDialog(
            title = "重命名分组",
            initial = g.name,
            onConfirm = { name ->
                viewModel.renameGroup(g.id, name)
                renameTarget = null
            },
            onDismiss = { renameTarget = null },
        )
    }
}

// ---------------- 子组件 ----------------

/** 两级解码加载缩略图：bounds → inSampleSize（长边 ≤1024 再精读），兼容旧库的大缩略图 */
private fun decodeThumb(path: String): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
    var sample = 1
    while (maxDim / (sample * 2) >= 1024) sample *= 2
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    return runCatching { BitmapFactory.decodeFile(path, opts) }.getOrNull()
}

@Composable
private fun GroupChips(
    scroll: ScrollState,
    groups: List<PhotoGroup>,
    selected: String,
    onSelect: (String) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(scroll)
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        @Composable
        fun group(id: String, title: String) {
            FilterChip(
                selected = selected == id, onClick = { onSelect(id) },
                label = { Text(title) }, shape = CircleShape,
                modifier = Modifier.padding(end = 8.dp),
            )
        }
        group(GROUP_ALL, "全部")
        group(FAVORITES, "收藏")
        group(EDITED, "已编辑")
        group(RATED, "已评分")
        group(GROUP_UNGROUPED, "未分组")
        groups.forEach { group(it.id, it.name) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PhotoCell(
    photo: LibraryPhoto,
    motion: Modifier,
    params: EditParameters?,
    pauseRender: Boolean,
    initial: Bitmap?,
    selected: Boolean,
    onClick: (Bitmap?) -> Unit,
    onLongClick: () -> Unit,
) {
    val context = LocalContext.current
    var bitmap by remember(photo.id, params) { mutableStateOf<Bitmap?>(initial) }
    LaunchedEffect(photo.id, params, pauseRender) {
        if (bitmap == null || params == null) {
            bitmap = withContext(Dispatchers.IO) { photo.thumbPath?.let { decodeThumb(it) } }
        }
        if (!pauseRender && params != null) {
            try {
                bitmap = PhotoRenderer.thumbnail(context, photo, params)
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { /* 保留内嵌预览，重新进入时重试 */ }
            catch (_: OutOfMemoryError) { /* 大图优先保留可用的缩略图 */ }
        }
    }

    Box(
        Modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .combinedClickable(onClick = { onClick(bitmap) }, onLongClick = onLongClick, onLongClickLabel = "多选"),
    ) {
        val bmp = bitmap
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = photo.name,
                modifier = Modifier.fillMaxSize().then(motion).clip(RoundedCornerShape(10.dp)),
                contentScale = ContentScale.Crop,
            )
        } else {
            Text(
                "RAW",
                Modifier.align(Alignment.Center),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val format = photo.name.substringAfterLast('.', "").uppercase()
        if (bmp != null && format.length in 2..5) {
            Text(format, Modifier.align(Alignment.BottomStart).padding(6.dp)
                .background(Color.Black.copy(alpha = 0.62f), RoundedCornerShape(5.dp))
                .padding(horizontal = 5.dp, vertical = 1.dp),
                color = Color.White, style = MaterialTheme.typography.labelSmall)
        }
        if (photo.favorite || photo.rating > 0) {
            val marks = listOfNotNull(if (photo.favorite) "♥" else null,
                if (photo.rating > 0) "★${photo.rating}" else null).joinToString(" ")
            Text(marks, Modifier.align(Alignment.TopStart).padding(6.dp)
                .background(Color(0xAB000000), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
                color = Color(0xFFFFDA8C), style = MaterialTheme.typography.labelMedium)
        }
        if (params != null) {
            Text("已编辑", Modifier.align(Alignment.BottomEnd).padding(6.dp)
                .background(Color(0xB3000000), RoundedCornerShape(5.dp)).padding(horizontal = 4.dp, vertical = 1.dp),
                style = MaterialTheme.typography.labelSmall, color = Color.White)
        }
        if (selected) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.22f))
                    .border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(10.dp)),
            )
            Icon(Icons.Filled.Check, "已选择", Modifier.align(Alignment.TopEnd).padding(7.dp)
                .background(MaterialTheme.colorScheme.primary, CircleShape).size(24.dp).padding(3.dp),
                tint = MaterialTheme.colorScheme.onPrimary)
        }
    }
}

@Composable
private fun SelectionBar(
    count: Int, canPaste: Boolean, onPaste: () -> Unit, onCopy: () -> Unit,
    onExport: () -> Unit, onRating: () -> Unit, favorite: Boolean, onFavorite: (Boolean) -> Unit,
    onMove: () -> Unit, onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Surface(color = MaterialTheme.colorScheme.surface) {
        Row(Modifier.fillMaxWidth().navigationBarsPadding().horizontalScroll(rememberScrollState())
            .padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { onFavorite(!favorite) }) { Text(if (favorite) "取消收藏" else "收藏") }
            TextButton(onClick = onRating) { Text("评分") }
            Box {
                TextButton(onClick = { menu = true }) { Text("更多") }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem(text = { Text("复制参数") }, enabled = count == 1, onClick = { menu = false; onCopy() })
                    DropdownMenuItem(text = { Text("粘贴参数") }, enabled = canPaste, onClick = { menu = false; onPaste() })
                    DropdownMenuItem(text = { Text("移动到分组") }, onClick = { menu = false; onMove() })
                    DropdownMenuItem(text = { Text("删除", color = MaterialTheme.colorScheme.error) },
                        onClick = { menu = false; onDelete() })
                }
            }
            Button(onClick = onExport) { Text("导出 $count 张") }
        }
    }
}

@Composable
private fun EmptyState(reader: () -> Unit, filtered: Boolean, all: Boolean, onAction: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Column(modifier.verticalScroll(rememberScrollState()).padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        LibraryArt(Modifier.size(224.dp,156.dp))
        Spacer(Modifier.height(16.dp))
        Text(if (filtered) "没有匹配的照片" else if (all) "导入第一张 RAW 照片" else "这个分组还没有照片",
            style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        Text(if (filtered) "试试其他关键词，或清除筛选" else if (all) "CR3  ·  CR2  ·  NEF  ·  ARW  ·  RAF  ·  DNG" else "在全部照片中长按选择，再移入分组",
            color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp, bottom = 22.dp))
        Button(onClick = onAction, modifier = Modifier.width(218.dp).heightIn(min = 50.dp)) {
            if (all && !filtered) {
                Icon(Icons.Filled.Add, null)
                Spacer(Modifier.width(6.dp))
            }
            Text(if (filtered) "清除筛选" else if (all) "导入照片" else "查看全部照片")
        }
        if (all && !filtered) {
            Spacer(Modifier.height(10.dp))
            androidx.compose.material3.OutlinedButton(reader, Modifier.width(218.dp).heightIn(min=50.dp)) {
                Text("读卡器选片")
            }
        }
    }
}

@Composable
private fun ImportProgressDialog(progress: PhotoImporter.Progress?, onCancel: () -> Unit) {
    val total = progress?.total ?: 0
    val done = progress?.done ?: 0
    AlertDialog(
        onDismissRequest = { },
        title = { Text("正在导入") },
        text = {
            Column {
                Text("已完成 $done / $total")
                if (!progress?.currentName.isNullOrBlank()) {
                    Text(
                        progress?.currentName ?: "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                if (total > 0) {
                    LinearProgressIndicator(
                        progress = { done.toFloat() / total },
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onCancel) { Text("取消") }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MoveToGroupSheet(
    groups: List<PhotoGroup>,
    onPick: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
            Text(
                "移动到分组",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
            LazyColumn(Modifier.heightIn(max = 360.dp)) {
                item {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("未分组", Modifier.weight(1f))
                        TextButton(onClick = { onPick(null) }) { Text("移入") }
                    }
                }
                items(groups, key = { it.id }) { g ->
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(g.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        TextButton(onClick = { onPick(g.id) }) { Text("移入") }
                    }
                }
            }
        }
    }
}

@Composable
private fun GroupNameDialog(
    title: String,
    initial: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                label = { Text("分组名称") },
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(text) }, enabled = text.isNotBlank()) {
                Text("确定")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

@Composable
private fun ManageGroupsDialog(
    groups: List<PhotoGroup>,
    onRename: (PhotoGroup) -> Unit,
    onDelete: (PhotoGroup) -> Unit,
    onCreate: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("分组管理") },
        text = {
            Column {
                if (groups.isEmpty()) {
                    Text(
                        "还没有自定义分组。导入照片时会按拍摄日期自动建组。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    LazyColumn(Modifier.heightIn(max = 320.dp)) {
                        items(groups, key = { it.id }) { g ->
                            Row(
                                Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(g.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        if (g.dateKey != null) "自动分组" else "手动分组",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                TextButton(onClick = { onRename(g) }) { Text("改名") }
                                TextButton(onClick = { onDelete(g) }) {
                                    Text("删除", color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Row {
                TextButton(onClick = onCreate) { Text("新建分组") }
                TextButton(onClick = onDismiss) { Text("关闭") }
            }
        },
    )
}
