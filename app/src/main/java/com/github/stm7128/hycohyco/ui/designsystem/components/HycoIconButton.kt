package com.github.stm7128.hycohyco.ui.designsystem.components

import androidx.compose.material3.IconButton as MaterialIconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.ui.designsystem.LocalAppThemeMode
import top.yukonga.miuix.kmp.basic.IconButton as MiuixIconButton
import top.yukonga.miuix.kmp.theme.LocalContentColor as MiuixLocalContentColor

/**
 * デュアル・デザインシステム対応共通アイコンボタンコンポーネント。
 *
 * HyperOS モード時は `backgroundColor = Color.Transparent` の Miuix `IconButton` を使用し、
 * 無効状態時のコンテンツ透過および M3 / Miuix `LocalContentColor` の同期を行う。
 */
@Composable
fun HycoIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    when (LocalAppThemeMode.current) {
        AppThemeMode.HYPER_OS -> {
            val baseColor = LocalContentColor.current
            val effectiveColor = if (enabled) baseColor else baseColor.copy(alpha = 0.38f)
            val disabledSemantics = if (!enabled) {
                Modifier.semantics(mergeDescendants = true) {
                    role = Role.Button
                    disabled()
                }
            } else {
                Modifier
            }
            MiuixIconButton(
                onClick = onClick,
                modifier = modifier.then(disabledSemantics),
                enabled = enabled,
                backgroundColor = Color.Transparent,
            ) {
                CompositionLocalProvider(
                    LocalContentColor provides effectiveColor,
                    MiuixLocalContentColor provides effectiveColor,
                    content = content,
                )
            }
        }

        AppThemeMode.MATERIAL_YOU -> {
            MaterialIconButton(
                onClick = onClick,
                modifier = modifier,
                enabled = enabled,
                content = content,
            )
        }
    }
}
