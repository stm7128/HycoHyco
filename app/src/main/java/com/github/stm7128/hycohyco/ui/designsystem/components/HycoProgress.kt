package com.github.stm7128.hycohyco.ui.designsystem.components

import androidx.compose.material3.CircularProgressIndicator as MaterialCircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator as MaterialLinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.LocalAppThemeMode
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator as MiuixCircularProgressIndicator
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator as MiuixLinearProgressIndicator
import top.yukonga.miuix.kmp.basic.ProgressIndicatorDefaults as MiuixProgressDefaults

/**
 * デュアル・デザインシステム対応の不定型円形ローディングインジケータ。
 *
 * 動画オーバーレイ上で使用する場合は [color] に `HycoTheme.colors.overVideoContent` を指定する。
 */
@Composable
fun HycoProgressIndicator(
    modifier: Modifier = Modifier,
    color: Color = HycoTheme.colors.primary,
    trackColor: Color = HycoTheme.colors.surfaceContainer,
    strokeWidth: Dp = 3.dp
) {
    when (LocalAppThemeMode.current) {
        AppThemeMode.HYPER_OS -> {
            MiuixCircularProgressIndicator(
                modifier = modifier,
                progress = null,
                colors = MiuixProgressDefaults.progressIndicatorColors(
                    foregroundColor = color,
                    disabledForegroundColor = color.copy(alpha = 0.38f),
                    backgroundColor = trackColor
                ),
                strokeWidth = strokeWidth
            )
        }

        AppThemeMode.MATERIAL_YOU -> {
            MaterialCircularProgressIndicator(
                modifier = modifier,
                color = color,
                trackColor = trackColor,
                strokeWidth = strokeWidth
            )
        }
    }
}

/**
 * デュアル・デザインシステム対応の確定型（進捗指定）円形インジケータ。
 */
@Composable
fun HycoProgressIndicator(
    progress: () -> Float,
    modifier: Modifier = Modifier,
    color: Color = HycoTheme.colors.primary,
    trackColor: Color = HycoTheme.colors.surfaceContainer,
    strokeWidth: Dp = 3.dp
) {
    when (LocalAppThemeMode.current) {
        AppThemeMode.HYPER_OS -> {
            MiuixCircularProgressIndicator(
                modifier = modifier,
                progress = progress().coerceIn(0f, 1f),
                colors = MiuixProgressDefaults.progressIndicatorColors(
                    foregroundColor = color,
                    disabledForegroundColor = color.copy(alpha = 0.38f),
                    backgroundColor = trackColor
                ),
                strokeWidth = strokeWidth
            )
        }

        AppThemeMode.MATERIAL_YOU -> {
            MaterialCircularProgressIndicator(
                progress = progress,
                modifier = modifier,
                color = color,
                trackColor = trackColor,
                strokeWidth = strokeWidth
            )
        }
    }
}

/**
 * デュアル・デザインシステム対応の不定型直線インジケータ。
 */
@Composable
fun HycoLinearProgressIndicator(
    modifier: Modifier = Modifier,
    color: Color = HycoTheme.colors.primary,
    trackColor: Color = HycoTheme.colors.surfaceContainer
) {
    when (LocalAppThemeMode.current) {
        AppThemeMode.HYPER_OS -> {
            MiuixLinearProgressIndicator(
                modifier = modifier,
                progress = null,
                colors = MiuixProgressDefaults.progressIndicatorColors(
                    foregroundColor = color,
                    disabledForegroundColor = color.copy(alpha = 0.38f),
                    backgroundColor = trackColor
                )
            )
        }

        AppThemeMode.MATERIAL_YOU -> {
            MaterialLinearProgressIndicator(
                modifier = modifier,
                color = color,
                trackColor = trackColor
            )
        }
    }
}

/**
 * デュアル・デザインシステム対応の確定型（進捗指定）直線インジケータ。
 */
@Composable
fun HycoLinearProgressIndicator(
    progress: () -> Float,
    modifier: Modifier = Modifier,
    color: Color = HycoTheme.colors.primary,
    trackColor: Color = HycoTheme.colors.surfaceContainer
) {
    when (LocalAppThemeMode.current) {
        AppThemeMode.HYPER_OS -> {
            MiuixLinearProgressIndicator(
                modifier = modifier,
                progress = progress().coerceIn(0f, 1f),
                colors = MiuixProgressDefaults.progressIndicatorColors(
                    foregroundColor = color,
                    disabledForegroundColor = color.copy(alpha = 0.38f),
                    backgroundColor = trackColor
                )
            )
        }

        AppThemeMode.MATERIAL_YOU -> {
            MaterialLinearProgressIndicator(
                progress = progress,
                modifier = modifier,
                color = color,
                trackColor = trackColor
            )
        }
    }
}
