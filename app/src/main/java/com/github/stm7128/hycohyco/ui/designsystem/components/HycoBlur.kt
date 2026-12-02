package com.github.stm7128.hycohyco.ui.designsystem.components

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.ui.designsystem.HycoColorScheme
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.LocalAppThemeMode
import com.github.stm7128.hycohyco.ui.designsystem.LocalThemeSettings
import top.yukonga.miuix.kmp.blur.BlendColorEntry
import top.yukonga.miuix.kmp.blur.BlurBlendMode
import top.yukonga.miuix.kmp.blur.BlurColors
import top.yukonga.miuix.kmp.blur.BlurDefaults
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.blur.textureBlur

/**
 * トップバー・ボトムバー（クローム領域）のブラー適用モード。
 */
internal enum class HycoChromeBlurMode {
    /** API 33+ かつ HyperOS かつ設定有効かつ非遮蔽: Miuix `textureBlur` 実行 */
    LIVE_MIUIX_BLUR,

    /** API 26〜32 かつ HyperOS かつ設定有効かつ非遮蔽: 半透明単色フォールバック */
    TRANSLUCENT_FALLBACK,

    /** ブラー無効 / 動画等による遮蔽中 / Material You 選択時: 不透明通常描画 */
    SOLID
}

/**
 * 実行環境・テーマ設定・画面遮蔽状態からクロームブラーの動作モードを決定する純粋関数（JVM 単体テスト対象）。
 */
internal fun resolveChromeBlurMode(
    sdkInt: Int,
    themeMode: AppThemeMode,
    isBlurEnabled: Boolean,
    isChromeOccluded: Boolean
): HycoChromeBlurMode {
    if (themeMode != AppThemeMode.HYPER_OS || !isBlurEnabled || isChromeOccluded) {
        return HycoChromeBlurMode.SOLID
    }
    return if (sdkInt >= Build.VERSION_CODES.TIRAMISU) {
        HycoChromeBlurMode.LIVE_MIUIX_BLUR
    } else {
        HycoChromeBlurMode.TRANSLUCENT_FALLBACK
    }
}

@Immutable
internal data class HycoChromeBlurState(
    val mode: HycoChromeBlurMode,
    val backdrop: LayerBackdrop?,
    val blurColors: BlurColors?,
    val translucentSurfaceColor: Color,
    val hairlineDividerColor: Color
)

internal val LocalHycoChromeBlur = staticCompositionLocalOf<HycoChromeBlurState?> { null }

/**
 * HyperOS クローム（TopBar / BottomBar）の基準色（AMOLED 時 `#000000`、通常時 `surface`）を解決する純粋関数。
 */
internal fun resolveChromeSurfaceBaseColor(colors: HycoColorScheme): Color =
    if (colors.background == Color.Black) Color.Black else colors.surface

private const val LIVE_BLUR_TINT_ALPHA = 0.72f
private const val FALLBACK_TRANSLUCENT_ALPHA = 0.92f
private const val HAIRLINE_DIVIDER_ALPHA = 0.55f

/**
 * `HycoScaffold` 配下で共有するクロームブラー状態を構築する。
 *
 * `top.yukonga.miuix.kmp.blur.*` 型はすべて `ui/designsystem/` 内に隔離され、外部には公開されない。
 */
@Composable
internal fun rememberHycoChromeBlurState(
    isChromeOccluded: Boolean
): HycoChromeBlurState {
    val themeMode = LocalAppThemeMode.current
    val themeSettings = LocalThemeSettings.current
    val colors = HycoTheme.colors

    val mode = resolveChromeBlurMode(
        sdkInt = Build.VERSION.SDK_INT,
        themeMode = themeMode,
        isBlurEnabled = themeSettings.isBlurEnabled,
        isChromeOccluded = isChromeOccluded
    )

    // API 33 未満の端末では RuntimeShader 非対応のため LayerBackdrop を生成しない（スロット構造不変）
    val backdrop = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        rememberLayerBackdrop()
    } else {
        null
    }

    val barBaseColor = resolveChromeSurfaceBaseColor(colors)
    val tintColor = barBaseColor.copy(alpha = LIVE_BLUR_TINT_ALPHA)
    val blurColors = if (mode == HycoChromeBlurMode.LIVE_MIUIX_BLUR) {
        BlurDefaults.blurColors(
            blendColors = listOf(BlendColorEntry(tintColor, BlurBlendMode.SrcOver))
        )
    } else {
        null
    }

    val translucentColor = remember(barBaseColor) {
        barBaseColor.copy(alpha = FALLBACK_TRANSLUCENT_ALPHA)
    }
    val dividerColor = remember(colors.outline) {
        colors.outline.copy(alpha = HAIRLINE_DIVIDER_ALPHA)
    }

    return remember(mode, backdrop, blurColors, translucentColor, dividerColor) {
        HycoChromeBlurState(
            mode = mode,
            backdrop = backdrop,
            blurColors = blurColors,
            translucentSurfaceColor = translucentColor,
            hairlineDividerColor = dividerColor
        )
    }
}

/**
 * スクロール領域などの背面描画を `LayerBackdrop` へ記録する Modifier（`LIVE_MIUIX_BLUR` 時のみ有効）。
 */
internal fun Modifier.hycoBackdropSource(state: HycoChromeBlurState?): Modifier {
    if (state == null || state.mode != HycoChromeBlurMode.LIVE_MIUIX_BLUR) return this
    val backdrop = state.backdrop ?: return this
    return this.layerBackdrop(backdrop)
}

/**
 * トップバー・ボトムバーへ Miuix `textureBlur` を適用する Modifier（`LIVE_MIUIX_BLUR` 時のみ有効）。
 */
internal fun Modifier.hycoChromeBarSurface(state: HycoChromeBlurState?): Modifier {
    if (state == null || state.mode != HycoChromeBlurMode.LIVE_MIUIX_BLUR) return this
    val backdrop = state.backdrop ?: return this
    val blurColors = state.blurColors ?: return this
    return this.textureBlur(
        backdrop = backdrop,
        shape = RectangleShape,
        colors = blurColors
    )
}
