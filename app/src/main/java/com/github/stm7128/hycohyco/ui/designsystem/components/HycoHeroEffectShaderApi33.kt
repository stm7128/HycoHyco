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
 * Modified by HycoHyco contributors: added lifecycle/visibility pause and RuntimeShader fallback protection.
 */
package com.github.stm7128.hycohyco.ui.designsystem.components

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ShaderBrush
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

private const val MAX_FRAME_DELTA_SEC = 0.1f
private const val ANIM_TIME_SPEED = 0.45f
private const val HERO_BOUND_HEIGHT_RATIO = 0.62f

/**
 * API 33+ 専用の HyperOS 3 風ダイナミックバックグラウンド AGSL シェーダー描画。
 * 4 点のカラーポイントのうねり・パーリンノイズ揺らぎ・3 パレット間の周期色遷移を行う。
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
internal object HycoHeroEffectShaderApi33 {

    private class Preset(
        val points: FloatArray, val colors1: FloatArray, val colors2: FloatArray, val colors3: FloatArray,
        val colorInterpPeriod: Float, val lightOffset: Float, val saturateOffset: Float, val pointOffset: Float,
    )

    private val DEFAULT_POINTS = floatArrayOf(0.8f, 0.2f, 1.0f, 0.8f, 0.9f, 1.0f, 0.2f, 0.9f, 1.0f, 0.2f, 0.2f, 1.0f)

    private val PHONE_LIGHT = Preset(
        points = DEFAULT_POINTS,
        colors1 = floatArrayOf(
            1.0f, 0.9f, 0.94f, 1.0f, 1.0f, 0.84f, 0.89f, 1.0f,
            0.97f, 0.73f, 0.82f, 1.0f, 0.64f, 0.65f, 0.98f, 1.0f,
        ),
        colors2 = floatArrayOf(
            0.58f, 0.74f, 1.0f, 1.0f, 1.0f, 0.9f, 0.93f, 1.0f,
            0.74f, 0.76f, 1.0f, 1.0f, 0.97f, 0.77f, 0.84f, 1.0f,
        ),
        colors3 = floatArrayOf(
            0.98f, 0.86f, 0.9f, 1.0f, 0.6f, 0.73f, 0.98f, 1.0f,
            0.92f, 0.93f, 1.0f, 1.0f, 0.56f, 0.69f, 1.0f, 1.0f,
        ),
        colorInterpPeriod = 5.0f, lightOffset = 0.1f, saturateOffset = 0.2f, pointOffset = 0.2f,
    )

    private val PHONE_DARK = Preset(
        points = DEFAULT_POINTS,
        colors1 = floatArrayOf(
            0.2f, 0.06f, 0.88f, 0.4f, 0.3f, 0.14f, 0.55f, 0.5f,
            0.0f, 0.64f, 0.96f, 0.5f, 0.11f, 0.16f, 0.83f, 0.4f,
        ),
        colors2 = floatArrayOf(
            0.07f, 0.15f, 0.79f, 0.5f, 0.62f, 0.21f, 0.67f, 0.5f,
            0.06f, 0.25f, 0.84f, 0.5f, 0.0f, 0.2f, 0.78f, 0.5f,
        ),
        colors3 = floatArrayOf(
            0.58f, 0.3f, 0.74f, 0.4f, 0.27f, 0.18f, 0.6f, 0.5f,
            0.66f, 0.26f, 0.62f, 0.5f, 0.12f, 0.16f, 0.7f, 0.6f,
        ),
        colorInterpPeriod = 8.0f, lightOffset = 0.0f, saturateOffset = 0.17f, pointOffset = 0.4f,
    )

    private const val OS3_BG_FRAG = """
        uniform vec2 uResolution;
        uniform float uAnimTime;
        uniform vec4 uBound;
        uniform float uTranslateY;
        uniform vec3 uPoints[4];
        uniform vec2 uPointsAnim[4];
        uniform vec4 uColors[4];
        uniform float uAlphaMulti;
        uniform float uNoiseScale;
        uniform float uPointRadiusMulti;
        uniform float uSaturateOffset;
        uniform float uLightOffset;

        vec3 rgb2hsv(vec3 c) {
            vec4 K = vec4(0.0, -1.0 / 3.0, 2.0 / 3.0, -1.0);
            vec4 p = mix(vec4(c.bg, K.wz), vec4(c.gb, K.xy), step(c.b, c.g));
            vec4 q = mix(vec4(p.xyw, c.r), vec4(c.r, p.yzx), step(p.x, c.r));
            float d = q.x - min(q.w, q.y);
            float e = 1.0e-10;
            return vec3(abs(q.z + (q.w - q.y) / (6.0 * d + e)), d / (q.x + e), q.x);
        }

        vec3 hsv2rgb(vec3 c) {
            vec4 K = vec4(1.0, 2.0 / 3.0, 1.0 / 3.0, 3.0);
            vec3 p = abs(fract(c.xxx + K.xyz) * 6.0 - K.www);
            return c.z * mix(K.xxx, clamp(p - K.xxx, 0.0, 1.0), c.y);
        }

        float hash(vec2 p) {
            vec3 p3 = fract(vec3(p.xyx) * 0.13);
            p3 += dot(p3, p3.yzx + 3.333);
            return fract((p3.x + p3.y) * p3.z);
        }

        float perlin(vec2 x) {
            vec2 i = floor(x);
            vec2 f = fract(x);
            float a = hash(i);
            float b = hash(i + vec2(1.0, 0.0));
            float c = hash(i + vec2(0.0, 1.0));
            float d = hash(i + vec2(1.0, 1.0));
            vec2 u = f * f * (3.0 - 2.0 * f);
            return mix(a, b, u.x) + (c - a) * u.y * (1.0 - u.x) + (d - b) * u.x * u.y;
        }

        float gradientNoise(in vec2 uv) {
            return fract(52.9829189 * fract(dot(uv, vec2(0.06711056, 0.00583715))));
        }

        vec4 main(vec2 fragCoord) {
            vec2 vUv = fragCoord / max(uResolution, vec2(1.0, 1.0));
            vUv.y = 1.0 - vUv.y;
            vec2 uv = vUv;
            uv -= vec2(0.0, uTranslateY);
            uv.xy -= uBound.xy;
            uv.xy /= max(uBound.zw, vec2(0.001, 0.001));

            vec4 color = vec4(0.0);
            float noiseValue = perlin(vUv * uNoiseScale + vec2(-uAnimTime, -uAnimTime));

            for (int i = 0; i < 4; i++) {
                vec4 pointColor = uColors[i];
                pointColor.rgb *= pointColor.a;
                vec2 point = uPointsAnim[i];
                float rad = uPoints[i].z * uPointRadiusMulti;
                float d = distance(uv, point);
                float pct = smoothstep(rad, 0.0, d);
                color.rgb = mix(color.rgb, pointColor.rgb, pct);
                color.a = mix(color.a, pointColor.a, pct);
            }

            float oppositeNoise = smoothstep(0.0, 1.0, noiseValue);
            color.rgb /= max(color.a, 0.001);
            vec3 hsv = rgb2hsv(color.rgb);
            hsv.y = mix(hsv.y, 0.0, oppositeNoise * uSaturateOffset);
            color.rgb = hsv2rgb(hsv);
            color.rgb += oppositeNoise * uLightOffset;

            color.a = clamp(color.a, 0.0, 1.0) * uAlphaMulti;
            color += (10.0 / 255.0) * gradientNoise(fragCoord.xy) - (5.0 / 255.0);
            return vec4(color.rgb * color.a, color.a);
        }
    """

    /**
     * AGSL シェーダーで動的背景を描画する。
     * `RuntimeShader` のコンパイルや生成に失敗した場合は `false` を返し、呼び出し元で静止背景へフォールバックさせる。
     */
    @Composable
    fun DynamicBackground(
        isDark: Boolean,
        isAnimating: Boolean = true,
        modifier: Modifier = Modifier,
    ): Boolean {
        val shader = remember {
            runCatching {
                RuntimeShader(OS3_BG_FRAG).apply {
                    setFloatUniform("uTranslateY", 0f)
                    setFloatUniform("uNoiseScale", 1.5f)
                    setFloatUniform("uPointRadiusMulti", 1f)
                    setFloatUniform("uAlphaMulti", 1f)
                }
            }.getOrNull()
        } ?: return false
        val brush = remember(shader) {
            runCatching { ShaderBrush(shader) }.getOrNull()
        } ?: return false

        val lifecycleOwner = LocalLifecycleOwner.current
        val preset = if (isDark) PHONE_DARK else PHONE_LIGHT
        val pointsAnimBuffer = remember { FloatArray(8) }
        val colorsBuffer = remember { FloatArray(16) }
        val boundBuffer = remember { FloatArray(4) }
        val resolutionBuffer = remember { FloatArray(2) }
        val colorStage = remember { Animatable(0f) }
        var animTime by remember { mutableFloatStateOf(0f) }

        LaunchedEffect(lifecycleOwner, preset, isAnimating) {
            if (!isAnimating) return@LaunchedEffect
            lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                launch {
                    var lastNanos = 0L
                    while (isActive) {
                        withFrameNanos { frameNanos ->
                            if (lastNanos != 0L) {
                                val deltaSec = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, MAX_FRAME_DELTA_SEC)
                                animTime += deltaSec * ANIM_TIME_SPEED
                            }
                            lastNanos = frameNanos
                        }
                    }
                }
                launch {
                    var targetStage = floor(colorStage.value) + 1f
                    while (isActive) {
                        delay((preset.colorInterpPeriod * 500).toLong())
                        colorStage.animateTo(
                            targetValue = targetStage,
                            animationSpec = spring(dampingRatio = 0.9f, stiffness = 35f),
                        )
                        targetStage += 1f
                    }
                }
            }
        }

        Canvas(modifier = modifier.fillMaxSize()) {
            shader.setFloatUniform("uPoints", preset.points)
            shader.setFloatUniform("uLightOffset", preset.lightOffset)
            shader.setFloatUniform("uSaturateOffset", preset.saturateOffset)
            resolutionBuffer[0] = size.width
            resolutionBuffer[1] = size.height
            shader.setFloatUniform("uResolution", resolutionBuffer)
            shader.setFloatUniform("uAnimTime", animTime)

            boundBuffer[0] = 0f
            boundBuffer[2] = 1f
            if (size.width <= size.height) {
                boundBuffer[1] = 1f - HERO_BOUND_HEIGHT_RATIO
                boundBuffer[3] = HERO_BOUND_HEIGHT_RATIO
            } else {
                val aspectRatio = size.width / size.height.coerceAtLeast(1f)
                boundBuffer[1] = (1f - HERO_BOUND_HEIGHT_RATIO / 2f) - aspectRatio / 2f
                boundBuffer[3] = aspectRatio
            }
            shader.setFloatUniform("uBound", boundBuffer)

            val offset = preset.pointOffset
            for (i in 0 until 4) {
                val srcX = preset.points[i * 3]
                val srcY = preset.points[i * 3 + 1]
                val ax = srcX + sin(animTime + srcY) * offset
                val ay = srcY + cos(animTime + ax) * offset
                pointsAnimBuffer[i * 2] = ax
                pointsAnimBuffer[i * 2 + 1] = ay
            }
            shader.setFloatUniform("uPointsAnim", pointsAnimBuffer)

            val stage = colorStage.value
            val base = stage.toInt()
            val fraction = stage - base
            val start = colorsForCycleIndex(preset, base)
            val end = colorsForCycleIndex(preset, base + 1)
            for (i in 0 until 16) {
                colorsBuffer[i] = start[i] + (end[i] - start[i]) * fraction
            }
            shader.setFloatUniform("uColors", colorsBuffer)
            drawRect(brush = brush)
        }
        return true
    }

    private fun colorsForCycleIndex(preset: Preset, index: Int): FloatArray = when (index.mod(4)) {
        1 -> preset.colors1
        3 -> preset.colors3
        else -> preset.colors2
    }
}
