/*
 * Copyright 2025 compose-miuix-ui contributors
 * Copyright 2026 HycoHyco contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.github.stm7128.hycohyco.ui.designsystem.components

import android.animation.ValueAnimator
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.LocalIsDarkTheme
import com.github.stm7128.hycohyco.ui.designsystem.LocalThemeSettings

/**
 * 「このアプリについて」ヒーロー領域の動くグラデーション背景コンポーネント。
 *
 * - API 33+ かつアニメーション有効時: [HycoHeroEffectShaderApi33] の AGSL シェーダーを描画
 * - API 26〜32 または動きの軽減時: 静止 [Brush] グラデーションへフォールバック
 * - AMOLED ダーク時は下端へ向けて純黒（`Color.Black`）へ滑らかにフェード
 */
@Composable
fun HycoHeroEffectBackground(
    modifier: Modifier = Modifier,
    forceReducedMotion: Boolean = false,
) {
    val context = LocalContext.current
    val isDark = LocalIsDarkTheme.current
    val themeSettings = LocalThemeSettings.current
    val isAmoled = isDark && themeSettings.isAmoledBlack
    val targetBottomColor = if (isAmoled) Color.Black else HycoTheme.colors.background

    val isReducedMotion = forceReducedMotion || remember(context) {
        val animatorsEnabled = runCatching { ValueAnimator.areAnimatorsEnabled() }.getOrDefault(true)
        val scale = runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        }.getOrDefault(1f)
        !animatorsEnabled || scale == 0f
    }

    val primary = HycoTheme.colors.primary
    val baseColor = when {
        isAmoled -> Color(0xFF05080F)
        isDark -> Color(0xFF0F172A)
        else -> HycoTheme.colors.surface
    }
    val colorA = primary.copy(alpha = if (isDark) 0.42f else 0.28f)
    val colorB = if (isDark) Color(0xFF0EA5E9).copy(alpha = 0.34f) else Color(0xFF38BDF8).copy(alpha = 0.22f)
    val colorC = if (isDark) Color(0xFF6366F1).copy(alpha = 0.28f) else Color(0xFF818CF8).copy(alpha = 0.16f)

    Box(modifier = modifier) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !isReducedMotion) {
            HycoHeroEffectShaderApi33.AnimatedGradient(
                baseColor = baseColor,
                colorA = colorA,
                colorB = colorB,
                colorC = colorC,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                lerpHeroColor(baseColor, colorA, 0.55f),
                                lerpHeroColor(baseColor, colorB, 0.35f),
                                targetBottomColor,
                            ),
                        ),
                    ),
            )
        }

        // 下部カード領域・AMOLED 背景へ自然に溶け込ませる垂直フェードオーバーレイ
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Transparent,
                        0.55f to targetBottomColor.copy(alpha = 0.32f),
                        1.0f to targetBottomColor,
                    ),
                ),
        )
    }
}

private fun lerpHeroColor(base: Color, overlay: Color, fraction: Float): Color {
    val t = fraction.coerceIn(0f, 1f)
    return Color(
        red = base.red + (overlay.red - base.red) * t,
        green = base.green + (overlay.green - base.green) * t,
        blue = base.blue + (overlay.blue - base.blue) * t,
        alpha = 1f,
    )
}
