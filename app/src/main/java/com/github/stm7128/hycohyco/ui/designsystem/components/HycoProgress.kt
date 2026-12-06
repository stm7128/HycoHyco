package com.github.stm7128.hycohyco.ui.designsystem.components

import androidx.compose.material3.CircularProgressIndicator as MaterialCircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearProgressIndicator as MaterialLinearProgressIndicator
import androidx.compose.material3.LoadingIndicator as MaterialLoadingIndicator
import androidx.compose.material3.ProgressIndicatorDefaults as MaterialProgressDefaults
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
import top.yukonga.miuix.kmp.basic.ProgressIndicatorColors as MiuixProgressColors
import top.yukonga.miuix.kmp.basic.ProgressIndicatorDefaults as MiuixProgressDefaults

@Composable
private fun resolveMiuixProgressColors(color: Color, trackColor: Color): MiuixProgressColors {
    return if (trackColor != Color.Unspecified) {
        MiuixProgressDefaults.progressIndicatorColors(
            foregroundColor = color,
            disabledForegroundColor = color.copy(alpha = 0.38f),
            backgroundColor = trackColor
        )
    } else {
        MiuixProgressDefaults.progressIndicatorColors(
            foregroundColor = color,
            disabledForegroundColor = color.copy(alpha = 0.38f)
        )
    }
}

/**
 * デュアル・デザインシステム対応の不定型円形ローディングインジケータ。
 *
 * 動画オーバーレイ上で使用する場合は [color] に `HycoTheme.colors.overVideoContent` を指定する。
 */
@Composable
fun HycoProgressIndicator(
    modifier: Modifier = Modifier,
    color: Color = HycoTheme.colors.primary,
    trackColor: Color = Color.Unspecified,
    strokeWidth: Dp = 4.dp
) {
    val resolvedTrack = if (trackColor != Color.Unspecified) {
        trackColor
    } else {
        MaterialProgressDefaults.circularIndeterminateTrackColor
    }
    when (LocalAppThemeMode.current) {
        AppThemeMode.HYPER_OS -> {
            MiuixCircularProgressIndicator(
                modifier = modifier,
                progress = null,
                colors = resolveMiuixProgressColors(color, trackColor),
                strokeWidth = strokeWidth
            )
        }

        AppThemeMode.MATERIAL_YOU -> {
            MaterialCircularProgressIndicator(
                modifier = modifier,
                color = color,
                trackColor = resolvedTrack,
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
    trackColor: Color = Color.Unspecified,
    strokeWidth: Dp = 4.dp
) {
    val resolvedTrack = if (trackColor != Color.Unspecified) {
        trackColor
    } else {
        MaterialProgressDefaults.circularDeterminateTrackColor
    }
    when (LocalAppThemeMode.current) {
        AppThemeMode.HYPER_OS -> {
            MiuixCircularProgressIndicator(
                modifier = modifier,
                progress = progress().coerceIn(0f, 1f),
                colors = resolveMiuixProgressColors(color, trackColor),
                strokeWidth = strokeWidth
            )
        }

        AppThemeMode.MATERIAL_YOU -> {
            MaterialCircularProgressIndicator(
                progress = progress,
                modifier = modifier,
                color = color,
                trackColor = resolvedTrack,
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
    trackColor: Color = Color.Unspecified
) {
    val resolvedTrack = if (trackColor != Color.Unspecified) {
        trackColor
    } else {
        MaterialProgressDefaults.linearTrackColor
    }
    when (LocalAppThemeMode.current) {
        AppThemeMode.HYPER_OS -> {
            MiuixLinearProgressIndicator(
                modifier = modifier,
                progress = null,
                colors = resolveMiuixProgressColors(color, trackColor)
            )
        }

        AppThemeMode.MATERIAL_YOU -> {
            MaterialLinearProgressIndicator(
                modifier = modifier,
                color = color,
                trackColor = resolvedTrack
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
    trackColor: Color = Color.Unspecified
) {
    val resolvedTrack = if (trackColor != Color.Unspecified) {
        trackColor
    } else {
        MaterialProgressDefaults.linearTrackColor
    }
    when (LocalAppThemeMode.current) {
        AppThemeMode.HYPER_OS -> {
            MiuixLinearProgressIndicator(
                modifier = modifier,
                progress = progress().coerceIn(0f, 1f),
                colors = resolveMiuixProgressColors(color, trackColor)
            )
        }

        AppThemeMode.MATERIAL_YOU -> {
            MaterialLinearProgressIndicator(
                progress = progress,
                modifier = modifier,
                color = color,
                trackColor = resolvedTrack
            )
        }
    }
}

/**
 * M3 Expressive (`LoadingIndicator`) 対応の中央ローディング表示コンポーネント。
 *
 * HyperOS モード時は Miuix の不定型円形インジケータ、Material You モード時は
 * `material3:1.5.0` のモーフィング型 `LoadingIndicator` を描画する。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HycoExpressiveLoadingIndicator(
    modifier: Modifier = Modifier,
    color: Color = HycoTheme.colors.primary,
) {
    when (LocalAppThemeMode.current) {
        AppThemeMode.HYPER_OS -> {
            HycoProgressIndicator(
                modifier = modifier,
                color = color,
            )
        }

        AppThemeMode.MATERIAL_YOU -> {
            MaterialLoadingIndicator(
                modifier = modifier,
                color = color,
            )
        }
    }
}
