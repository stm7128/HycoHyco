package com.github.stm7128.hycohyco.ui.designsystem.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider as MaterialSlider
import androidx.compose.material3.SliderDefaults as MaterialSliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.LocalAppThemeMode
import top.yukonga.miuix.kmp.basic.Slider as MiuixSlider
import top.yukonga.miuix.kmp.basic.SliderDefaults as MiuixSliderDefaults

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
            val primary = HycoTheme.colors.primary
            val trackBg = HycoTheme.colors.surfaceContainer
            MiuixSlider(
                value = value,
                onValueChange = onValueChange,
                modifier = modifier,
                enabled = enabled,
                valueRange = valueRange,
                steps = steps,
                onValueChangeFinished = onValueChangeFinished,
                colors = MiuixSliderDefaults.sliderColors(
                    foregroundColor = primary,
                    disabledForegroundColor = primary.copy(alpha = 0.38f),
                    backgroundColor = trackBg,
                    disabledBackgroundColor = trackBg.copy(alpha = 0.6f),
                    thumbColor = Color.White,
                    disabledThumbColor = Color.White.copy(alpha = 0.6f)
                )
            )
        }

        AppThemeMode.MATERIAL_YOU -> {
            MaterialSlider(
                value = value,
                onValueChange = onValueChange,
                onValueChangeFinished = onValueChangeFinished,
                enabled = enabled,
                valueRange = valueRange,
                steps = steps,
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
