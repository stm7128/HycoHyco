package com.github.stm7128.hycohyco.ui.designsystem.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button as MaterialButton
import androidx.compose.material3.ButtonDefaults as MaterialButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.OutlinedButton as MaterialOutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton as MaterialTextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.ui.designsystem.HyperOsFilledButtonBlue
import com.github.stm7128.hycohyco.ui.designsystem.HyperOsFilledButtonDestructiveRed
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.LocalAppThemeMode
import top.yukonga.miuix.kmp.basic.Button as MiuixButton
import top.yukonga.miuix.kmp.basic.ButtonDefaults as MiuixButtonDefaults
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.theme.LocalContentColor as MiuixLocalContentColor

/**
 * デュアル・デザインシステム対応共通ボタン（テキスト指定版）。
 */
@Composable
fun HycoButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isOutlined: Boolean = false,
    isDestructive: Boolean = false,
) {
    val isHyperOs = LocalAppThemeMode.current == AppThemeMode.HYPER_OS
    HycoButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        isOutlined = isOutlined,
        isDestructive = isDestructive,
    ) {
        if (isHyperOs) {
            MiuixText(text = text)
        } else {
            Text(text = text)
        }
    }
}

/**
 * デュアル・デザインシステム対応共通ボタン（カスタム `RowScope` スロット版）。
 *
 * HyperOS 側でも内部の `LocalContentColor` を `MiuixLocalContentColor` と同期し、
 * ライトモード時の黒文字化（コントラスト破綻）を防ぐ。
 */
@Composable
fun HycoButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isOutlined: Boolean = false,
    isDestructive: Boolean = false,
    contentPadding: PaddingValues = MaterialButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit
) {
    when (LocalAppThemeMode.current) {
        AppThemeMode.HYPER_OS -> {
            val primaryFill = if (isDestructive) HyperOsFilledButtonDestructiveRed else HyperOsFilledButtonBlue
            val borderModifier = if (isOutlined) {
                Modifier.border(
                    width = 1.dp,
                    color = if (enabled) HycoTheme.colors.outline else HycoTheme.colors.outline.copy(alpha = 0.5f),
                    shape = RoundedCornerShape(MiuixButtonDefaults.CornerRadius)
                )
            } else {
                Modifier
            }
            val colors = if (isOutlined) {
                MiuixButtonDefaults.buttonColors(
                    color = Color.Transparent,
                    disabledColor = Color.Transparent,
                    contentColor = if (isDestructive) HycoTheme.colors.error else HycoTheme.colors.onSurface,
                    disabledContentColor = HycoTheme.colors.onSurfaceVariant
                )
            } else {
                MiuixButtonDefaults.buttonColorsPrimary(
                    color = primaryFill,
                    disabledColor = primaryFill.copy(alpha = 0.38f),
                    contentColor = Color.White,
                    disabledContentColor = Color.White.copy(alpha = 0.6f)
                )
            }
            val fgColor = when {
                isOutlined && enabled -> if (isDestructive) HycoTheme.colors.error else HycoTheme.colors.onSurface
                isOutlined -> HycoTheme.colors.onSurfaceVariant
                enabled -> Color.White
                else -> Color.White.copy(alpha = 0.6f)
            }
            MiuixButton(
                onClick = onClick,
                modifier = modifier.then(borderModifier),
                enabled = enabled,
                colors = colors,
                insideMargin = contentPadding
            ) {
                CompositionLocalProvider(
                    LocalContentColor provides fgColor,
                    MiuixLocalContentColor provides fgColor
                ) {
                    content()
                }
            }
        }

        AppThemeMode.MATERIAL_YOU -> {
            if (isOutlined) {
                MaterialOutlinedButton(
                    onClick = onClick,
                    modifier = modifier,
                    enabled = enabled,
                    border = MaterialButtonDefaults.outlinedButtonBorder(enabled),
                    contentPadding = contentPadding,
                    content = content
                )
            } else {
                MaterialButton(
                    onClick = onClick,
                    modifier = modifier,
                    enabled = enabled,
                    contentPadding = contentPadding,
                    content = content
                )
            }
        }
    }
}

/**
 * デュアル・デザインシステム対応テキストボタン（テキスト指定版）。
 */
@Composable
fun HycoTextButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentColor: Color = HycoTheme.colors.primary
) {
    val isHyperOs = LocalAppThemeMode.current == AppThemeMode.HYPER_OS
    HycoTextButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        contentColor = contentColor
    ) {
        if (isHyperOs) {
            MiuixText(text = text, color = LocalContentColor.current)
        } else {
            Text(text = text)
        }
    }
}

/**
 * デュアル・デザインシステム対応テキストボタン（カスタム `RowScope` スロット版）。
 */
@Composable
fun HycoTextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    contentColor: Color = HycoTheme.colors.primary,
    contentPadding: PaddingValues = MaterialButtonDefaults.TextButtonContentPadding,
    content: @Composable RowScope.() -> Unit
) {
    when (LocalAppThemeMode.current) {
        AppThemeMode.HYPER_OS -> {
            val resolvedFg = if (enabled) contentColor else contentColor.copy(alpha = 0.38f)
            MiuixButton(
                onClick = onClick,
                modifier = modifier,
                enabled = enabled,
                minWidth = 48.dp,
                minHeight = 36.dp,
                colors = MiuixButtonDefaults.buttonColors(
                    color = Color.Transparent,
                    disabledColor = Color.Transparent,
                    contentColor = contentColor,
                    disabledContentColor = contentColor.copy(alpha = 0.38f)
                ),
                insideMargin = contentPadding
            ) {
                CompositionLocalProvider(
                    LocalContentColor provides resolvedFg,
                    MiuixLocalContentColor provides resolvedFg
                ) {
                    content()
                }
            }
        }

        AppThemeMode.MATERIAL_YOU -> {
            MaterialTextButton(
                onClick = onClick,
                modifier = modifier,
                enabled = enabled,
                colors = MaterialButtonDefaults.textButtonColors(
                    contentColor = contentColor,
                    disabledContentColor = contentColor.copy(alpha = 0.38f)
                ),
                contentPadding = contentPadding,
                content = content
            )
        }
    }
}
