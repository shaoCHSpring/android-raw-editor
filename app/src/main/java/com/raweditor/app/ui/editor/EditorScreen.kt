package com.raweditor.app.ui.editor

import android.graphics.Bitmap
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.DisposableEffect
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import com.raweditor.app.ui.components.PasteDialog
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Button
import androidx.compose.material3.Surface
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.key
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.raweditor.app.data.ExportFormat
import com.raweditor.app.data.LibraryPhoto
import com.raweditor.app.model.CropAspect
import com.raweditor.app.model.CropRect
import com.raweditor.app.model.CropState
import com.raweditor.app.model.EditParameters
import kotlin.math.min
import kotlin.math.roundToInt

enum class EditorTab(val label: String) {
    Adjust("光效"),
    ColorTools("色彩"),
    Curves("曲线"),
    Crop("裁剪"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(
    viewModel: EditorViewModel,
    photo: LibraryPhoto,
    clipboard: EditParameters?,
    onCopy: (EditParameters) -> Unit,
    thumbnail: Bitmap?,
    photoMotion: Modifier,
    defaultFormat: ExportFormat = ExportFormat.Jpeg,
    defaultQuality: Int = 95,
    onBack: () -> Unit,
) {
    val state by viewModel.state.collectAsState()
    var tab by remember { mutableStateOf(EditorTab.Adjust) }
    val aspect = state.params.crop.aspect
    var showExport by remember { mutableStateOf(false) }
    var showInfo by remember { mutableStateOf(true) }
    val snackbarHostState = remember { SnackbarHostState() }

    var menu by remember { mutableStateOf(false) }
    var paste by remember { mutableStateOf(false) }
    var compare by remember(photo.id, tab) { mutableStateOf(false) }
    var zoom by remember(photo.id, tab) { mutableStateOf(1f) }
    var pan by remember(photo.id, tab) { mutableStateOf(Offset.Zero) }
    DisposableEffect(photo.id) {
        viewModel.open(photo)
        onDispose { viewModel.leave() }
    }
    if (paste && clipboard != null) {
        PasteDialog(1, { paste = false }) { crop ->
            viewModel.setParam { if (crop) clipboard else clipboard.copy(crop = it.crop) }
            paste = false
        }
    }
    LaunchedEffect(state.message) {
        state.message?.let {
            if (!state.exporting) showExport = false
            snackbarHostState.showSnackbar(it)
            viewModel.dismissMessage()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        photo.name,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleMedium,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    if (tab != EditorTab.Crop) {
                        IconButton(onClick = { showInfo = !showInfo }) {
                            Icon(Icons.Filled.Info, if (showInfo) "隐藏拍摄信息和直方图" else "显示拍摄信息和直方图",
                                tint = if (showInfo) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Box {
                        IconButton(onClick = { menu = true }, enabled = state.previewBitmap != null) {
                            Icon(Icons.Filled.MoreVert, "参数操作")
                        }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text("复制参数") }, onClick = {
                                menu = false
                                onCopy(state.params)
                                viewModel.notifyCopied()
                            })
                            DropdownMenuItem(text = { Text("粘贴参数") }, enabled = clipboard != null,
                                onClick = { menu = false; paste = true })
                            DropdownMenuItem(text = { Text("重置全部调整") },
                                enabled = state.params != EditParameters(), onClick = {
                                    menu = false
                                    viewModel.resetAll()
                                })
                        }
                    }
                    Button(onClick = { showExport = true },
                        enabled = state.info != null && !state.exporting && !state.loading && state.error == null,
                        modifier = Modifier.padding(end = 8.dp)) { Text("导出") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        EditorLayout(Modifier.fillMaxSize().padding(padding), tab, preview = {
            BoxWithConstraints(Modifier.fillMaxSize().background(Color(0xFF111213)).clipToBounds()) {
                val preview = state.previewBitmap
                val bmp = preview ?: thumbnail
                val detailAlpha by animateFloatAsState(
                    targetValue = if (preview == null) 0f else 1f,
                    animationSpec = tween(160), label = "raw_detail",
                )
                when {
                    state.loading && bmp == null -> CircularProgressIndicator(Modifier.align(Alignment.Center), color = Color.White)
                    state.error != null -> Column(
                        Modifier.align(Alignment.Center).verticalScroll(rememberScrollState()),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            state.error.orEmpty(),
                            color = Color(0xFFFFB4AB),
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(24.dp),
                        )
                        TextButton(onClick = onBack) { Text("返回", color = Color.White) }
                    }
                    bmp != null -> {
                        // 解码数据已直立（libraw 输出时应用了旋转标记），
                        // 这里按内容宽高比适配显示：竖拍照片完整显示、左右留边
                        val density = LocalDensity.current
                        val scale = min(
                            constraints.maxWidth.toFloat() / bmp.width,
                            constraints.maxHeight.toFloat() / bmp.height,
                        )
                        val iw = (bmp.width * scale).roundToInt().coerceAtLeast(1)
                        val ih = (bmp.height * scale).roundToInt().coerceAtLeast(1)
                        val imageModifier = Modifier
                            .align(Alignment.Center)
                            .size(with(density) { iw.toDp() }, with(density) { ih.toDp() })
                        val gestures = if (tab == EditorTab.Crop || preview == null) Modifier else Modifier
                            .pointerInput(photo.id, iw, ih) {
                                try {
                                    detectTapGestures(
                                        onPress = { try { tryAwaitRelease() } finally { compare = false } },
                                        onLongPress = { compare = true },
                                        onDoubleTap = { point ->
                                            if (zoom > 1f) { zoom = 1f; pan = Offset.Zero }
                                            else {
                                                zoom = 2f
                                                pan = Offset(iw / 2f, ih / 2f) - point
                                            }
                                        },
                                    )
                                } finally { compare = false }
                            }
                            .pointerInput(photo.id, iw, ih) {
                                detectTransformGestures { center, delta, factor, _ ->
                                    compare = false
                                    val next = (zoom * factor).coerceIn(1f, 6f)
                                    val focus = center - Offset(iw / 2f, ih / 2f)
                                    val move = focus + (pan - focus) * (next / zoom) + delta
                                    val dx = iw * (next - 1f) / 2f
                                    val dy = ih * (next - 1f) / 2f
                                    pan = Offset(move.x.coerceIn(-dx, dx), move.y.coerceIn(-dy, dy))
                                    zoom = next
                                }
                            }
                        Box(imageModifier.then(photoMotion).then(gestures)) {
                            if (thumbnail != null && detailAlpha < 1f) {
                                Image(thumbnail.asImageBitmap(), null, Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Crop)
                            }
                            if (preview != null) {
                                Image(
                                    bitmap = (if (compare) state.original ?: preview else preview).asImageBitmap(),
                                    contentDescription = photo.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize().graphicsLayer {
                                        alpha = if (thumbnail == null) 1f else detailAlpha
                                        previewTransform(state)
                                        scaleX *= zoom
                                        scaleY *= zoom
                                        translationX = translationX * zoom + pan.x
                                        translationY = translationY * zoom + pan.y
                                    },
                                )
                            }
                        }
                        if (preview != null && tab == EditorTab.Crop) {
                            Box(imageModifier) {
                                CropOverlay(
                                    crop = state.params.crop,
                                    aspect = aspect,
                                    onCropChange = { c -> viewModel.setParam { it.copy(crop = c) } },
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                    }
                }
                if (compare || zoom > 1f) {
                    Text(if (compare) "原图" else "${(zoom * 100).roundToInt()}%",
                        modifier = Modifier.align(Alignment.TopStart).padding(12.dp)
                            .background(Color(0xB3000000), RoundedCornerShape(8.dp))
                            .padding(horizontal = 12.dp, vertical = 6.dp), color = Color.White)
                }
                // 直方图
                if (!compare && showInfo && tab != EditorTab.Crop) state.histogram?.let {
                    HistogramView(
                        it,
                        Modifier
                            .align(Alignment.TopEnd)
                            .padding(12.dp)
                            .size(width = 108.dp, height = 56.dp)
                            .clip(RoundedCornerShape(4.dp)),
                    )
                }
                if (state.busyDecode || (state.loading && thumbnail != null)) {
                    LinearProgressIndicator(Modifier.align(Alignment.TopCenter).fillMaxWidth())
                }
                // 导出中覆盖层：阻断交互并提示
                if (state.exporting) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(Color(0xB3000000)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(color = Color.White)
                            Text(
                                "正在导出…",
                                color = Color.White,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(top = 12.dp),
                            )
                        }
                    }
                }
                // 拍摄信息
                if (!compare && showInfo && tab != EditorTab.Crop) state.info?.let { info ->
                    val wText = if (info.flip and 4 != 0) "${info.height}×${info.width}" else "${info.width}×${info.height}"
                    Text(
                        "ISO ${info.iso}  ${info.shutterText}  ${info.focalText}  $wText",
                        color = Color.White,
                        fontSize = 11.sp,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(12.dp)
                            .background(Color(0xAA000000), RoundedCornerShape(4.dp))
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }

        }, tools = {
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
                    EditorTab.entries.forEach { t ->
                        val active = tab == t
                        Tab(
                            selected = active, onClick = { tab = t },
                            modifier = Modifier.weight(1f).clip(RoundedCornerShape(14.dp))
                                .background(if (active) MaterialTheme.colorScheme.primaryContainer else Color.Transparent),
                            selectedContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        ) {
                            Box(Modifier.height(44.dp), contentAlignment = Alignment.Center) {
                                Text(t.label, style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
                Box(Modifier.fillMaxWidth().weight(1f)) {
                    when (tab) {
                        EditorTab.Adjust, EditorTab.ColorTools -> key(tab) {
                            AdjustPanel(
                                params = state.params,
                                color = tab == EditorTab.ColorTools,
                                onParam = viewModel::setParam,
                            )
                        }
                        EditorTab.Curves -> CurvesEditor(
                            points = state.params.curvePoints,
                            onChange = { pts -> viewModel.setParam { it.copy(curvePoints = pts) } },
                            onReset = {
                                viewModel.setParam { it.copy(curvePoints = EditParameters.defaultCurvePoints) }
                            },
                        )
                        EditorTab.Crop -> Column(Modifier.verticalScroll(rememberScrollState())) {
                            CropToolbar(
                                aspect = aspect,
                                onAspect = { a ->
                                    applyAspect(viewModel, a)
                                },
                                onRotate = {
                                    viewModel.setParam {
                                        it.copy(crop = it.crop.copy(quarterTurns = (it.crop.quarterTurns + 1) % 4))
                                    }
                                },
                                onFlipH = { viewModel.setParam { it.copy(crop = it.crop.copy(flipH = !it.crop.flipH)) } },
                                onFlipV = { viewModel.setParam { it.copy(crop = it.crop.copy(flipV = !it.crop.flipV)) } },
                                onReset = {
                                    viewModel.setParam { it.copy(crop = CropState()) }
                                },
                            )
                            Text("拖动裁剪框移动位置，双指缩放调整大小",
                                Modifier.fillMaxWidth().padding(8.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center)
                        }
                    }
                }
            }
        })
    }

    if (showExport) {
        ExportDialog(
            exporting = state.exporting,
            initialFormat = defaultFormat,
            initialQuality = defaultQuality,
            onExport = viewModel::export,
            onDismiss = { showExport = false },
        )
    }
}

@Composable
private fun EditorLayout(
    modifier: Modifier,
    tab: EditorTab,
    preview: @Composable () -> Unit,
    tools: @Composable () -> Unit,
) {
    BoxWithConstraints(modifier) {
        if (maxWidth >= 560.dp && maxWidth > maxHeight) {
            val panelWidth = (maxWidth * .42f).coerceIn(284.dp, 400.dp)
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxHeight()) { preview() }
                Surface(Modifier.width(panelWidth).fillMaxHeight(), content = tools)
            }
        } else {
            val panelHeight = when (tab) {
                EditorTab.Crop -> minOf(190.dp, maxHeight * .45f)
                EditorTab.Curves -> minOf(330.dp, maxHeight * .49f)
                else -> minOf(326.dp, maxHeight * .45f)
            }
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxWidth()) { preview() }
                Surface(Modifier.fillMaxWidth().height(panelHeight), content = tools)
            }
        }
    }
}

/** 预览变换：旋转/翻转/裁剪区域放大居中（解码数据已直立，这里只叠加用户旋转） */
private fun GraphicsLayerScope.previewTransform(state: EditorUiState) {
    val crop = state.params.crop
    rotationZ = ((crop.quarterTurns * 90) % 360).toFloat()
    val r = crop.rect
    if (r != null) {
        val s = min(1f / r.width, 1f / r.height)
        scaleX = (if (crop.flipH) -1f else 1f) * s
        scaleY = (if (crop.flipV) -1f else 1f) * s
        translationX = size.width / 2f - (r.left + r.width / 2f) * size.width * s
        translationY = size.height / 2f - (r.top + r.height / 2f) * size.height * s
    } else {
        scaleX = if (crop.flipH) -1f else 1f
        scaleY = if (crop.flipV) -1f else 1f
        translationX = 0f
        translationY = 0f
    }
}

private fun applyAspect(viewModel: EditorViewModel, a: CropAspect) {
    val ratio = a.ratio
    viewModel.setParam {
        it.copy(
            crop = if (ratio == null) {
                it.crop.copy(rect = null, aspect = a)
            } else {
                val w = if (ratio >= 1f) 1f else ratio
                val h = if (ratio >= 1f) 1f / ratio else 1f
                it.crop.copy(
                    aspect = a,
                    rect = CropRect(
                        (1f - w) / 2f,
                        (1f - h) / 2f,
                        (1f + w) / 2f,
                        (1f + h) / 2f,
                    )
                )
            }
        )
    }
}

@Composable
private fun CropToolbar(
    aspect: CropAspect,
    onAspect: (CropAspect) -> Unit,
    onRotate: () -> Unit,
    onFlipH: () -> Unit,
    onFlipV: () -> Unit,
    onReset: () -> Unit,
) {
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CropAspect.entries.forEach { a ->
                FilterChip(
                    selected = aspect == a,
                    onClick = { onAspect(a) },
                    label = { Text(a.label) },
                    modifier = Modifier.padding(end = 6.dp),
                )
            }
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onRotate) { Text("旋转 90°") }
            TextButton(onClick = onFlipH) { Text("水平翻转") }
            TextButton(onClick = onFlipV) { Text("垂直翻转") }
            TextButton(onClick = onReset) { Text("重置裁剪") }
        }
    }
}
