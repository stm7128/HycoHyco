package com.github.stm7128.hycohyco.ui.designsystem.components

import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import top.yukonga.miuix.kmp.blur.BlendColorEntry
import top.yukonga.miuix.kmp.blur.BlurBlendMode
import top.yukonga.miuix.kmp.blur.BlurColors
import top.yukonga.miuix.kmp.blur.BlurDefaults
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.blur.textureBlur

/**
 * Android 13 (API 33+) 限定の Miuix ブラー型隔離ヘルパー。
 *
 * `top.yukonga.miuix.kmp.blur.*` 型および関数呼び出しを本クラス内へ閉じ込めることで、
 * API 26〜32 端末での不要なクラスロード／ART 検証負荷を抑止する。
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal object HycoBlurApi33 {

    @Composable
    fun rememberBackdropHandle(backgroundColor: Color): Any = rememberLayerBackdrop {
        // Scaffold の背景色は子要素に記録されないため、透明領域でのブラー滲みを防ぐよう不透明背景を先に描画する
        drawRect(backgroundColor)
        drawContent()
    }

    @Composable
    fun createBlurColorsHandle(tintColor: Color): Any = BlurDefaults.blurColors(
        blendColors = listOf(BlendColorEntry(tintColor, BlurBlendMode.SrcOver))
    )

    fun applyBackdropSource(modifier: Modifier, backdropHandle: Any): Modifier {
        val backdrop = backdropHandle as? LayerBackdrop ?: return modifier
        return modifier.layerBackdrop(backdrop)
    }

    fun applyChromeBarBlur(
        modifier: Modifier,
        backdropHandle: Any,
        blurColorsHandle: Any
    ): Modifier {
        val backdrop = backdropHandle as? LayerBackdrop ?: return modifier
        val blurColors = blurColorsHandle as? BlurColors ?: return modifier
        return modifier.textureBlur(
            backdrop = backdrop,
            shape = RectangleShape,
            colors = blurColors
        )
    }
}
