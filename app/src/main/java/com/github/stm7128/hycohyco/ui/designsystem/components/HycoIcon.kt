package com.github.stm7128.hycohyco.ui.designsystem.components

import androidx.compose.material3.Icon as MaterialIcon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.ui.designsystem.LocalAppThemeMode
import top.yukonga.miuix.kmp.basic.Icon as MiuixIcon
import top.yukonga.miuix.kmp.theme.LocalContentColor as MiuixLocalContentColor

/**
 * デュアル・デザインシステム対応共通アイコンコンポーネント（[ImageVector] 版）。
 *
 * [tint] が未指定（[Color.Unspecified]）のときはテーマ間の `LocalContentColor` /
 * `MiuixLocalContentColor` を一貫参照して描画色を決定する。
 */
@Composable
fun HycoIcon(
    imageVector: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = Color.Unspecified,
) {
    when (LocalAppThemeMode.current) {
        AppThemeMode.HYPER_OS -> {
            val resolvedTint = if (tint != Color.Unspecified) tint else MiuixLocalContentColor.current
            MiuixIcon(
                imageVector = imageVector,
                contentDescription = contentDescription,
                modifier = modifier,
                tint = resolvedTint,
            )
        }

        AppThemeMode.MATERIAL_YOU -> {
            val resolvedTint = if (tint != Color.Unspecified) tint else LocalContentColor.current
            MaterialIcon(
                imageVector = imageVector,
                contentDescription = contentDescription,
                modifier = modifier,
                tint = resolvedTint,
            )
        }
    }
}

/**
 * デュアル・デザインシステム対応共通アイコンコンポーネント（[Painter] 版）。
 */
@Composable
fun HycoIcon(
    painter: Painter,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = Color.Unspecified,
) {
    when (LocalAppThemeMode.current) {
        AppThemeMode.HYPER_OS -> {
            val resolvedTint = if (tint != Color.Unspecified) tint else MiuixLocalContentColor.current
            MiuixIcon(
                painter = painter,
                contentDescription = contentDescription,
                modifier = modifier,
                tint = resolvedTint,
            )
        }

        AppThemeMode.MATERIAL_YOU -> {
            val resolvedTint = if (tint != Color.Unspecified) tint else LocalContentColor.current
            MaterialIcon(
                painter = painter,
                contentDescription = contentDescription,
                modifier = modifier,
                tint = resolvedTint,
            )
        }
    }
}
