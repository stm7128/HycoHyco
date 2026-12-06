package com.github.stm7128.hycohyco.ui.designsystem.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface as MaterialSurface
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.LocalAppThemeMode
import top.yukonga.miuix.kmp.basic.Surface as MiuixSurface
import top.yukonga.miuix.kmp.theme.LocalContentColor as MiuixLocalContentColor

@Composable
private fun resolveSurfaceContentColor(backgroundColor: Color, explicitContentColor: Color): Color {
    if (explicitContentColor != Color.Unspecified) return explicitContentColor
    val colors = HycoTheme.colors
    if (LocalAppThemeMode.current == AppThemeMode.MATERIAL_YOU) {
        val m3Content = MaterialTheme.colorScheme.contentColorFor(backgroundColor)
        if (m3Content != Color.Unspecified) return m3Content
    }
    return when (backgroundColor) {
        colors.background -> colors.onBackground
        colors.surface, colors.surfaceContainer -> colors.onSurface
        colors.primary -> colors.onPrimary
        colors.error -> Color.White
        else -> LocalContentColor.current
    }
}

/**
 * デュアル・デザインシステム対応共通サーフェス（非クリック版）。
 *
 * 子要素の [LocalContentColor] および Miuix 側の `LocalContentColor` を一貫同期して描画する。
 */
@Composable
fun HycoSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RectangleShape,
    color: Color = HycoTheme.colors.surface,
    contentColor: Color = Color.Unspecified,
    border: BorderStroke? = null,
    shadowElevation: Dp = 0.dp,
    content: @Composable () -> Unit,
) {
    val resolvedContentColor = resolveSurfaceContentColor(color, contentColor)
    when (LocalAppThemeMode.current) {
        AppThemeMode.HYPER_OS -> {
            MiuixSurface(
                modifier = modifier,
                shape = shape,
                color = color,
                contentColor = resolvedContentColor,
                border = border,
                shadowElevation = shadowElevation,
            ) {
                CompositionLocalProvider(
                    LocalContentColor provides resolvedContentColor,
                    MiuixLocalContentColor provides resolvedContentColor,
                    content = content,
                )
            }
        }

        AppThemeMode.MATERIAL_YOU -> {
            MaterialSurface(
                modifier = modifier,
                shape = shape,
                color = color,
                contentColor = resolvedContentColor,
                border = border,
                shadowElevation = shadowElevation,
                content = content,
            )
        }
    }
}

/**
 * デュアル・デザインシステム対応共通サーフェス（クリック版）。
 */
@Composable
fun HycoSurface(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = RectangleShape,
    color: Color = HycoTheme.colors.surface,
    contentColor: Color = Color.Unspecified,
    border: BorderStroke? = null,
    shadowElevation: Dp = 0.dp,
    content: @Composable () -> Unit,
) {
    val resolvedContentColor = resolveSurfaceContentColor(color, contentColor)
    when (LocalAppThemeMode.current) {
        AppThemeMode.HYPER_OS -> {
            MiuixSurface(
                onClick = onClick,
                modifier = modifier,
                enabled = enabled,
                shape = shape,
                color = color,
                contentColor = resolvedContentColor,
                border = border,
                shadowElevation = shadowElevation,
            ) {
                CompositionLocalProvider(
                    LocalContentColor provides resolvedContentColor,
                    MiuixLocalContentColor provides resolvedContentColor,
                    content = content,
                )
            }
        }

        AppThemeMode.MATERIAL_YOU -> {
            MaterialSurface(
                onClick = onClick,
                modifier = modifier,
                enabled = enabled,
                shape = shape,
                color = color,
                contentColor = resolvedContentColor,
                border = border,
                shadowElevation = shadowElevation,
                content = content,
            )
        }
    }
}
