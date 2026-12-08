package com.github.stm7128.hycohyco.ui.designsystem.components

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.SecondaryScrollableTabRow
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.LocalAppThemeMode
import com.github.stm7128.hycohyco.ui.designsystem.LocalIsDarkTheme
import top.yukonga.miuix.kmp.basic.TabRow as MiuixTabRow
import top.yukonga.miuix.kmp.basic.TabRowDefaults as MiuixTabRowDefaults
import top.yukonga.miuix.kmp.basic.TabRowWithContour as MiuixTabRowWithContour
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val TAB_ITEM_HORIZONTAL_PADDING = 32.dp
private val MAX_SCROLLABLE_TAB_WIDTH = 240.dp

/**
 * HyperOS `MiuixTabRow` / `MiuixTabRowWithContour` の各タブに与える最小幅・最大幅（dp）。
 */
internal data class HycoTabWidthSpec(
    val minWidthDp: Float,
    val maxWidthDp: Float
)

/**
 * コンテナ幅・タブ数・計測最大ラベル幅から各タブの幅制限を算出する純粋関数。
 *
 * Miuix `TabRow` は内部で `((availableWidth / tabCount).coerceIn(minWidth, maxWidth))` を全タブに適用するため、
 * `measuredMaxTabWidthDp` が等分幅を上回る場合は `minWidthDp` 自体を引き上げて文字途切れを防ぐ。
 */
internal fun resolveHycoTabWidthSpec(
    containerWidthDp: Float,
    tabCount: Int,
    itemSpacingDp: Float,
    defaultMinWidthDp: Float,
    measuredMaxTabWidthDp: Float,
    scrollable: Boolean,
    maxScrollableTabWidthDp: Float = 240f
): HycoTabWidthSpec {
    val safeMin = defaultMinWidthDp.coerceAtLeast(1f)
    if (tabCount <= 0) return HycoTabWidthSpec(minWidthDp = safeMin, maxWidthDp = safeMin)
    val availableWidth = (containerWidthDp - itemSpacingDp * (tabCount - 1).coerceAtLeast(0))
        .coerceAtLeast(safeMin)
    val equalWidth = (availableWidth / tabCount).coerceAtLeast(safeMin)
    val requiredTabWidth = measuredMaxTabWidthDp.coerceIn(safeMin, maxScrollableTabWidthDp.coerceAtLeast(safeMin))
    return if (scrollable) {
        HycoTabWidthSpec(
            minWidthDp = requiredTabWidth,
            maxWidthDp = maxOf(requiredTabWidth, equalWidth)
        )
    } else {
        val uniformWidth = maxOf(equalWidth, requiredTabWidth)
        HycoTabWidthSpec(
            minWidthDp = uniformWidth,
            maxWidthDp = uniformWidth
        )
    }
}

