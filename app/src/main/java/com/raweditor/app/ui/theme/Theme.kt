package com.raweditor.app.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color

// ---------------- 深色 ----------------
private val DarkColors = darkColorScheme(
    primary = Color(0xFF6EC6FF),
    onPrimary = Color(0xFF002029),
    primaryContainer = Color(0xFF1E4E63),
    onPrimaryContainer = Color(0xFFC9E7FF),
    secondary = Color(0xFF9FB4C8),
    background = Color(0xFF0F1114),
    onBackground = Color(0xFFE8EAEE),
    surface = Color(0xFF14171B),
    onSurface = Color(0xFFE8EAEE),
    surfaceVariant = Color(0xFF262B31),
    onSurfaceVariant = Color(0xFFA8B3C0),
    outline = Color(0xFF3C434C),
    error = Color(0xFFFF8A80),
)

// ---------------- 浅色 ----------------
private val LightColors = lightColorScheme(
    primary = Color(0xFF00658F),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFC9E7FF),
    onPrimaryContainer = Color(0xFF001E2F),
    secondary = Color(0xFF4A6176),
    background = Color(0xFFF6F8FA),
    onBackground = Color(0xFF181C20),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF181C20),
    surfaceVariant = Color(0xFFE7EBF0),
    onSurfaceVariant = Color(0xFF5A6572),
    outline = Color(0xFFC3CBD4),
    error = Color(0xFFB3261E),
)

private const val ANIM_MS = 180

private val animSpec = tween<androidx.compose.ui.graphics.Color>(ANIM_MS, easing = FastOutSlowInEasing)

/**
 * 应用主题：跟随系统 / 强制深色 / 强制浅色。
 * 切换主题时所有颜色平滑过渡（约 320ms）。
 */
@Composable
fun RawEditorTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val target = if (darkTheme) DarkColors else LightColors

    val primary by animateColorAsState(target.primary, animSpec, label = "primary")
    val onPrimary by animateColorAsState(target.onPrimary, animSpec, label = "onPrimary")
    val primaryContainer by animateColorAsState(target.primaryContainer, animSpec, label = "primaryContainer")
    val onPrimaryContainer by animateColorAsState(target.onPrimaryContainer, animSpec, label = "onPrimaryContainer")
    val secondary by animateColorAsState(target.secondary, animSpec, label = "secondary")
    val background by animateColorAsState(target.background, animSpec, label = "background")
    val onBackground by animateColorAsState(target.onBackground, animSpec, label = "onBackground")
    val surface by animateColorAsState(target.surface, animSpec, label = "surface")
    val onSurface by animateColorAsState(target.onSurface, animSpec, label = "onSurface")
    val surfaceVariant by animateColorAsState(target.surfaceVariant, animSpec, label = "surfaceVariant")
    val onSurfaceVariant by animateColorAsState(target.onSurfaceVariant, animSpec, label = "onSurfaceVariant")
    val outline by animateColorAsState(target.outline, animSpec, label = "outline")
    val error by animateColorAsState(target.error, animSpec, label = "error")

    val scheme = if (darkTheme) {
        darkColorScheme(
            primary = primary,
            onPrimary = onPrimary,
            primaryContainer = primaryContainer,
            onPrimaryContainer = onPrimaryContainer,
            secondary = secondary,
            background = background,
            onBackground = onBackground,
            surface = surface,
            onSurface = onSurface,
            surfaceVariant = surfaceVariant,
            onSurfaceVariant = onSurfaceVariant,
            outline = outline,
            error = error,
        )
    } else {
        lightColorScheme(
            primary = primary,
            onPrimary = onPrimary,
            primaryContainer = primaryContainer,
            onPrimaryContainer = onPrimaryContainer,
            secondary = secondary,
            background = background,
            onBackground = onBackground,
            surface = surface,
            onSurface = onSurface,
            surfaceVariant = surfaceVariant,
            onSurfaceVariant = onSurfaceVariant,
            outline = outline,
            error = error,
        )
    }
    MaterialTheme(colorScheme = scheme, content = content)
}
