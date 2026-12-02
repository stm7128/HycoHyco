package com.github.stm7128.hycohyco.ui.designsystem.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.HorizontalDivider as MaterialHorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.LocalAppThemeMode
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.HorizontalDivider as MiuixHorizontalDivider
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference

/**
 * 設定画面のセクション見出し＋角丸カードグループコンテナ。
 *
 * HyperOS モード時は Miuix [SmallTitle] と余白ゼロの [HycoCard] で構成し、
 * `miuix-preference` 各行アイテムとカスタムスロットを同一カード内へ整列する。
 */
@Composable
fun HycoPreferenceSection(
    title: String,
    modifier: Modifier = Modifier,
    trailingAction: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val themeMode = LocalAppThemeMode.current
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            when (themeMode) {
                AppThemeMode.HYPER_OS -> {
                    SmallTitle(
                        text = title,
                        modifier = Modifier.weight(1f),
                        insideMargin = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    )
                }

                AppThemeMode.MATERIAL_YOU -> {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = HycoTheme.colors.primary,
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 4.dp, bottom = 8.dp)
                    )
                }
            }
            if (trailingAction != null) {
                Box(modifier = Modifier.padding(end = 8.dp, bottom = 4.dp)) {
                    trailingAction()
                }
            }
        }

        HycoCard(contentPadding = PaddingValues(0.dp)) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                content = content
            )
        }
    }
}

/**
 * 設定カード内のカスタムブロック間・セクション区切り用水平ディバイダ。
 */
@Composable
fun HycoPreferenceDivider(
    modifier: Modifier = Modifier
) {
    when (LocalAppThemeMode.current) {
        AppThemeMode.HYPER_OS -> {
            MiuixHorizontalDivider(
                modifier = modifier.padding(horizontal = 16.dp),
                color = HycoTheme.colors.outline.copy(alpha = 0.25f)
            )
        }

        AppThemeMode.MATERIAL_YOU -> {
            MaterialHorizontalDivider(
                modifier = modifier,
                color = HycoTheme.colors.outline.copy(alpha = 0.35f)
            )
        }
    }
}

/**
 * デュアル・デザインシステム対応スイッチ設定行。
 */
@Composable
fun HycoSwitchPreference(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
    enabled: Boolean = true
) {
    when (LocalAppThemeMode.current) {
        AppThemeMode.HYPER_OS -> {
            SwitchPreference(
                checked = checked,
                onCheckedChange = onCheckedChange,
                title = title,
                summary = summary,
                enabled = enabled,
                modifier = modifier
            )
        }

        AppThemeMode.MATERIAL_YOU -> {
            HycoPreferenceRow(
                title = title,
                summary = summary,
                enabled = enabled,
                onClick = if (enabled) {
                    { onCheckedChange(!checked) }
                } else {
                    null
                },
                modifier = modifier,
                trailing = {
                    HycoSwitch(
                        checked = checked,
                        onCheckedChange = onCheckedChange,
                        enabled = enabled
                    )
                }
            )
        }
    }
}

/**
 * サブシートや次画面へ遷移するアロー設定行。
 */
@Composable
fun HycoArrowPreference(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
    enabled: Boolean = true,
    trailing: (@Composable () -> Unit)? = null
) {
    when (LocalAppThemeMode.current) {
        AppThemeMode.HYPER_OS -> {
            if (trailing == null) {
                ArrowPreference(
                    title = title,
                    summary = summary,
                    onClick = onClick,
                    enabled = enabled,
                    modifier = modifier
                )
            } else {
                ArrowPreference(
                    title = title,
                    summary = summary,
                    onClick = onClick,
                    enabled = enabled,
                    modifier = modifier,
                    endActions = { trailing() }
                )
            }
        }

        AppThemeMode.MATERIAL_YOU -> {
            HycoPreferenceRow(
                title = title,
                summary = summary,
                enabled = enabled,
                onClick = if (enabled) onClick else null,
                modifier = modifier,
                trailing = trailing ?: {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        contentDescription = null,
                        tint = HycoTheme.colors.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            )
        }
    }
}

/**
 * タップ遷移を持たない読み取り専用の設定情報行（アプリ情報など）。
 */
@Composable
fun HycoInfoPreference(
    title: String,
    modifier: Modifier = Modifier,
    summary: String? = null,
    enabled: Boolean = true
) {
    when (LocalAppThemeMode.current) {
        AppThemeMode.HYPER_OS -> {
            BasicComponent(
                title = title,
                summary = summary,
                enabled = enabled,
                modifier = modifier
            )
        }

        AppThemeMode.MATERIAL_YOU -> {
            HycoPreferenceRow(
                title = title,
                summary = summary,
                enabled = enabled,
                onClick = null,
                modifier = modifier
            )
        }
    }
}
