package com.github.stm7128.hycohyco.ui.designsystem.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Checkbox as MaterialCheckbox
import androidx.compose.material3.Icon as MaterialIcon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch as MaterialSwitch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.LocalAppThemeMode
import top.yukonga.miuix.kmp.basic.Checkbox as MiuixCheckbox
import top.yukonga.miuix.kmp.basic.Switch as MiuixSwitch

/**
 * デュアル・デザインシステム対応スイッチおよび設定行コンポーネント。
 * （ボタン系ラッパーは `HycoButtons.kt` へ分離）
 */

/**
 * デュアル・デザインシステム対応共通スイッチ
 *
 * @param checked オン/オフ状態
 * @param onCheckedChange 状態変更時のコールバック（[HycoSwitchPreference] など行全体が `toggleable` の場合は null 可）
 * @param modifier 修飾子
 * @param enabled 有効/無効状態
 */
@Composable
fun HycoSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val themeMode = LocalAppThemeMode.current

    when (themeMode) {
        AppThemeMode.HYPER_OS -> {
            MiuixSwitch(
                checked = checked,
                onCheckedChange = onCheckedChange ?: {},
                modifier = modifier,
                enabled = enabled
            )
        }

        AppThemeMode.MATERIAL_YOU -> {
            val disabledSemantics = if (!enabled && onCheckedChange == null) {
                Modifier.semantics { disabled() }
            } else {
                Modifier
            }
            MaterialSwitch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                modifier = modifier.then(disabledSemantics),
                enabled = enabled,
                thumbContent = if (checked) {
                    {
                        MaterialIcon(
                            imageVector = Icons.Filled.Check,
                            contentDescription = null,
                            modifier = Modifier.size(SwitchDefaults.IconSize),
                        )
                    }
                } else {
                    null
                }
            )
        }
    }
}

/**
 * デュアル・デザインシステム対応共通チェックボックス
 *
 * @param checked チェック状態
 * @param onCheckedChange 状態変更コールバック（行全体が `toggleable` の場合は null 可）
 * @param modifier 修飾子
 * @param enabled 有効/無効状態
 */
@Composable
fun HycoCheckbox(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    when (LocalAppThemeMode.current) {
        AppThemeMode.HYPER_OS -> {
            MiuixCheckbox(
                state = if (checked) ToggleableState.On else ToggleableState.Off,
                onClick = onCheckedChange?.let { callback -> { callback(!checked) } },
                modifier = modifier,
                enabled = enabled,
            )
        }

        AppThemeMode.MATERIAL_YOU -> {
            MaterialCheckbox(
                checked = checked,
                onCheckedChange = onCheckedChange,
                modifier = modifier,
                enabled = enabled,
            )
        }
    }
}

/**
 * 設定画面用の共通行アイテムコンポーネント
 *
 * タイトル、説明文、末尾のコントロール（スイッチやテキストなど）を配置する。
 *
 * @param title 項目タイトル
 * @param summary 補足説明（省略可）
 * @param modifier 修飾子
 * @param onClick 行タップ時のコールバック（null の場合はタップ不可）
 * @param trailing 末尾に配置する Composable（スイッチやアイコンなど）
 */
@Composable
internal fun HycoPreferenceRow(
    title: String,
    modifier: Modifier = Modifier,
    summary: String? = null,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
    interactiveModifier: Modifier = Modifier,
    trailing: @Composable (() -> Unit)? = null
) {
    val themeMode = LocalAppThemeMode.current
    val alpha = if (enabled) 1f else 0.38f
    val titleColor = when (themeMode) {
        AppThemeMode.HYPER_OS -> top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme.onSurface
        AppThemeMode.MATERIAL_YOU -> MaterialTheme.colorScheme.onSurface
    }.copy(alpha = alpha)
    val summaryColor = when (themeMode) {
        AppThemeMode.HYPER_OS -> top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme.onSurfaceVariantSummary
        AppThemeMode.MATERIAL_YOU -> MaterialTheme.colorScheme.onSurfaceVariant
    }.copy(alpha = alpha)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .hycoPreferenceSegmentSurface()
            .then(
                if (onClick != null) {
                    Modifier.clickable(enabled = enabled, onClick = onClick)
                } else {
                    interactiveModifier
                }
            )
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier.weight(1f)
        ) {
            Text(
                text = title,
                style = HycoTheme.typography.bodyLarge,
                color = titleColor
            )
            if (summary != null) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = summary,
                    style = HycoTheme.typography.bodyMedium,
                    color = summaryColor
                )
            }
        }

        if (trailing != null) {
            Spacer(modifier = Modifier.width(16.dp))
            trailing()
        }
    }
}
