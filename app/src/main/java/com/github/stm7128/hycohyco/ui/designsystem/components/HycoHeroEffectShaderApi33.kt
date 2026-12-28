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
 *
 * Note:
 * Miuix 公式デモ（Apache-2.0）のヒーロー背景演出思想に着想を得た独自 AGSL 実装。
 * Stage 4 デザインシステム隔離に従い ui/designsystem/components/ 配下に配置する。
 */
package com.github.stm7128.hycohyco.ui.designsystem.components

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.toArgb

/**
 * API 33+ 専用の AGSL メッシュグラデーション背景描画ヘルパー。
 * `android.graphics.RuntimeShader` 参照をこのファイルへ完全隔離する。
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal object HycoHeroEffectShaderApi33 {

    private const val ANIMATION_CYCLE_MS = 18_000
    private const val TWO_PI = (Math.PI * 2.0).toFloat()

    private const val HERO_GRADIENT_AGSL = """
        uniform float2 uResolution;
        uniform float uPhase;
        uniform half4 uBaseColor;
        uniform half4 uColorA;
        uniform half4 uColorB;
        uniform half4 uColorC;

        half4 main(float2 fragCoord) {
            float2 uv = fragCoord / max(uResolution, float2(1.0, 1.0));
            float2 p = float2(uv.x, uv.y * 1.15);

            float2 c1 = float2(
                0.26 + 0.14 * sin(uPhase),
                0.30 + 0.10 * cos(uPhase * 1.1)
            );
            float2 c2 = float2(
                0.76 + 0.12 * cos(uPhase * 0.9),
                0.34 + 0.11 * sin(uPhase * 1.3)
            );
            float2 c3 = float2(
                0.50 + 0.18 * sin(uPhase * 0.7 + 1.8),
                0.68 + 0.08 * cos(uPhase * 0.8)
            );

            float d1 = smoothstep(0.95, 0.0, length(p - c1));
            float d2 = smoothstep(0.90, 0.0, length(p - c2));
            float d3 = smoothstep(0.85, 0.0, length(p - c3));

            half4 col = uBaseColor;
            col = mix(col, uColorA, half(d1 * 0.62));
            col = mix(col, uColorB, half(d2 * 0.54));
            col = mix(col, uColorC, half(d3 * 0.42));
            return col;
        }
    """

    @Composable
    fun AnimatedGradient(
        baseColor: Color,
        colorA: Color,
        colorB: Color,
        colorC: Color,
        modifier: Modifier = Modifier,
    ) {
        val shader = remember { RuntimeShader(HERO_GRADIENT_AGSL) }
        val brush = remember(shader) { ShaderBrush(shader) }
        val transition = rememberInfiniteTransition(label = "hyco_hero_agsl")
        val phase by transition.animateFloat(
            initialValue = 0f,
            targetValue = TWO_PI,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = ANIMATION_CYCLE_MS, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "hyco_hero_phase",
        )

        Canvas(modifier = modifier.fillMaxSize()) {
            shader.setFloatUniform("uResolution", size.width, size.height)
            shader.setFloatUniform("uPhase", phase)
            shader.setColorUniform("uBaseColor", baseColor.toArgb())
            shader.setColorUniform("uColorA", colorA.toArgb())
            shader.setColorUniform("uColorB", colorB.toArgb())
            shader.setColorUniform("uColorC", colorC.toArgb())
            drawRect(brush = brush)
        }
    }
}
