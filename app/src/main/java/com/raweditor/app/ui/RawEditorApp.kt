package com.raweditor.app.ui

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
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
    data class Editor(val photo: LibraryPhoto) : Route
}

/** 应用根：照片库 ↔ 编辑器 ↔ 设置（带进出场过渡动画） */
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

        // 系统返回（按键/边缘手势）：逐级返回上一页，不直接退出应用
        BackHandler(enabled = route !is Route.Library) {
            route = Route.Library
        }

        AnimatedContent(
            targetState = route,
            transitionSpec = {
                val slide = tween<androidx.compose.ui.unit.IntOffset>(220, easing = FastOutSlowInEasing)
                val fade = tween<Float>(220, easing = FastOutSlowInEasing)
                if (targetState is Route.Library) {
                    // 返回照片库：当前页向右滑出，照片库淡入
                    (slideInHorizontally(slide) { -it / 3 } + fadeIn(fade)) togetherWith
                        (slideOutHorizontally(slide) { it } + fadeOut(fade))
                } else {
                    // 进入子页（设置/编辑器）：从右侧滑入，照片库轻微左移淡出
                    (slideInHorizontally(slide) { it } + fadeIn(fade)) togetherWith
                        (slideOutHorizontally(slide) { -it / 3 } + fadeOut(fade))
                }
            },
            label = "app_nav",
        ) { r ->
            when (r) {
                is Route.Library -> LibraryScreen(
                    viewModel = libraryVm,
                    onOpen = { route = Route.Editor(it) },
                    onOpenSettings = { route = Route.Settings },
                )
                is Route.Settings -> SettingsScreen(
                    settings = settings,
                    photoCount = libState.index.photos.size,
                    totalBytes = libState.index.photos.sumOf { it.sizeBytes },
                    onThemeMode = settingsVm::setThemeMode,
                    onExportFormat = settingsVm::setExportFormat,
                    onExportQuality = settingsVm::setExportQuality,
                    onBack = { route = Route.Library },
                )
                is Route.Editor -> {
                    val vm: EditorViewModel = viewModel(key = "editor_${r.photo.id}")
                    EditorScreen(
                        viewModel = vm,
                        photo = r.photo,
                        defaultFormat = settings.exportFormat,
                        defaultQuality = settings.exportQuality,
                        onBack = {
                            route = Route.Library
                            libraryVm.refresh()
                        },
                    )
                }
            }
        }
    }
}
