package com.github.stm7128.hycohyco.ui.designsystem.components

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
                    MiuixTabRow(
                        tabs = tabs,
                        selectedTabIndex = selectedTabIndex,
                        onTabSelected = onTabSelected,
                        modifier = modifier.fillMaxWidth(),
                        minWidth = MiuixTabRowDefaults.TabRowMinWidth,
                        maxWidth = MiuixTabRowDefaults.TabRowMaxWidth,
                        itemSpacing = 8.dp
                    )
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
