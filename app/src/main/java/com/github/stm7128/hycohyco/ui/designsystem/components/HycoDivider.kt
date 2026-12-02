package com.github.stm7128.hycohyco.ui.designsystem.components

import androidx.compose.material3.HorizontalDivider as MaterialHorizontalDivider
import androidx.compose.material3.VerticalDivider as MaterialVerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.LocalAppThemeMode
import top.yukonga.miuix.kmp.basic.HorizontalDivider as MiuixHorizontalDivider
import top.yukonga.miuix.kmp.basic.VerticalDivider as MiuixVerticalDivider

/**
 * デュアル・デザインシステム対応共通水平区切り線。
 */
@Composable
fun HycoHorizontalDivider(
    modifier: Modifier = Modifier,
    thickness: Dp = 1.dp,
    color: Color = HycoTheme.colors.outline,
) {
    when (LocalAppThemeMode.current) {
        AppThemeMode.HYPER_OS -> MiuixHorizontalDivider(
            modifier = modifier,
            thickness = thickness,
            color = color,
        )

        AppThemeMode.MATERIAL_YOU -> MaterialHorizontalDivider(
            modifier = modifier,
            thickness = thickness,
            color = color,
        )
    }
}

/**
 * デュアル・デザインシステム対応共通垂直区切り線。
 */
@Composable
fun HycoVerticalDivider(
    modifier: Modifier = Modifier,
    thickness: Dp = 1.dp,
    color: Color = HycoTheme.colors.outline,
) {
    when (LocalAppThemeMode.current) {
        AppThemeMode.HYPER_OS -> MiuixVerticalDivider(
            modifier = modifier,
            thickness = thickness,
            color = color,
        )

        AppThemeMode.MATERIAL_YOU -> MaterialVerticalDivider(
            modifier = modifier,
            thickness = thickness,
            color = color,
        )
    }
}
