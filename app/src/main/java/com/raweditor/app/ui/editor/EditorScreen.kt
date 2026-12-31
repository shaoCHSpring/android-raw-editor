package com.raweditor.app.ui.editor

import android.graphics.Bitmap
import com.raweditor.app.processing.project
import com.raweditor.app.processing.Geometry
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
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
import com.raweditor.app.data.recipe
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
    Mixer("HSL"),
    Masks("蒙版"),
    Curves("曲线"),
    Crop("裁剪"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(
    viewModel: EditorViewModel,
    photo: LibraryPhoto,
    sequence: List<LibraryPhoto>,
    switchPhoto: (Int) -> Boolean,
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
    var full by remember { mutableStateOf(false) }
    val tools = remember(photo.id) { MaskTools() }
    val maskMode = tab == EditorTab.Masks && !full
    val cropMode = tab == EditorTab.Crop && !full
    ImmersiveBars(full)
    androidx.activity.compose.BackHandler(enabled = full) { full = false }
    val aspect = state.params.crop.aspect
    var showExport by remember { mutableStateOf(false) }
    var showInfo by remember { mutableStateOf(true) }
    val snackbarHostState = remember { SnackbarHostState() }

    val context=androidx.compose.ui.platform.LocalContext.current
    val prefs=remember { context.getSharedPreferences("editor_tools",0) }
    val focus=remember { com.raweditor.app.ui.components.AdjustFocus().apply { fine=prefs.getBoolean("fine",false) } }
    val adjusting=focus.active!=null
    var strip by remember { mutableStateOf(prefs.getBoolean("strip",true)) }
    var sample by remember(photo.id,tab) { mutableStateOf<Offset?>(null) }
    var order by remember { androidx.compose.runtime.mutableStateOf(
        (prefs.getString("tabs","").orEmpty().split(",").mapNotNull { s -> EditorTab.entries.find { it.name==s } } + EditorTab.entries).distinct()) }
    var ordering by remember { mutableStateOf(false) }
    var historyOpen by remember(photo.id) { mutableStateOf(false) }
    var location by remember(photo.id) { mutableStateOf(false) }
    if(historyOpen) HistoryList(viewModel) { historyOpen=false }
    if(ordering) ToolOrder(order,{ next ->
        order=next
        prefs.edit().putString("tabs",next.joinToString(",") { it.name }).apply()
    }) { ordering=false }
    if(location) PhotoLocation(photo.storedPath) { location=false }
    var menu by remember { mutableStateOf(false) }
    var picking by remember(photo.id, tab) { mutableStateOf(false) }
    var presets by remember(photo.id) { mutableStateOf(false) }
    if (presets) PresetDialog(state.params, { presets = false }) { preset ->
        viewModel.setParam { preset.copy(crop = it.crop, masks = it.masks) }
    }
    androidx.activity.compose.BackHandler(enabled = picking) { picking = false }
    var paste by remember { mutableStateOf(false) }
    var split by remember(photo.id) { mutableStateOf(false) }
    var warning by remember { mutableStateOf(false) }
    val dividing = split && !maskMode && !cropMode && !picking
    val alert = warning && !maskMode && !cropMode && !picking
    androidx.activity.compose.BackHandler(enabled = dividing && !full) { split = false }
    var compare by remember(photo.id, tab) { mutableStateOf(false) }
    val accelerated=remember(photo.id){prefs.getBoolean("gpu",false)}
    var lastGpu by remember(photo.id){mutableStateOf<String?>(null)}
    var curveDrag by remember(photo.id,tab){mutableStateOf(false)}
    var shortcuts by remember {mutableStateOf(false)}
    val warm=warmPhotos(sequence,photo.id,!state.loading && !state.exporting && state.previewBitmap!=null)
    val active=if(curveDrag && tab==EditorTab.Curves)"曲线" else focus.active
    val effect=gpuEffect(accelerated && !picking && !dividing && !compare && !maskMode && !cropMode &&
        state.original!=null && !state.exporting && !state.loading,
        active ?: lastGpu?.takeIf { state.params!=state.rendered },state.params)
    androidx.compose.runtime.SideEffect {
        viewModel.gpuDragging=active!=null && effect!=null
        if(active!=null || state.params==state.rendered) lastGpu=active?.takeIf { effect!=null }
    }
    DisposableEffect(viewModel) { onDispose { viewModel.gpuDragging=false } }
    var zoom by remember(photo.id, tab) { mutableStateOf(1f) }
    var pan by remember(photo.id, tab) { mutableStateOf(Offset.Zero) }
    DisposableEffect(photo.id) {
        viewModel.open(photo)
        onDispose { viewModel.leave() }
    }
    if (paste && clipboard != null) {
        PasteDialog(1, { paste = false }) { crop ->
            viewModel.setParam { clipboard.copy(crop = if (crop) clipboard.crop else it.crop, masks = it.masks) }
            paste = false
        }
    }
    LaunchedEffect(photo.id, state.message) {
        state.message?.let {
            if (!state.exporting) showExport = false
            snackbarHostState.showSnackbar(it)
            viewModel.dismissMessage()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            if (!full) TopAppBar(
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
                    HistoryButton(false, state.canUndo && !state.exporting) {
                        picking = false
                        viewModel.stepHistory(false)
                    }
                    HistoryButton(true, state.canRedo && !state.exporting) {
                        picking = false
                        viewModel.stepHistory(true)
                    }
                    Box {
                        IconButton(onClick = { menu = true }, enabled = state.previewBitmap != null) {
                            Icon(Icons.Filled.MoreVert, "参数操作")
                        }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text(if (split) "退出分屏对比" else "分屏对比") },
                                onClick = {
                                    menu = false; picking = false
                                    if (!split && (maskMode || cropMode)) tab = EditorTab.Adjust
                                    split = !split
                                })
                            DropdownMenuItem(text = { Text(if (warning) "关闭溢出警告" else "溢出警告") },
                                onClick = {
                                    menu = false; picking = false
                                    if (!warning && (maskMode || cropMode)) tab = EditorTab.Adjust
                                    warning = !warning
                                })
                            DropdownMenuItem(text = { Text("全屏看图") }, onClick = {
                                menu = false; picking = false; full = true
                            })
                            DropdownMenuItem(text = { Text(if (showInfo) "隐藏拍摄信息和直方图" else "显示拍摄信息和直方图") },
                                leadingIcon = { Icon(Icons.Filled.Info, null) },
                                onClick = { menu = false; showInfo = !showInfo })
                            DropdownMenuItem(text={Text(if(focus.fine) "关闭精细调整" else "开启精细调整")},onClick={
                                focus.fine=!focus.fine; prefs.edit().putBoolean("fine",focus.fine).apply();menu=false
                            })
                            DropdownMenuItem(text={Text(if(strip) "隐藏照片胶卷" else "显示照片胶卷")},onClick={
                                strip=!strip;prefs.edit().putBoolean("strip",strip).apply();menu=false
                            })
                            DropdownMenuItem(text={Text("导出调色回放 · MP4")},onClick={menu=false;viewModel.replay()})
                            DropdownMenuItem(text={Text("编辑历史")},onClick={menu=false;historyOpen=true})
                            DropdownMenuItem(text={Text("常用参数快捷栏")},onClick={menu=false;shortcuts=true})
                            DropdownMenuItem(text={Text("工具顺序")},onClick={menu=false;ordering=true})
                            DropdownMenuItem(text={Text("拍摄地点")},onClick={menu=false;location=true})
                            DropdownMenuItem(text = { Text("调色预设") }, enabled = !state.exporting,
                                onClick = { menu = false; picking = false; presets = true })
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
        // 只观察触摸边界，不消费事件，不干扰滑杆、曲线和双指裁剪。
        val editor = Modifier.fillMaxSize().then(if (full) Modifier else Modifier.padding(padding)).pointerInput(photo.id) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                viewModel.beginGesture()
                try {
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Final)
                    } while (event.changes.any { it.pressed })
                } finally {
                    curveDrag=false
                    viewModel.endGesture()
                }
            }
        }
        EditorLayout(editor, tab, full, preview = {
            val enabled = !adjusting && !maskMode && !cropMode && !picking && !state.exporting && !state.loading
            val swipe = if (!enabled || dividing) Modifier else Modifier.pointerInput(photo.id, full) {
                awaitEachGesture {
                    val first = awaitFirstDown(false, PointerEventPass.Initial)
                    val fingers=mutableMapOf(first.id to first.position)
                    var moved=false
                    var valid = zoom == 1f
                    var last = first.position
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.changes.size != 1 || compare || zoom > 1f) valid = false
                        for(p in event.changes){
                            val start=fingers.getOrPut(p.id){p.position}
                            if((p.position-start).getDistance()>viewConfiguration.touchSlop)moved=true
                        }
                        if(!moved && event.changes.none{it.pressed} && fingers.size in 2..3 &&
                            event.changes.first().uptimeMillis-first.uptimeMillis<280){
                            viewModel.stepHistory(fingers.size==3)
                        }
                        last = event.changes.first().position
                    } while (event.changes.any { it.pressed })
                    val d = last - first.position
                    if (valid && kotlin.math.abs(d.x) > 64.dp.toPx() &&
                        kotlin.math.abs(d.x) > 1.6f*kotlin.math.abs(d.y)) {
                        switchPhoto(if (d.x < 0f) 1 else -1)
                    }
                }
            }
            BoxWithConstraints(Modifier.fillMaxSize().background(if (full) Color.Black else Color(0xFF111213))
                .clipToBounds().then(swipe)) {
                val preview = lensPreview(state.previewBitmap,state.params.crop.distortion)
                val before = lensPreview(if(compare || dividing) state.original else null,state.params.crop.distortion)
                val placeholder=thumbnail ?: warm
                val bmp = preview ?: placeholder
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
                        val crop = state.params.crop
                        val odd = crop.quarterTurns % 2 != 0
                        val window = if (cropMode) null else crop.rect
                        val width = (if (odd) bmp.height else bmp.width)*(window?.width ?: 1f)
                        val height = (if (odd) bmp.width else bmp.height)*(window?.height ?: 1f)
                        val scale = min(constraints.maxWidth/width,constraints.maxHeight/height)
                        val iw = (width*scale).roundToInt().coerceAtLeast(1)
                        val ih = (height*scale).roundToInt().coerceAtLeast(1)
                        val imageModifier = Modifier
                            .align(Alignment.Center)
                            .size(with(density) { iw.toDp() }, with(density) { ih.toDp() })
                        val gestures = if (!enabled || preview == null) Modifier else Modifier
                            .pointerInput(photo.id, iw, ih) {
                                try {
                                    detectTapGestures(
                                        onPress = { try { tryAwaitRelease() } finally { compare = false } },
                                        onTap = { full = !full },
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
                        val geometry=remember(crop,bmp.width,bmp.height) {
                            if(crop.warped) Geometry(crop,bmp.width,bmp.height) else null
                        }
                        val layer = Modifier.fillMaxSize().graphicsLayer {
                            alpha = if (placeholder == null) 1f else detailAlpha
                            previewTransform(state,cropMode)
                            scaleX *= zoom
                            scaleY *= zoom
                            translationX = translationX * zoom + pan.x
                            translationY = translationY * zoom + pan.y
                        }.project(geometry)
                        Box(imageModifier.then(photoMotion).then(gestures).clipToBounds()) {
                            if (placeholder != null && detailAlpha < 1f) {
                                Image(placeholder.asImageBitmap(), null, Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Crop)
                            }
                            if (preview != null) {
                                Image(
                                    bitmap = (if (compare) before ?: preview else if(effect!=null) state.original ?: preview else preview).asImageBitmap(),
                                    contentDescription = photo.name,
                                    contentScale = ContentScale.FillBounds,
                                    modifier = layer.then(if(effect==null) Modifier else Modifier.graphicsLayer { renderEffect=effect }).then(if (!picking) Modifier else Modifier.pointerInput(photo.id,geometry) {
                                        // 在图层内部接收坐标，Compose 会反算缩放、旋转和翻转。
                                        val radial=com.raweditor.app.processing.Radial(state.params.crop.distortion,preview.width,preview.height)
                                        awaitEachGesture {
                                            var p=awaitFirstDown(false)
                                            try {
                                                while(true) {
                                                    p.consume()
                                                    val u=p.position.x/size.width
                                                    val v=p.position.y/size.height
                                                    val mapped=geometry?.source(u,v)
                                                    val pt=radial.source(mapped?.x ?: u,mapped?.y ?: v)
                                                    sample=Offset(pt.x,pt.y)
                                                    if(!p.pressed) {
                                                        if(u in 0f..1f && v in 0f..1f && viewModel.pickWhite(pt.x,pt.y)) picking=false
                                                        break
                                                    }
                                                    p=awaitPointerEvent().changes.singleOrNull() ?: break
                                                }
                                            } finally { sample=null }
                                        }
                                    }),
                                )
                                if (!adjusting && !compare && alert) ClippingOverlay(preview,layer)
                                if (!adjusting && !compare && dividing) before?.let { BeforeAfter(it,layer) }
                                if (maskMode) MaskOverlay(viewModel, tools, state.params, preview, layer,geometry)
                            }
                        }
                        if (preview != null && cropMode) {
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
                if(effect!=null && adjusting) Text("GPU 预览",color=Color.White,
                    modifier=Modifier.align(Alignment.TopEnd).padding(10.dp).background(Color(0xAA111111),RoundedCornerShape(10.dp)).padding(6.dp))
                if (!adjusting && alert && !compare) {
                    Text("红 · 高光溢出     蓝 · 阴影溢出",
                        modifier = Modifier.align(Alignment.BottomCenter).padding(10.dp)
                            .background(Color(0xC0000000), RoundedCornerShape(8.dp))
                            .padding(horizontal=12.dp,vertical=6.dp), color=Color.White,
                        style=MaterialTheme.typography.labelMedium)
                }
                if (picking) {
                    sample?.let { point -> state.original?.let { Loupe(it,point,Modifier.align(Alignment.TopCenter)) } }
                    if(sample==null) Text("按住拖动选取灰白区域，松手取样",
                        modifier = Modifier.align(Alignment.TopCenter).padding(12.dp)
                            .background(Color(0xCC111213), RoundedCornerShape(16.dp))
                            .padding(horizontal = 14.dp, vertical = 8.dp), color = Color.White)
                } else if (compare || (!dividing && zoom > 1f)) {
                    Text(if (compare) "原图" else "${(zoom * 100).roundToInt()}%",
                        modifier = Modifier.align(Alignment.TopStart).padding(12.dp)
                            .background(Color(0xB3000000), RoundedCornerShape(8.dp))
                            .padding(horizontal = 12.dp, vertical = 6.dp), color = Color.White)
                }
                // 直方图
                if (!adjusting && !dividing && !alert && !full && !maskMode && !picking && !compare && showInfo && !cropMode) state.histogram?.let {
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
                if (!adjusting && !dividing && !alert && !full && !maskMode && !picking && !compare && showInfo && !cropMode) state.info?.let { info ->
                    val wText = if (info.flip and 4 != 0) "${info.height}×${info.width}" else "${info.width}×${info.height}"
                    Text(
                        listOf(info.equipmentLabel,"ISO ${info.iso.takeIf{it>0} ?: "—"}  ${info.shutterText}  ${info.focalText}  $wText").filter{it.isNotBlank()}.joinToString("\n"),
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
            val hold = remember(viewModel) { { active:Boolean -> viewModel.hold(active) } }
            androidx.compose.runtime.CompositionLocalProvider(com.raweditor.app.ui.components.LocalHold provides hold,com.raweditor.app.ui.components.LocalFocus provides focus) {
            Column(Modifier.fillMaxSize()) {
                if (adjusting) {
                    Box(Modifier.fillMaxWidth().height(48.dp),contentAlignment=Alignment.Center) {
                        Text("正在调整  ·  $active",style=MaterialTheme.typography.labelLarge,color=MaterialTheme.colorScheme.primary)
                    }
                } else Row(Modifier.fillMaxWidth().panelSwipe(photo.id,!picking && !state.loading && !state.exporting && !dividing,switchPhoto).padding(horizontal=8.dp)) {
                    order.forEach { t ->
                        val active = tab == t
                        Tab(
                            selected = active, onClick = { tab = t },

                            modifier = Modifier.weight(1f),
                            selectedContentColor = MaterialTheme.colorScheme.primary,
                            unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        ) {
                            Box(Modifier.height(48.dp), contentAlignment = Alignment.Center) {
                                if (active) Box(Modifier.align(Alignment.BottomCenter).size(24.dp,3.dp)
                                    .background(MaterialTheme.colorScheme.primary,RoundedCornerShape(2.dp)))
                                Text(t.label, style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
                Favorites(prefs,shortcuts,{shortcuts=false},viewModel,state.params,tab==EditorTab.Adjust || tab==EditorTab.ColorTools)
                Box(Modifier.fillMaxWidth().weight(1f).panelSwipe(photo.id,
                    !picking && !state.exporting && !state.loading && !dividing && tab in listOf(EditorTab.Adjust,EditorTab.ColorTools,EditorTab.Mixer),switchPhoto)) {
                    when (tab) {
                        EditorTab.Adjust, EditorTab.ColorTools -> key(tab) {
                            AdjustPanel(
                                params = state.params,
                                color = tab == EditorTab.ColorTools,
                                picking = picking,
                                onPicker = { if (state.original != null && !state.exporting) picking = !picking },
                                auto=viewModel::auto,
                                onParam = viewModel::setParam,
                            )
                        }
                        EditorTab.Masks -> MaskPanel(state.params, tools, viewModel)
                        EditorTab.Mixer -> MixerPanel(state.params, viewModel::setParam)
                        EditorTab.Curves -> CurvesEditor(
                            points = state.params.curvePoints,
                            onChange = { pts -> curveDrag=true;viewModel.setParam { it.copy(curvePoints = pts) } },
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
                                        it.copy(crop = it.crop.rotateClockwise())
                                    }
                                },
                                onFlipH = { viewModel.setParam { it.copy(crop = it.crop.copy(flipH = !it.crop.flipH,angle = -it.crop.angle,horizontal = -it.crop.horizontal)) } },
                                onFlipV = { viewModel.setParam { it.copy(crop = it.crop.copy(flipV = !it.crop.flipV,angle = -it.crop.angle,vertical = -it.crop.vertical)) } },
                                onReset = {
                                    viewModel.setParam { it.copy(crop = CropState()) }
                                },
                            )
                            GeometryControls(state.params.crop,viewModel)
                            Text("拖动四角调整大小，拖动框内移动，双指缩放",
                                Modifier.fillMaxWidth().padding(8.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center)
                        }
                    }
                }
                if(strip && sequence.size>1 && androidx.compose.ui.platform.LocalConfiguration.current.orientation!=android.content.res.Configuration.ORIENTATION_LANDSCAPE) Filmstrip(sequence,photo.id,!adjusting && !state.exporting && !state.loading,switchPhoto)
            }
            }
        })
    }

    if (showExport) {
        ExportDialog(
            image=state.previewBitmap, original=state.original, info=state.info, crop=state.params.crop,recipe=state.params.recipe(),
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
    full: Boolean,
    preview: @Composable () -> Unit,
    tools: @Composable () -> Unit,
) {
    BoxWithConstraints(modifier) {
        if (full) preview() else if (maxWidth >= 520.dp && maxWidth > maxHeight) {
            val panelWidth = (maxWidth * .43f).coerceIn(300.dp, 480.dp)
            Row(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxHeight()) { preview() }
                Surface(Modifier.width(panelWidth).fillMaxHeight(), content = tools)
            }
        } else {
            val panelHeight = when (tab) {
                EditorTab.Crop -> minOf(316.dp, maxHeight * .45f)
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

/** 与导出统一为先旋转、后翻转，最后按定向坐标裁剪。裁剪时始终展示完整照片。 */
private fun GraphicsLayerScope.previewTransform(state: EditorUiState, editing: Boolean) {
    val crop = state.params.crop
    val odd = crop.quarterTurns % 2 != 0
    val rect = if (editing) null else crop.rect
    val w = size.width / (rect?.width ?: 1f)
    val h = size.height / (rect?.height ?: 1f)
    rotationZ = crop.quarterTurns * 90f
    scaleX = (if (odd) h else w) / size.width * (if (if (odd) crop.flipV else crop.flipH) -1f else 1f)
    scaleY = (if (odd) w else h) / size.height * (if (if (odd) crop.flipH else crop.flipV) -1f else 1f)
    if (rect != null) {
        translationX = (.5f-(rect.left+rect.right)*.5f)*w
        translationY = (.5f-(rect.top+rect.bottom)*.5f)*h
    }
}

private fun applyAspect(viewModel: EditorViewModel, a: CropAspect) {
    val bmp = viewModel.state.value.previewBitmap ?: return
    viewModel.setParam {
        it.copy(crop = it.crop.copy(aspect=a,rect=it.crop.fit(a,bmp.width,bmp.height)))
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
