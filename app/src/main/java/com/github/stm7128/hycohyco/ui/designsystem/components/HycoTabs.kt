package com.github.stm7128.hycohyco.ui.designsystem.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.stm7128.hycohyco.domain.model.AppThemeMode
import com.github.stm7128.hycohyco.ui.designsystem.HycoTheme
import com.github.stm7128.hycohyco.ui.designsystem.LocalAppThemeMode
import top.yukonga.miuix.kmp.basic.TabRow as MiuixTabRow
import top.yukonga.miuix.kmp.basic.TabRowDefaults as MiuixTabRowDefaults

/**
 * デュアル・デザインシステム対応のタブ行ラッパー。
 *
 * [scrollable] が `false`（2〜3 タブ）のときは利用可能幅に対して均等幅を割り当て、
 * `true`（5 タブ以上）のときは横スクロール可能なタブバーとして描画する。
 */
@Composable
fun HycoTabRow(
    tabs: List<String>,
    selectedTabIndex: Int,
    onTabSelected: (Int) -> Unit,
    scrollable: Boolean = false,
    modifier: Modifier = Modifier
) {
    if (tabs.isEmpty()) return

    when (LocalAppThemeMode.current) {
        AppThemeMode.HYPER_OS -> {
            SurfaceContentColorBridge {
                if (scrollable) {
                    val listState = rememberLazyListState()
                    val colors = HycoTheme.colors
                    LaunchedEffect(selectedTabIndex, tabs.size) {
                        if (selectedTabIndex in tabs.indices) {
                            listState.animateScrollToItem(selectedTabIndex)
                        }
                    }
                    // Miuix TabRow はタブ幅上限・最小幅で均等圧縮されるため、可変長見出しは横スクロールピルで全文表示する
                    LazyRow(
                        state = listState,
                        modifier = modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        itemsIndexed(tabs) { index, title ->
                            val isSelected = selectedTabIndex == index
                            Surface(
                                onClick = { onTabSelected(index) },
                                shape = RoundedCornerShape(MiuixTabRowDefaults.TabRowCornerRadius),
                                color = if (isSelected) colors.primary.copy(alpha = 0.16f) else colors.surfaceContainer,
                                border = BorderStroke(
                                    width = if (isSelected) 1.dp else 0.5.dp,
                                    color = if (isSelected) colors.primary.copy(alpha = 0.65f) else colors.outline.copy(alpha = 0.45f)
                                ),
                                modifier = Modifier.defaultMinSize(minHeight = 36.dp)
                            ) {
                                Box(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = title,
                                        fontSize = 13.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isSelected) colors.primary else colors.onSurface,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }
                } else {
                    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
                        val spacing = 4.dp
                        val equalWidth = ((maxWidth - spacing * (tabs.size - 1)) / tabs.size)
                            .coerceAtLeast(MiuixTabRowDefaults.TabRowMinWidth)
                        MiuixTabRow(
                            tabs = tabs,
                            selectedTabIndex = selectedTabIndex,
                            onTabSelected = onTabSelected,
                            modifier = Modifier.fillMaxWidth(),
                            minWidth = equalWidth,
                            maxWidth = equalWidth,
                            itemSpacing = spacing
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
