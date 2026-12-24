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

private val DarkColors = darkColorScheme(
    primary = Color(0xFF90DED1), onPrimary = Color(0xFF003731),
    primaryContainer = Color(0xFF204C46), onPrimaryContainer = Color(0xFFB3F5E9),
    secondaryContainer = Color(0xFF214B46), onSecondaryContainer = Color(0xFFBAF5E9),
    background = Color(0xFF101112), onBackground = Color(0xFFF1F3F4),
    surface = Color(0xFF1B1D1F), onSurface = Color(0xFFF1F3F4),
    surfaceVariant = Color(0xFF292C2F), onSurfaceVariant = Color(0xFFBCC2C6),
    surfaceContainerHigh = Color(0xFF25282B), surfaceContainerLow = Color(0xFF191B1D),
    outline = Color(0xFF80878B), outlineVariant = Color(0xFF383D40),
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF00695F), onPrimary = Color.White,
    primaryContainer = Color(0xFFC1F0E6), onPrimaryContainer = Color(0xFF004D45),
    secondaryContainer = Color(0xFFC1F0E6), onSecondaryContainer = Color(0xFF004D45),
    background = Color(0xFFF3F5F6), onBackground = Color(0xFF191C1E),
    surface = Color.White, onSurface = Color(0xFF191C1E),
    surfaceVariant = Color(0xFFE6EAEC), onSurfaceVariant = Color(0xFF515A5F),
    surfaceContainerHigh = Color.White, surfaceContainerLow = Color(0xFFF8FAFB),
    outline = Color(0xFF757F84), outlineVariant = Color(0xFFD4DBDE),
)

private const val ANIM_MS = 180

private val animSpec = tween<androidx.compose.ui.graphics.Color>(ANIM_MS, easing = FastOutSlowInEasing)

/**
 * 应用主题：跟随系统 / 强制深色 / 强制浅色。
 * 切换主题时所有颜色平滑过渡（约 180ms）。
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

    val scheme = target.copy(
        primary = primary, onPrimary = onPrimary,
        primaryContainer = primaryContainer, onPrimaryContainer = onPrimaryContainer,
        secondary = secondary, background = background, onBackground = onBackground,
        surface = surface, onSurface = onSurface, surfaceVariant = surfaceVariant,
        onSurfaceVariant = onSurfaceVariant, outline = outline, error = error,
    )
    MaterialTheme(colorScheme = scheme, content = content)
}