/**
 * デュアル・デザインシステム対応のタブ行ラッパー。
 *
 * HyperOS モード時は `scrollable` の有無を問わず Miuix `0.9.4` 純正の [MiuixTabRow]（または [contour] が true 時は
 * [MiuixTabRowWithContour]）と `LazyListState` を使用し、日本語見出しが省略されないよう文字幅から最小タブ幅を算出する。
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun HycoTabRow(
    tabs: List<String>,
    selectedTabIndex: Int,
    onTabSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
    scrollable: Boolean = false,
    contour: Boolean = false,
    edgePadding: Dp = 0.dp
) {
    if (tabs.isEmpty()) return
    val safeSelectedIndex = selectedTabIndex.coerceIn(0, tabs.lastIndex)

    when (LocalAppThemeMode.current) {
        AppThemeMode.HYPER_OS -> {
            val listState = rememberLazyListState()
            val textMeasurer = rememberTextMeasurer()
            val density = LocalDensity.current
            val measureStyle = MiuixTheme.textStyles.body1.copy(fontWeight = FontWeight.Bold)
            val widestTabWidth = remember(tabs, measureStyle, density) {
                val maxPx = tabs.maxOfOrNull { label ->
                    textMeasurer.measure(text = label, style = measureStyle, maxLines = 1).size.width
                } ?: 0
                with(density) { maxPx.toDp() } + TAB_ITEM_HORIZONTAL_PADDING
            }

            LaunchedEffect(safeSelectedIndex, tabs.size) {
                listState.animateScrollToItem(safeSelectedIndex)
            }

            val inSheet = LocalInOverlaySheet.current
            val isDark = LocalIsDarkTheme.current
            val baseColors = when {
                inSheet && isDark -> MiuixTabRowDefaults.tabRowColors(
                    selectedBackgroundColor = MiuixTheme.colorScheme.surfaceContainerHighest
                )
                inSheet -> MiuixTabRowDefaults.tabRowColors(
                    backgroundColor = MiuixTheme.colorScheme.surfaceContainerHighest,
                    selectedBackgroundColor = MiuixTheme.colorScheme.surfaceContainer
                )
                else -> MiuixTabRowDefaults.tabRowColors()
            }

            SurfaceContentColorBridge {
                BoxWithConstraints(
                    modifier = modifier
                        .fillMaxWidth()
                        .then(if (edgePadding > 0.dp) Modifier.padding(horizontal = edgePadding) else Modifier)
                ) {
                    val spacing = if (contour) 5.dp else 9.dp
                    val defaultMin: Dp = if (contour) {
                        MiuixTabRowDefaults.TabRowWithContourMinWidth
                    } else {
                        MiuixTabRowDefaults.TabRowMinWidth
                    }
                    val widthSpec = resolveHycoTabWidthSpec(
                        containerWidthDp = maxWidth.value,
                        tabCount = tabs.size,
                        itemSpacingDp = spacing.value,
                        defaultMinWidthDp = defaultMin.value,
                        measuredMaxTabWidthDp = widestTabWidth.value,
                        scrollable = scrollable,
                        maxScrollableTabWidthDp = MAX_SCROLLABLE_TAB_WIDTH.value
                    )
                    val tabMinWidth = widthSpec.minWidthDp.dp
                    val tabMaxWidth = widthSpec.maxWidthDp.dp

                    if (contour) {
                        MiuixTabRowWithContour(
                            tabs = tabs,
                            selectedTabIndex = safeSelectedIndex,
                            onTabSelected = onTabSelected,
                            modifier = Modifier.fillMaxWidth(),
                            colors = baseColors,
                            minWidth = tabMinWidth,
                            maxWidth = tabMaxWidth,
                            itemSpacing = spacing,
                            listState = listState
                        )
                    } else {
                        MiuixTabRow(
                            tabs = tabs,
                            selectedTabIndex = safeSelectedIndex,
                            onTabSelected = onTabSelected,
                            modifier = Modifier.fillMaxWidth(),
                            colors = baseColors,
                            minWidth = tabMinWidth,
                            maxWidth = tabMaxWidth,
                            itemSpacing = spacing,
                            listState = listState
                        )
                    }
                }
            }
        }

        AppThemeMode.MATERIAL_YOU -> {
            SurfaceContentColorBridge {
                val tabContainerColor = if (LocalInOverlaySheet.current) {
                    androidx.compose.material3.BottomSheetDefaults.ContainerColor
                } else HycoTheme.colors.surface
                val tabItems: @Composable () -> Unit = {
                    tabs.forEachIndexed { index, title ->
                        Tab(
                            selected = safeSelectedIndex == index,
                            onClick = { onTabSelected(index) },
                            selectedContentColor = HycoTheme.colors.primary,
                            unselectedContentColor = HycoTheme.colors.onSurfaceVariant,
                            text = {
                                Text(
                                    text = title,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        )
                    }
                }
                val effectiveEdgePadding = if (edgePadding > 0.dp) edgePadding else 16.dp
                when {
                    scrollable && contour -> SecondaryScrollableTabRow(
                        selectedTabIndex = safeSelectedIndex,
                        modifier = modifier.fillMaxWidth(),
                        containerColor = tabContainerColor,
                        contentColor = HycoTheme.colors.primary,
                        edgePadding = effectiveEdgePadding,
                        tabs = tabItems
                    )
                    scrollable -> PrimaryScrollableTabRow(
                        selectedTabIndex = safeSelectedIndex,
                        modifier = modifier.fillMaxWidth(),
                        containerColor = tabContainerColor,
                        contentColor = HycoTheme.colors.primary,
                        edgePadding = effectiveEdgePadding,
                        tabs = tabItems
                    )
                    contour -> SecondaryTabRow(
                        selectedTabIndex = safeSelectedIndex,
                        modifier = modifier.fillMaxWidth(),
                        containerColor = tabContainerColor,
                        contentColor = HycoTheme.colors.primary,
                        tabs = tabItems
                    )
                    else -> PrimaryTabRow(
                        selectedTabIndex = safeSelectedIndex,
                        modifier = modifier.fillMaxWidth(),
                        containerColor = tabContainerColor,
                        contentColor = HycoTheme.colors.primary,
                        tabs = tabItems
                    )
                }
            }
        }
    }
}
