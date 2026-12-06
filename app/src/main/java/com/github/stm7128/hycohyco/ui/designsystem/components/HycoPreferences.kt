package com.github.stm7128.hycohyco.ui.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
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
 * Material You (M3 Expressive) モード時に設定項目へセグメントカード背景と微小角丸を付与する修飾子。
 * HyperOS モード時は単一 [HycoCard] 内に配置されるため無加工のまま返す。
 */
@Composable
fun Modifier.hycoPreferenceSegmentSurface(): Modifier {
    if (LocalAppThemeMode.current != AppThemeMode.MATERIAL_YOU) return this
    val segmentBg = if (LocalInOverlaySheet.current) {
        MaterialTheme.colorScheme.surfaceContainerHigh
    } else {
        MaterialTheme.colorScheme.surfaceContainer
    }
    return this
        .clip(RoundedCornerShape(4.dp))
        .background(segmentBg)
}

/**
 * 設定画面のセクション見出し＋角丸グループコンテナ。
 *
 * HyperOS モード時は Miuix [SmallTitle] と余白ゼロの [HycoCard] で構成し、
 * Material You モード時は M3 Expressive 準拠の分離セグメントリスト（外側角丸 `20.dp`・
 * 項目間 `2.dp` ギャップ・内側 `4.dp` 角丸・`surfaceContainer` トーナル背景）で描画する。
 */
@Composable
fun HycoPreferenceSection(
    title: String,
    modifier: Modifier = Modifier,
    trailingAction: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit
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
                        style = HycoTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 12.dp, bottom = 8.dp)
                    )
                }
            }
            if (trailingAction != null) {
                Box(modifier = Modifier.padding(end = 8.dp, bottom = 4.dp)) {
                    trailingAction()
                }
            }
        }

        when (themeMode) {
            AppThemeMode.HYPER_OS -> {
                HycoCard(contentPadding = PaddingValues(0.dp)) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        content()
                    }
                }
            }

            AppThemeMode.MATERIAL_YOU -> {
                val spacingPx = with(LocalDensity.current) { 2.dp.roundToPx() }
                Layout(
                    content = content,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .clipToBounds()
                ) { measurables, constraints ->
                    val relaxed = constraints.copy(minWidth = 0, minHeight = 0)
                    val placeables = measurables.map { it.measure(relaxed) }.filter { it.height > 0 }
                    val rawHeight = if (placeables.isEmpty()) 0 else {
                        placeables.sumOf { it.height } + spacingPx * (placeables.size - 1)
                    }
                    val rawWidth = if (constraints.hasBoundedWidth) {
                        constraints.maxWidth
                    } else {
                        placeables.maxOfOrNull { it.width } ?: 0
                    }
                    layout(constraints.constrainWidth(rawWidth), constraints.constrainHeight(rawHeight)) {
                        var y = 0
                        placeables.forEach { placeable ->
                            placeable.placeRelative(0, y)
                            y += placeable.height + spacingPx
                        }
                    }
                }
            }
        }
    }
}

/**
 * 設定カード内のカスタムブロック間・セクション区切り用水平ディバイダ。
 * Material You モードでは項目自体が 2.dp ギャップで分離されているため非描画（高さ 0）とする。
 */
@Composable
fun HycoPreferenceDivider(
    modifier: Modifier = Modifier
) {
    if (LocalAppThemeMode.current == AppThemeMode.HYPER_OS) {
        MiuixHorizontalDivider(
            modifier = modifier.padding(horizontal = 16.dp),
            color = HycoTheme.colors.outline.copy(alpha = 0.25f)
        )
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
                onClick = null,
                interactiveModifier = Modifier.toggleable(
                    value = checked,
                    enabled = enabled,
                    role = Role.Switch,
                    onValueChange = onCheckedChange
                ),
                modifier = modifier,
                trailing = {
                    HycoSwitch(
                        checked = checked,
                        onCheckedChange = null,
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
            val iconAlpha = if (enabled) 1f else 0.38f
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
                        tint = HycoTheme.colors.onSurfaceVariant.copy(alpha = iconAlpha),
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
