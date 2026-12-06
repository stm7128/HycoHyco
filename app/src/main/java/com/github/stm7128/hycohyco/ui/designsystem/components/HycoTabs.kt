package com.github.stm7128.hycohyco.ui.designsystem.components

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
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
import top.yukonga.miuix.kmp.basic.TabRow as MiuixTabRow
import top.yukonga.miuix.kmp.basic.TabRowDefaults as MiuixTabRowDefaults
import top.yukonga.miuix.kmp.basic.TabRowWithContour as MiuixTabRowWithContour
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val TAB_ITEM_HORIZONTAL_PADDING = 28.dp
private val MAX_SCROLLABLE_TAB_WIDTH = 220.dp

/**
 * デュアル・デザインシステム対応のタブ行ラッパー。
 *
 * HyperOS モード時は `scrollable` の有無を問わず Miuix `0.9.4` 純正の [MiuixTabRow]（または [contour] が true 時は
 * [MiuixTabRowWithContour]）と `LazyListState` を使用し、日本語見出しが省略されないよう文字幅から最小タブ幅を算出する。
 */
@Composable
fun HycoTabRow(
    tabs: List<String>,
    selectedTabIndex: Int,
    onTabSelected: (Int) -> Unit,
    scrollable: Boolean = false,
    modifier: Modifier = Modifier,
    contour: Boolean = false
) {
    if (tabs.isEmpty()) return

    when (LocalAppThemeMode.current) {
        AppThemeMode.HYPER_OS -> {
            val listState = rememberLazyListState()
            val textMeasurer = rememberTextMeasurer()
            val density = LocalDensity.current
            val measureStyle = MiuixTheme.textStyles.body2.copy(fontWeight = FontWeight.SemiBold)
            val widestTabWidth = remember(tabs, measureStyle, density) {
                val maxPx = tabs.maxOfOrNull { label ->
                    textMeasurer.measure(text = label, style = measureStyle, maxLines = 1).size.width
                } ?: 0
                with(density) { maxPx.toDp() } + TAB_ITEM_HORIZONTAL_PADDING
            }

            LaunchedEffect(selectedTabIndex, tabs.size) {
                if (selectedTabIndex in tabs.indices) {
                    listState.animateScrollToItem(selectedTabIndex)
                }
            }

            val inSheet = LocalInOverlaySheet.current
            val baseColors = if (inSheet) {
                MiuixTabRowDefaults.tabRowColors(
                    selectedBackgroundColor = MiuixTheme.colorScheme.surfaceContainerHighest
                )
            } else {
                MiuixTabRowDefaults.tabRowColors()
            }

            SurfaceContentColorBridge {
                BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
                    val spacing = if (contour) 5.dp else 9.dp
                    val defaultMin: Dp = if (contour) {
                        MiuixTabRowDefaults.TabRowWithContourMinWidth
                    } else {
                        MiuixTabRowDefaults.TabRowMinWidth
                    }
                    val equalWidth = ((maxWidth - spacing * (tabs.size - 1)) / tabs.size)
                        .coerceAtLeast(defaultMin)
                    val tabMinWidth = if (scrollable) {
                        widestTabWidth.coerceIn(defaultMin, MAX_SCROLLABLE_TAB_WIDTH)
                    } else {
                        equalWidth
                    }
                    val tabMaxWidth = if (scrollable) {
                        maxOf(tabMinWidth, equalWidth)
                    } else {
                        equalWidth
                    }

                    if (contour) {
                        MiuixTabRowWithContour(
                            tabs = tabs,
                            selectedTabIndex = selectedTabIndex,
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
                            selectedTabIndex = selectedTabIndex,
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
                val tabItems: @Composable () -> Unit = {
                    tabs.forEachIndexed { index, title ->
                        Tab(
                            selected = selectedTabIndex == index,
                            onClick = { onTabSelected(index) },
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
                if (scrollable) {
                    ScrollableTabRow(
                        selectedTabIndex = selectedTabIndex,
                        modifier = modifier.fillMaxWidth(),
                        containerColor = HycoTheme.colors.surface,
                        contentColor = HycoTheme.colors.primary,
                        edgePadding = 16.dp,
                        tabs = tabItems
                    )
                } else {
                    TabRow(
                        selectedTabIndex = selectedTabIndex,
                        modifier = modifier.fillMaxWidth(),
                        containerColor = HycoTheme.colors.surface,
                        contentColor = HycoTheme.colors.primary,
                        tabs = tabItems
                    )
                }
            }
        }
    }
}
