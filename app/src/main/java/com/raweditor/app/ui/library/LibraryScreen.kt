package com.raweditor.app.ui.library

import android.graphics.Bitmap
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

    var showCreateGroup by remember { mutableStateOf(false) }
    var showManageGroups by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<PhotoGroup?>(null) }
    var showMoveSheet by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) viewModel.importFiles(uris)
    }

    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            viewModel.dismissMessage()
        }
    }

    val photos = remember(state.index.photos, state.selectedGroup) { state.visiblePhotos }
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
                    onMove = { showMoveSheet = true },
                    onDelete = { showDeleteConfirm = true },
                )
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            GroupChips(
                scroll = groupScroll,
                groups = state.index.groups,
                selected = state.selectedGroup,
                onSelect = viewModel::selectGroup,
            )
            if (photos.isNotEmpty()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Text("${photos.size} 张照片", style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.weight(1f))
                    Text(if (state.selection.isEmpty()) "长按多选" else "轻触照片切换选择",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Box(Modifier.fillMaxSize()) {
                when {
                    state.loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                    photos.isEmpty() -> EmptyState(
                        all = state.selectedGroup == GROUP_ALL,
                        onAction = if (state.selectedGroup == GROUP_ALL) importPhotos else ({ viewModel.selectGroup(GROUP_ALL) }),
                        modifier = Modifier.align(Alignment.Center),
                    )
                    else -> LazyVerticalGrid(
                        state = grid,
                        columns = GridCells.Adaptive(104.dp),
                        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 96.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(photos, key = { it.id }) { photo ->
                            PhotoCell(
                                photo = photo,
                                motion = sharedPhoto(photo.id),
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
            text = { Text("确定删除选中的 ${state.selection.size} 张照片吗？应用内副本将被永久删除，导入前的原文件不受影响。") },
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
        group(GROUP_UNGROUPED, "未分组")
        groups.forEach { group(it.id, it.name) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PhotoCell(
    photo: LibraryPhoto,
    motion: Modifier,
    initial: Bitmap?,
    selected: Boolean,
    onClick: (Bitmap?) -> Unit,
    onLongClick: () -> Unit,
) {
    var bitmap by remember(photo.id) { mutableStateOf<Bitmap?>(initial) }

    LaunchedEffect(photo.id) {
        if (bitmap == null) bitmap = withContext(Dispatchers.IO) {
            photo.thumbPath?.let { decodeThumb(it) }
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
private fun SelectionBar(count: Int, onMove: () -> Unit, onDelete: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 4.dp) {
        Row(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("已选 $count 张", style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onMove) { Text("移动到分组") }
            TextButton(onClick = onDelete) {
                Text("删除", color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun EmptyState(all: Boolean, onAction: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Column(modifier.verticalScroll(rememberScrollState()).padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(Modifier.size(132.dp, 104.dp)) {
            val unit = size.width / 132f
            fun p(x: Int, y: Int) = Offset(unit * x, unit * y)
            val corner = CornerRadius(unit * 10)
            rotate(-13f) {
                drawRoundRect(colors.primary.copy(alpha = .18f), p(12, 12), Size(96*unit, 72*unit), corner)
            }
            rotate(7f) {
                drawRoundRect(colors.primaryContainer, p(26, 16), Size(96*unit, 72*unit), corner)
                drawCircle(colors.primary, 7*unit, p(95, 36))
                drawPath(Path().apply {
                    moveTo(36*unit, 74*unit)
                    lineTo(61*unit, 42*unit)
                    lineTo(80*unit, 64*unit)
                    lineTo(94*unit, 52*unit)
                    lineTo(112*unit, 74*unit)
                    close()
                }, colors.primary)
            }
        }
        Spacer(Modifier.height(16.dp))
        Text(if (all) "导入第一张 RAW 照片" else "这个分组还没有照片",
            style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        Text(if (all) "支持多选 CR2、CR3，按拍摄日期自动分组" else "在全部照片中长按选择，再移入分组",
            color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp, bottom = 22.dp))
        Button(onClick = onAction, modifier = Modifier.heightIn(min = 48.dp)) {
            if (all) {
                Icon(Icons.Filled.Add, null)
                Spacer(Modifier.width(6.dp))
            }
            Text(if (all) "导入照片" else "查看全部照片")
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
