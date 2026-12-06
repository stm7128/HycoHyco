package com.github.stm7128.hycohyco.ui.designsystem.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider as MaterialSlider
import androidx.compose.material3.SliderDefaults as MaterialSliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.LocalAppThemeMode
import top.yukonga.miuix.kmp.basic.Slider as MiuixSlider
import top.yukonga.miuix.kmp.basic.SliderColors as MiuixSliderColors
import top.yukonga.miuix.kmp.basic.SliderDefaults as MiuixSliderDefaults
import top.yukonga.miuix.kmp.preference.SliderPreference

/**
 * Miuix スライダー用の統一カラー生成ヘルパー（[HycoSlider] / [HycoSliderPreference] 共用）。
 */
@Composable
internal fun hycoMiuixSliderColors(): MiuixSliderColors {
    val primary = HycoTheme.colors.primary
    val trackBg = HycoTheme.colors.surfaceContainer
    return MiuixSliderDefaults.sliderColors(
        foregroundColor = primary,
        disabledForegroundColor = primary.copy(alpha = 0.38f),
        backgroundColor = trackBg,
        disabledBackgroundColor = trackBg.copy(alpha = 0.6f),
        thumbColor = Color.White,
        disabledThumbColor = Color.White.copy(alpha = 0.6f)
    )
}

/**
 * デュアル・デザインシステム対応共通スライダー。
 *
 * HyperOS モード時は Miuix 純正 [MiuixSlider]、Material You モード時は Material 3 [MaterialSlider] を描画する。
 */
@Composable
fun HycoSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    onValueChangeFinished: (() -> Unit)? = null,
    enabled: Boolean = true,
    steps: Int = 0
) {
    when (LocalAppThemeMode.current) {
        AppThemeMode.HYPER_OS -> {
            MiuixSlider(
                value = value,
                onValueChange = onValueChange,
                modifier = modifier,
                enabled = enabled,
                valueRange = valueRange,
                steps = steps,
                onValueChangeFinished = onValueChangeFinished,
                colors = hycoMiuixSliderColors()
            )
        }

        AppThemeMode.MATERIAL_YOU -> {
            val sliderState = remember(steps, valueRange) {
                SliderState(value = value, steps = steps, trackRange = valueRange)
            }
            sliderState.value = value
            MaterialSlider(
                state = sliderState,
                onValueChange = onValueChange,
                onValueChangeFinished = onValueChangeFinished,
                enabled = enabled,
                colors = MaterialSliderDefaults.colors(
                    thumbColor = MaterialTheme.colorScheme.primary,
                    activeTrackColor = MaterialTheme.colorScheme.primary,
                    inactiveTrackColor = MaterialTheme.colorScheme.surfaceVariant
                ),
                modifier = modifier
            )
        }
    }
}

/**
 * デュアル・デザインシステム対応スライダー設定行。
 *
 * HyperOS モード時は Miuix [SliderPreference]、Material You モード時はタイトル行＋[HycoSlider] を描画する。
 */
@Composable
fun HycoSliderPreference(
    title: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
    valueText: String? = null,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    onValueChangeFinished: (() -> Unit)? = null,
    enabled: Boolean = true
) {
    when (LocalAppThemeMode.current) {
        AppThemeMode.HYPER_OS -> {
            SliderPreference(
                value = value,
                onValueChange = onValueChange,
                title = title,
                summary = summary,
                valueText = valueText,
                valueRange = valueRange,
                steps = steps,
                onValueChangeFinished = onValueChangeFinished,
                enabled = enabled,
                sliderColors = hycoMiuixSliderColors(),
                modifier = modifier
            )
        }

        AppThemeMode.MATERIAL_YOU -> {
            val colors = HycoTheme.colors
            val contentAlpha = if (enabled) 1f else 0.38f
            Column(
                modifier = modifier
                    .fillMaxWidth()
                    .hycoPreferenceSegmentSurface()
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = title,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.onSurface.copy(alpha = contentAlpha),
                        modifier = Modifier.weight(1f)
                    )
                    if (!valueText.isNullOrBlank()) {
                        Text(
                            text = valueText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.primary.copy(alpha = contentAlpha)
                        )
                    }
                }
                if (!summary.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant.copy(alpha = contentAlpha)
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                HycoSlider(
                    value = value,
                    onValueChange = onValueChange,
                    onValueChangeFinished = onValueChangeFinished,
                    valueRange = valueRange,
                    steps = steps,
                    enabled = enabled,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}
