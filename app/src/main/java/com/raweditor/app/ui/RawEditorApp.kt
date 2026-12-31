package com.raweditor.app.ui

import android.app.Activity
import android.graphics.Bitmap
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.compose.viewModel
import com.raweditor.app.data.LibraryPhoto
import com.raweditor.app.data.ThemeMode
import com.raweditor.app.ui.editor.EditorScreen
import com.raweditor.app.ui.editor.EditorViewModel
import com.raweditor.app.ui.library.LibraryScreen
import com.raweditor.app.ui.library.LibraryViewModel
import com.raweditor.app.ui.settings.SettingsScreen
import com.raweditor.app.ui.settings.SettingsViewModel
import com.raweditor.app.ui.theme.RawEditorTheme

/** 应用内页面路由 */
private sealed interface Route {
    data object Library : Route
    data object Settings : Route
    data class Editor(val photo: LibraryPhoto, val thumb: Bitmap?) : Route
}

/** 应用根：照片库 ↔ 编辑器 ↔ 设置（带进出场过渡动画） */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun RawEditorApp() {
    val settingsVm: SettingsViewModel = viewModel()
    val libraryVm: LibraryViewModel = viewModel()
    val settings by settingsVm.settings.collectAsState()
    val libState by libraryVm.state.collectAsState()

    val dark = when (settings.themeMode) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }

    val view = LocalView.current
    SideEffect {
        (view.context as? Activity)?.window?.let { window ->
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    RawEditorTheme(darkTheme = dark) {
        var route by remember { mutableStateOf<Route>(Route.Library) }

        val grid = rememberLazyGridState()
        val groups = rememberScrollState()
        var lastPhoto by remember { mutableStateOf<Route.Editor?>(null) }
        var gear by remember { mutableStateOf(TransformOrigin(1f, 0f)) }
        val back: () -> Unit = {
            if (route is Route.Editor) libraryVm.refresh()
            route = Route.Library
        }
        BackHandler(enabled = route != Route.Library, onBack = back)

        SharedTransitionLayout {
            AnimatedContent(
                targetState = route,
                transitionSpec = {
                    val timing = tween<Float>(270, easing = FastOutSlowInEasing)
                    when {
                        targetState == Route.Settings ->
                            (scaleIn(timing, .18f, gear) + fadeIn(timing)) togetherWith fadeOut(timing)
                        initialState == Route.Settings ->
                            fadeIn(timing) togetherWith (scaleOut(timing, .18f, gear) + fadeOut(timing))
                        else -> fadeIn(tween(280)) togetherWith fadeOut(tween(280))
                    }.apply {
                        targetContentZIndex = if (targetState == Route.Library) -1f else 1f
                    }
                },
                label = "app_nav",
            ) { r ->
                val page = this
                // 按照片 ID 匹配，使用网格与预览的真实布局边界，横竖屏共用。
                val sharedPhoto: @Composable (String) -> Modifier = { id ->
                    Modifier.sharedBounds(
                        rememberSharedContentState("photo/$id"),
                        animatedVisibilityScope = page,
                        boundsTransform = { _, _ -> tween(320, easing = FastOutSlowInEasing) },
                        resizeMode = SharedTransitionScope.ResizeMode.RemeasureToBounds,
                        enter = fadeIn(tween(200, delayMillis = 60)),
                        exit = fadeOut(tween(200, delayMillis = 60)),
                    )
                }
                when (r) {
                    Route.Library -> LibraryScreen(
                        viewModel = libraryVm,
                        grid = grid,
                        defaultFormat = settings.exportFormat,
                        defaultQuality = settings.exportQuality,
                        groupScroll = groups,
                        sharedPhoto = sharedPhoto,
                        returningId = lastPhoto?.photo?.id,
                        returningThumb = lastPhoto?.thumb,
                        onOpen = { photo, thumb ->
                            if (route == Route.Library) {
                                val editor = Route.Editor(photo, thumb)
                                lastPhoto = editor
                                route = editor
                            }
                        },
                        onOpenSettings = { origin ->
                            gear = origin
                            route = Route.Settings
                        },
                    )
                    Route.Settings -> SettingsScreen(
                        settings = settings,
                        photoCount = libState.index.photos.size,
                        totalBytes = libState.index.photos.sumOf { it.sizeBytes },
                        onThemeMode = settingsVm::setThemeMode,
                        onExportFormat = settingsVm::setExportFormat,
                        onExportQuality = settingsVm::setExportQuality,
                        onBack = back,
                    )
                    is Route.Editor -> {
                        val sequence = remember(r.photo.id) { libState.visiblePhotos }
                        var current by remember(r.photo.id) { mutableStateOf(r) }
                        val vm: EditorViewModel = viewModel(key = "editor_${current.photo.id}")
                        EditorScreen(
                            viewModel = vm,
                            photo = current.photo,
                            sequence = sequence,
                            switchPhoto = { direction ->
                                val position = sequence.indexOfFirst { it.id == current.photo.id }
                                val next = sequence.getOrNull(position + direction)
                                if (position >= 0 && next != null && route == r) {
                                    current = Route.Editor(next, null)
                                    lastPhoto = current
                                    true
                                } else false
                            },
                            clipboard = libState.clipboard,
                            onCopy = libraryVm::copyEdits,
                            thumbnail = current.thumb,
                            photoMotion = sharedPhoto(current.photo.id),
                            defaultFormat = settings.exportFormat,
                            defaultQuality = settings.exportQuality,
                            onBack = back,
                        )
                    }
                }
            }
        }
    }
}
