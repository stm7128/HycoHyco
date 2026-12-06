package com.github.stm7128.hycohyco.ui.designsystem.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.LocalAppThemeMode
import kotlin.math.abs
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference

/**
 * ドロップダウン選択肢インデックスを安全な範囲へ丸める純粋関数（JVM 単体テスト対象）。
 */
internal fun resolveDropdownSelectionIndex(
    selectedIndex: Int,
    itemCount: Int
): Int {
    if (itemCount <= 0) return 0
    return selectedIndex.coerceIn(0, itemCount - 1)
}

/**
 * 浮動小数点リストから現在値に最も近いオプションのインデックスを解決する純粋関数。
 */
fun resolveFloatOptionIndex(
    currentValue: Float,
    options: List<Float>,
    tolerance: Float = 0.05f
): Int {
    if (options.isEmpty()) return 0
    val exactMatch = options.indexOfFirst { abs(it - currentValue) < tolerance }
    if (exactMatch >= 0) return exactMatch
    return options.indices.minByOrNull { abs(options[it] - currentValue) } ?: 0
}

/**
 * デュアル・デザインシステム対応単一選択ドロップダウン設定行。
 *
 * HyperOS モード時は Miuix [OverlayDropdownPreference]（`renderInRootScaffold = true` により
 * [HycoOverlayHost] のルート `MiuixPopupHost` 上へ展開）を使用し、展開中の戻る誤爆を防ぐため
 * [TrackOverlayPresence] と同期する。Material You モード時は M3 [DropdownMenu] を展開する。
 */
@Composable
fun HycoDropdownPreference(
    title: String,
    items: List<String>,
    selectedIndex: Int,
    onSelectedIndexChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
    enabled: Boolean = true,
    showValue: Boolean = true
) {
    if (items.isEmpty()) {
        HycoInfoPreference(title = title, summary = summary, enabled = enabled, modifier = modifier)
        return
    }

    val safeIndex = resolveDropdownSelectionIndex(selectedIndex, items.size)
    val selectedLabel = items[safeIndex]

    when (LocalAppThemeMode.current) {
        AppThemeMode.HYPER_OS -> {
            var isExpanded by remember { mutableStateOf(false) }
            LaunchedEffect(enabled) {
                if (!enabled) isExpanded = false
            }
            TrackOverlayPresence(visible = isExpanded)
            OverlayDropdownPreference(
                items = items,
                selectedIndex = safeIndex,
                title = title,
                summary = summary,
                enabled = enabled,
                showValue = showValue,
                renderInRootScaffold = true,
                onExpandedChange = { expanded -> isExpanded = expanded },
                onSelectedIndexChange = { newIndex ->
                    if (newIndex in items.indices) {
                        onSelectedIndexChange(newIndex)
                    }
                },
                modifier = modifier
            )
        }

        AppThemeMode.MATERIAL_YOU -> {
            var isExpanded by remember { mutableStateOf(false) }
            LaunchedEffect(enabled) {
                if (!enabled) isExpanded = false
            }
            TrackOverlayPresence(visible = isExpanded && enabled)
            val colors = HycoTheme.colors
            val contentAlpha = if (enabled) 1f else 0.38f

            HycoPreferenceRow(
                title = title,
                summary = summary,
                enabled = enabled,
                modifier = modifier,
                onClick = if (enabled) {
                    { isExpanded = true }
                } else {
                    null
                },
                trailing = {
                    Box {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (showValue) {
                                Text(
                                    text = selectedLabel,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.onSurfaceVariant.copy(alpha = contentAlpha),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                            }
                            Icon(
                                imageVector = Icons.Default.ArrowDropDown,
                                contentDescription = null,
                                tint = colors.onSurfaceVariant.copy(alpha = contentAlpha),
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        DropdownMenu(
                            expanded = isExpanded && enabled,
                            onDismissRequest = { isExpanded = false },
                            shape = RoundedCornerShape(16.dp),
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        ) {
                            items.forEachIndexed { index, label ->
                                val isSelected = index == safeIndex
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = label,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                            color = if (isSelected) colors.primary else colors.onSurface
                                        )
                                    },
                                    trailingIcon = if (isSelected) {
                                        {
                                            Icon(
                                                imageVector = Icons.Default.Check,
                                                contentDescription = null,
                                                tint = colors.primary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    } else {
                                        null
                                    },
                                    onClick = {
                                        isExpanded = false
                                        onSelectedIndexChange(index)
                                    }
                                )
                            }
                        }
                    }
                }
            )
        }
    }
}
