/*
 * Copyright 2026, compose-miuix-ui contributors
 * Copyright 2026, HycoHyco contributors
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
 *
 * Derived from compose-miuix-ui/miuix example (OS3BgFrag / BgEffectConfig / BgEffectPainter, Apache-2.0).
 * Modified by HycoHyco contributors: adapted dual-theme fallback, AMOLED bottom fade, and motion lifecycle sync.
 */
package com.github.stm7128.hycohyco.ui.designsystem.components

import android.animation.ValueAnimator
import android.content.Context
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.LocalAppThemeMode
import com.github.stm7128.hycohyco.ui.designsystem.LocalIsDarkTheme
import com.github.stm7128.hycohyco.ui.designsystem.LocalThemeSettings

/**
 * システムのアニメーション無効設定（Reduced Motion / アニメーター時間スケール 0）を監視し、
 * `ON_RESUME` 復帰時にも再評価した真偽値を返す。
 */
@Composable
fun rememberHycoReducedMotion(forceReducedMotion: Boolean = false): Boolean {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var systemReducedMotion by remember(context) {
        mutableStateOf(isSystemReducedMotionEnabled(context))
    }
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                systemReducedMotion = isSystemReducedMotionEnabled(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    return forceReducedMotion || systemReducedMotion
}

private fun isSystemReducedMotionEnabled(context: Context): Boolean {
    val animatorsEnabled = runCatching { ValueAnimator.areAnimatorsEnabled() }.getOrDefault(true)
    val scale = runCatching {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    }.getOrDefault(1f)
    return !animatorsEnabled || scale == 0f
}

/**
 * 「このアプリについて」ヒーロー領域の動くグラデーション背景コンポーネント。
 *
 * - API 33+ かつアニメーション有効時: [HycoHeroEffectShaderApi33] の AGSL シェーダーを描画（`RESUMED` かつ [isAnimating] の間のみ駆動）
 * - API 26〜32・動きの軽減時・シェーダー非対応時: 静止 [Brush] グラデーションへフォールバック
 * - AMOLED ダーク時は下端へ向けて純黒（`Color.Black`）へ滑らかにフェード
 */
@Composable
fun HycoHeroEffectBackground(
    modifier: Modifier = Modifier,
    isAnimating: Boolean = true,
    forceReducedMotion: Boolean = false,
) {
    val isDark = LocalIsDarkTheme.current
    val themeSettings = LocalThemeSettings.current
    val isAmoled = isDark && themeSettings.isAmoledBlack
    val targetBottomColor = if (isAmoled) Color.Black else HycoTheme.colors.background
    val isReducedMotion = rememberHycoReducedMotion(forceReducedMotion)

    val primary = HycoTheme.colors.primary
    val baseColor = when {
        isAmoled -> Color(0xFF070A16)
        isDark -> Color(0xFF0D1326)
        else -> HycoTheme.colors.surface
    }
    val colorA = primary.copy(alpha = if (isDark) 0.56f else 0.30f)
    val colorB = if (isDark) Color(0xFF6366F1).copy(alpha = 0.50f) else Color(0xFF6366F1).copy(alpha = 0.22f)

    Box(modifier = modifier.background(targetBottomColor)) {
        val renderedByShader = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !isReducedMotion) {
            HycoHeroEffectShaderApi33.DynamicBackground(
                isDark = isDark,
                isAnimating = isAnimating,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            false
        }
        if (!renderedByShader) {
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
                        0.45f to Color.Transparent,
                        0.78f to targetBottomColor.copy(alpha = 0.65f),
                        1.0f to targetBottomColor,
                    ),
                ),
        )
    }
}

/**
 * 「このアプリについて」ヒーロー領域のブランドタイトル。
 * HyperOS (Miuix) 時は大きめ（36sp）＋グラデーション文字、Material You 時はテーマ準拠の見出しを描画する。
 */
@Composable
fun HycoHeroBrandTitle(
    text: String,
    modifier: Modifier = Modifier,
) {
    val themeMode = LocalAppThemeMode.current
    val isDark = LocalIsDarkTheme.current
    if (themeMode == AppThemeMode.HYPER_OS) {
        val gradientColors = if (isDark) {
            listOf(
                Color(0xFF7DD3FC),
                Color(0xFF818CF8),
                Color(0xFFA78BFA),
            )
        } else {
            listOf(
                HycoTheme.colors.primary,
                Color(0xFF4F46E5),
                Color(0xFF7C3AED),
            )
        }
        HycoText(
            text = text,
            modifier = modifier,
            style = TextStyle(
                brush = Brush.linearGradient(colors = gradientColors),
                fontSize = 36.sp,
                lineHeight = 42.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.5).sp,
            ),
        )
    } else {
        HycoText(
            text = text,
            modifier = modifier,
            style = HycoTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = HycoTheme.colors.onSurface,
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
